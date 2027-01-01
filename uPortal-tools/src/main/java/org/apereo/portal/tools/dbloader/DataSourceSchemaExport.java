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
package org.apereo.portal.tools.dbloader;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.output.NullWriter;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.hibernate.DelegatingHibernateIntegrator.HibernateConfiguration;
import org.apereo.portal.hibernate.HibernateConfigurationAware;
import org.apereo.portal.hibernate.SchemaTool;
import org.hibernate.engine.jdbc.internal.FormatStyle;
import org.hibernate.engine.jdbc.internal.Formatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;

/** Runs the Hibernate Schema Export tool using the specified DataSource for the target DB. */
public class DataSourceSchemaExport implements ISchemaExport, HibernateConfigurationAware {
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private final Formatter formatter = FormatStyle.DDL.getFormatter();
    private JdbcOperations jdbcOperations;
    private SchemaTool schemaTool;
    private String persistenceUnit;

    /** The name of the persistence unit to use */
    public void setPersistenceUnit(String persistenceUnit) {
        this.persistenceUnit = persistenceUnit;
    }

    public void setJdbcOperations(JdbcOperations jdbcOperations) {
        this.jdbcOperations = jdbcOperations;
    }

    @Override
    public boolean supports(String persistenceUnit) {
        return this.persistenceUnit.equals(persistenceUnit);
    }

    @Override
    public String getPersistenceUnitName() {
        return this.persistenceUnit;
    }

    @Override
    public void setConfiguration(
            String persistenceUnit, HibernateConfiguration hibernateConfiguration) {
        this.schemaTool = hibernateConfiguration.getSchemaTool();
    }

    @Override
    public void drop(boolean export, String outputFile, boolean append) {
        final List<String> dropSQL = schemaTool.getDropScript();
        perform(dropSQL, export, outputFile, append, false);
    }

    @Override
    public void create(boolean export, String outputFile, boolean append) {
        final List<String> createSQL = schemaTool.getCreateScript();
        perform(createSQL, export, outputFile, append, true);
    }

    @Override
    public void update(boolean export, String outputFile, boolean append) {
        // The schema tool always returns a list, empty when nothing changes (MOD-I225)
        final List<String> updateSQL =
                Objects.requireNonNull(
                        this.jdbcOperations.execute(
                                new ConnectionCallback<List<String>>() {
                                    @Override
                                    public List<String> doInConnection(Connection con)
                                            throws SQLException, DataAccessException {
                                        return schemaTool.getUpdateScript(con);
                                    }
                                }),
                        "No update script from the schema tool");

        perform(updateSQL, export, outputFile, append, true);
    }

    private void perform(
            List<String> sqlCommands,
            boolean executeSql,
            String outputFile,
            boolean append,
            boolean failFast) {
        final PrintWriter sqlWriter = getSqlWriter(outputFile, append);
        try {
            for (final String sqlCommand : sqlCommands) {
                final String formatted = formatter.format(sqlCommand);
                sqlWriter.println(formatted);

                if (executeSql) {
                    try {
                        jdbcOperations.execute(sqlCommand);
                        logger.info(sqlCommand);
                    } catch (BadSqlGrammarException | UncategorizedSQLException e) {
                        // For HSQL database and ant db-update to avoid failing when attempting to
                        // delete a sequence that does not exist.
                        // Needed until Hibernate 5.  See
                        // https://hibernate.atlassian.net/browse/HHH-7002.
                        if (sqlCommand.contains("drop constraint")) {
                            logger.debug(
                                    "Failed to execute (probably ignorable): {}, error message {}",
                                    sqlCommand,
                                    NestedExceptionUtils.getMostSpecificCause(e).getMessage());
                        } else {
                            handleSqlException(failFast, sqlCommand, e);
                        }
                    } catch (Exception e) {
                        handleSqlException(failFast, sqlCommand, e);
                    }
                }
            }
        } finally {
            IOUtils.closeQuietly(sqlWriter);
        }
    }

    private void handleSqlException(boolean failFast, String sqlCommand, Exception e) {
        if (failFast) {
            logger.error(
                    "Failed to execute: {}\n\t{}",
                    sqlCommand,
                    NestedExceptionUtils.getMostSpecificCause(e).getMessage());
            throw new RuntimeException("Failed to execute: " + sqlCommand, e);
        } else {
            logger.debug(
                    "Failed to execute (probably ignorable): {}, error message {}",
                    sqlCommand,
                    NestedExceptionUtils.getMostSpecificCause(e).getMessage());
        }
    }

    private PrintWriter getSqlWriter(String outputFile, boolean append) {
        final Writer sqlWriter;
        if (StringUtils.trimToNull(outputFile) != null) {
            try {
                // Insure any parent directories are created so we don't fail creating the SQL file.
                File file = new File(outputFile);
                if (!file.exists()) {
                    file.getParentFile().mkdirs();
                }
                sqlWriter =
                        Files.newBufferedWriter(
                                file.toPath(),
                                UTF_8,
                                append
                                        ? new StandardOpenOption[] {CREATE, APPEND}
                                        : new StandardOpenOption[] {CREATE});
            } catch (IOException e) {
                throw new RuntimeException("", e);
            }
        } else {
            sqlWriter = new NullWriter();
        }
        return new PrintWriter(sqlWriter);
    }
}
