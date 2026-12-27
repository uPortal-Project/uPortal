/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.hibernate;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.boot.model.relational.internal.SqlStringGenerationContextImpl;
import org.hibernate.boot.spi.MetadataImplementor;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.config.spi.ConfigurationService;
import org.hibernate.engine.jdbc.spi.JdbcServices;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.ForeignKey;
import org.hibernate.mapping.Index;
import org.hibernate.mapping.PrimaryKey;
import org.hibernate.mapping.Table;
import org.hibernate.mapping.UniqueKey;
import org.hibernate.mapping.Value;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.tool.schema.SourceType;
import org.hibernate.tool.schema.TargetType;
import org.hibernate.tool.schema.internal.ExceptionHandlerHaltImpl;
import org.hibernate.tool.schema.spi.ContributableMatcher;
import org.hibernate.tool.schema.spi.ExecutionOptions;
import org.hibernate.tool.schema.spi.SchemaManagementTool;
import org.hibernate.tool.schema.spi.SchemaManagementToolCoordinator;
import org.hibernate.tool.schema.spi.ScriptSourceInput;
import org.hibernate.tool.schema.spi.ScriptTargetOutput;
import org.hibernate.tool.schema.spi.SourceDescriptor;
import org.hibernate.tool.schema.spi.TargetDescriptor;

/**
 * {@link SchemaTool} on Hibernate's {@link MetadataImplementor} and schema management tool for
 * create, drop and update, and the dialect's exporters for {@code tables.xml}. Every script goes to
 * a {@link TargetType#SCRIPT} target that collects the statements; nothing is executed here.
 */
public class MetadataSchemaTool implements SchemaTool {
    /**
     * A script target ends every statement with {@code hibernate.hbm2ddl.delimiter}, which defaults
     * to {@code ;}. The callers run each statement through JDBC, where Oracle among others rejects
     * a trailing semicolon.
     */
    private static final String NO_DELIMITER = "";

    /** Hibernate's name for the source of ordinary tables */
    private static final String CONTRIBUTOR = "orm";

    /** Creates and drops what the entities map, without a script file. */
    private static final SourceDescriptor ENTITY_TABLES =
            new SourceDescriptor() {
                @Override
                public SourceType getSourceType() {
                    return SourceType.METADATA;
                }

                @Override
                public ScriptSourceInput getScriptSourceInput() {
                    return null;
                }
            };

    /**
     * The mapped value of a column of {@code tables.xml}, which no entity maps. The table exporter
     * asks each column's value for an addition to the statement, and here there is none.
     */
    private static final Value NO_VALUE =
            (Value)
                    Proxy.newProxyInstance(
                            Value.class.getClassLoader(),
                            new Class<?>[] {Value.class},
                            (proxy, method, arguments) -> {
                                if (method.getReturnType() == String.class) {
                                    return "";
                                }
                                return method.getReturnType() == boolean.class ? false : null;
                            });

    private final MetadataImplementor metadata;
    private final ServiceRegistry serviceRegistry;
    private final Dialect dialect;
    private final SqlStringGenerationContext context;
    private final TableColumnTypes columnTypes;

    public MetadataSchemaTool(MetadataImplementor metadata, ServiceRegistry serviceRegistry) {
        this.metadata = metadata;
        KeyNames.nameUniqueKeys(metadata);
        this.serviceRegistry = serviceRegistry;
        final JdbcServices jdbcServices = serviceRegistry.requireService(JdbcServices.class);
        this.dialect = jdbcServices.getDialect();
        this.columnTypes = TableColumnTypes.of(dialect);
        // The context Hibernate's own schema creator builds, so that tables.xml and the entity
        // tables get their names qualified the same way
        this.context =
                SqlStringGenerationContextImpl.fromConfigurationMap(
                        jdbcServices.getJdbcEnvironment(),
                        metadata.getDatabase(),
                        serviceRegistry.requireService(ConfigurationService.class).getSettings());
    }

    @Override
    public List<String> getDropScript() {
        final CollectingTarget target = new CollectingTarget();
        final Map<String, Object> settings = settings();
        serviceRegistry
                .requireService(SchemaManagementTool.class)
                .getSchemaDropper(settings)
                .doDrop(
                        metadata,
                        options(settings),
                        ContributableMatcher.ALL,
                        ENTITY_TABLES,
                        target);
        return target.statements;
    }

    @Override
    public List<String> getCreateScript() {
        final CollectingTarget target = new CollectingTarget();
        final Map<String, Object> settings = settings();
        serviceRegistry
                .requireService(SchemaManagementTool.class)
                .getSchemaCreator(settings)
                .doCreation(
                        metadata,
                        options(settings),
                        ContributableMatcher.ALL,
                        ENTITY_TABLES,
                        target);
        return target.statements;
    }

    @Override
    public List<String> getUpdateScript(Connection connection) {
        // SchemaUpdate itself always connects through the session factory's connection provider;
        // the migrator behind it reads the database through the caller's connection instead.
        final Map<String, Object> settings = settings();
        settings.put(AvailableSettings.HBM2DDL_CONNECTION, connection);
        final CollectingTarget target = new CollectingTarget();
        serviceRegistry
                .requireService(SchemaManagementTool.class)
                .getSchemaMigrator(settings)
                .doMigration(metadata, options(settings), ContributableMatcher.ALL, target);
        return target.statements;
    }

    private Map<String, Object> settings() {
        final Map<String, Object> settings =
                new HashMap<>(
                        serviceRegistry.requireService(ConfigurationService.class).getSettings());
        settings.put(AvailableSettings.FORMAT_SQL, false);
        settings.put(AvailableSettings.HBM2DDL_DELIMITER, NO_DELIMITER);
        return settings;
    }

    private static ExecutionOptions options(Map<String, Object> settings) {
        return SchemaManagementToolCoordinator.buildExecutionOptions(
                settings, ExceptionHandlerHaltImpl.INSTANCE);
    }

    @Override
    public List<String> getDropScript(Collection<TableDefinition> tableDefinitions) {
        final Collection<Table> tables = toTables(tableDefinitions);
        final List<String> script = new ArrayList<>(tables.size() * 2);

        if (dialect.dropConstraints()) {
            for (final Table table : tables) {
                for (final ForeignKey fk : table.getForeignKeys().values()) {
                    if (fk.isPhysicalConstraint()) {
                        Collections.addAll(
                                script,
                                dialect.getForeignKeyExporter()
                                        .getSqlDropStrings(fk, metadata, context));
                    }
                }
            }
        }

        for (final Table table : tables) {
            Collections.addAll(
                    script, dialect.getTableExporter().getSqlDropStrings(table, metadata, context));
        }

        return script;
    }

    @Override
    public List<String> getCreateScript(Collection<TableDefinition> tableDefinitions) {
        final Collection<Table> tables = toTables(tableDefinitions);
        final List<String> script = new ArrayList<>(tables.size() * 2);

        for (final Table table : tables) {
            Collections.addAll(
                    script,
                    dialect.getTableExporter().getSqlCreateStrings(table, metadata, context));
        }

        for (final Table table : tables) {
            for (final UniqueKey uniqueKey : table.getUniqueKeys().values()) {
                for (final String statement :
                        dialect.getUniqueKeyExporter()
                                .getSqlCreateStrings(uniqueKey, metadata, context)) {
                    // Empty if the dialect declares the key with the table
                    if (!statement.isEmpty()) {
                        script.add(statement);
                    }
                }
            }

            for (final Index index : table.getIndexes().values()) {
                Collections.addAll(
                        script,
                        dialect.getIndexExporter().getSqlCreateStrings(index, metadata, context));
            }

            if (dialect.hasAlterTable()) {
                for (final ForeignKey fk : table.getForeignKeys().values()) {
                    if (fk.isPhysicalConstraint()) {
                        Collections.addAll(
                                script,
                                dialect.getForeignKeyExporter()
                                        .getSqlCreateStrings(fk, metadata, context));
                    }
                }
            }
        }

        return script;
    }

    /**
     * Builds the Hibernate table model in the default namespace ({@code hibernate.default_catalog}
     * and {@code hibernate.default_schema}), with the column types of {@link TableColumnTypes}.
     */
    private Collection<Table> toTables(Collection<TableDefinition> tableDefinitions) {
        final List<Table> tables = new ArrayList<>(tableDefinitions.size());
        for (final TableDefinition tableDefinition : tableDefinitions) {
            final Table table =
                    new Table(
                            CONTRIBUTOR,
                            metadata.getDatabase().getDefaultNamespace(),
                            Identifier.toIdentifier(tableDefinition.getName()),
                            false);
            final Map<String, Column> columns = new HashMap<>();
            for (final TableDefinition.Column columnDefinition : tableDefinition.getColumns()) {
                final Column column = new Column(columnDefinition.getName());
                column.setValue(NO_VALUE);
                column.setSqlType(columnTypes.getTypeName(columnDefinition));
                column.setNullable(columnDefinition.isNullable());
                table.addColumn(column);
                columns.put(column.getName(), column);
            }

            if (!tableDefinition.getPrimaryKey().isEmpty()) {
                final PrimaryKey primaryKey = new PrimaryKey(table);
                for (final String columnName : tableDefinition.getPrimaryKey()) {
                    primaryKey.addColumn(columns.get(columnName));
                }
                table.setPrimaryKey(primaryKey);
            }

            for (final Map.Entry<String, List<String>> uniqueKeyDefinition :
                    tableDefinition.getUniqueKeys().entrySet()) {
                final UniqueKey uniqueKey = new UniqueKey();
                uniqueKey.setName(uniqueKeyDefinition.getKey());
                uniqueKey.setNameExplicit(true);
                uniqueKey.setTable(table);
                for (final String columnName : uniqueKeyDefinition.getValue()) {
                    uniqueKey.addColumn(columns.get(columnName));
                }
                table.addUniqueKey(uniqueKey);
            }

            for (final Map.Entry<String, List<String>> indexDefinition :
                    tableDefinition.getIndexes().entrySet()) {
                final Index index = new Index();
                index.setName(indexDefinition.getKey());
                index.setTable(table);
                for (final String columnName : indexDefinition.getValue()) {
                    index.addColumn(columns.get(columnName));
                }
                table.addIndex(index);
            }

            tables.add(table);
        }
        return tables;
    }

    /** A script target that keeps the statements in memory. */
    private static final class CollectingTarget implements TargetDescriptor, ScriptTargetOutput {
        private final List<String> statements = new ArrayList<>();

        @Override
        public EnumSet<TargetType> getTargetTypes() {
            return EnumSet.of(TargetType.SCRIPT);
        }

        @Override
        public ScriptTargetOutput getScriptTargetOutput() {
            return this;
        }

        @Override
        public void prepare() {}

        @Override
        public void accept(String command) {
            statements.add(command);
        }

        @Override
        public void release() {}
    }
}
