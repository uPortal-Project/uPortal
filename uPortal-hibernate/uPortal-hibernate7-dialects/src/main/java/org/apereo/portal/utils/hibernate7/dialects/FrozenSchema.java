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
package org.apereo.portal.utils.hibernate7.dialects;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.unique.AlterTableUniqueDelegate;
import org.hibernate.mapping.Collection;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.ManyToOne;
import org.hibernate.mapping.UniqueKey;
import org.hibernate.type.descriptor.sql.DdlType;
import org.hibernate.type.descriptor.sql.internal.CapacityDependentDdlType;
import org.hibernate.type.descriptor.sql.internal.DdlTypeImpl;

/**
 * What uPortal's dialects share so that Hibernate 6 declares the schema of uPortal 5.17. The
 * dialects also refuse the check constraints that Hibernate 6 adds to enum and boolean columns, and
 * the ones that Hibernate 7 adds to a table for its discriminator and the positions of a list.
 */
final class FrozenSchema {

    private static final long MAX_MEDIUMTEXT = 16_777_215;

    private FrozenSchema() {}

    /** Declares a column type by the same text for every length. */
    static void register(
            TypeContributions contributions, Dialect dialect, int sqlTypeCode, String typeName) {
        register(contributions, new DdlTypeImpl(sqlTypeCode, typeName, dialect));
    }

    static void register(TypeContributions contributions, DdlType type) {
        contributions.getTypeConfiguration().getDdlTypeRegistry().addDescriptor(type);
    }

    /** Hibernate 6 declares a double as {@code float(53)}. */
    static void registerDouble(TypeContributions contributions, Dialect dialect, String typeName) {
        register(contributions, dialect, Types.DOUBLE, typeName);
        register(contributions, dialect, Types.FLOAT, typeName);
    }

    /** The types of MySQL and MariaDB. */
    static void registerMySqlTypes(
            TypeContributions contributions, Dialect dialect, int maxVarcharLength) {
        registerDouble(contributions, dialect, "double precision");
        register(contributions, dialect, Types.CLOB, "longtext");
        register(contributions, dialect, Types.TIME, "time");
        register(contributions, dialect, Types.TIMESTAMP, "datetime");
        // PREF_NAME and PREF_VALUE of the portlet preferences: Hibernate 6 declares mediumtext
        register(
                contributions,
                CapacityDependentDdlType.builder(Types.VARCHAR, "longtext", "char", dialect)
                        .withTypeCapacity(maxVarcharLength, "varchar($l)")
                        .withTypeCapacity(MAX_MEDIUMTEXT, "longtext")
                        .build());
    }

    /**
     * Adds each unique key with its name after the tables. Hibernate 6 would declare most of them
     * in the table without a name.
     */
    static final class UniqueKeys extends AlterTableUniqueDelegate {

        UniqueKeys(Dialect dialect) {
            super(dialect);
        }

        /**
         * Leaves out the keys that Hibernate 6 adds to the column of a one-to-one association, and
         * Hibernate 7 to a set of values that can be null.
         */
        @Override
        public String getAlterTableToAddUniqueKeyCommand(
                UniqueKey uniqueKey, Metadata metadata, SqlStringGenerationContext context) {
            return isOfOneToOne(uniqueKey) || isOfSet(uniqueKey, metadata)
                    ? ""
                    : super.getAlterTableToAddUniqueKeyCommand(uniqueKey, metadata, context);
        }

        @Override
        public String getAlterTableToDropUniqueKeyCommand(
                UniqueKey uniqueKey, Metadata metadata, SqlStringGenerationContext context) {
            return isOfOneToOne(uniqueKey) || isOfSet(uniqueKey, metadata)
                    ? ""
                    : super.getAlterTableToDropUniqueKeyCommand(uniqueKey, metadata, context);
        }

        private static boolean isOfSet(UniqueKey uniqueKey, Metadata metadata) {
            for (final Collection collection : metadata.getCollectionBindings()) {
                if (collection.isSet() && collection.getCollectionTable() == uniqueKey.getTable()) {
                    final List<Column> columns = new ArrayList<>(collection.getKey().getColumns());
                    columns.addAll(collection.getElement().getColumns());
                    return columns.equals(uniqueKey.getColumns());
                }
            }
            return false;
        }

        private static boolean isOfOneToOne(UniqueKey uniqueKey) {
            if (uniqueKey.getColumns().size() != 1) {
                return false;
            }
            final Column column = uniqueKey.getColumns().get(0);
            return column.getValue() instanceof ManyToOne
                    && ((ManyToOne) column.getValue()).isLogicalOneToOne();
        }
    }
}
