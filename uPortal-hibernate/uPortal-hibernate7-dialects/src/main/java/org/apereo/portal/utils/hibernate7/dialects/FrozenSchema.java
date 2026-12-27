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
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.dialect.Dialect;
import org.hibernate.type.descriptor.sql.DdlType;
import org.hibernate.type.descriptor.sql.internal.CapacityDependentDdlType;
import org.hibernate.type.descriptor.sql.internal.DdlTypeImpl;

/**
 * What uPortal's dialects share so that Hibernate declares the schema of uPortal 5.17. The dialects
 * also refuse the check constraints that Hibernate adds to enum and boolean columns, and to a table
 * for its discriminator and the positions of a list.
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

    /** Hibernate declares a double as {@code float(53)}. */
    static void registerDouble(TypeContributions contributions, Dialect dialect, String typeName) {
        register(contributions, dialect, Types.DOUBLE, typeName);
        register(contributions, dialect, Types.FLOAT, typeName);
    }

    /** The types of MySQL and MariaDB. */
    static void registerMySqlTypes(
            TypeContributions contributions, Dialect dialect, int maxVarcharLength) {
        registerDouble(contributions, dialect, "double precision");
        register(contributions, dialect, Types.TIME, "time");
        register(contributions, dialect, Types.TIMESTAMP, "datetime(6)");
        // PREF_NAME and PREF_VALUE of the portlet preferences: Hibernate declares mediumtext
        register(
                contributions,
                CapacityDependentDdlType.builder(Types.VARCHAR, "longtext", "char", dialect)
                        .withTypeCapacity(maxVarcharLength, "varchar($l)")
                        .withTypeCapacity(MAX_MEDIUMTEXT, "longtext")
                        .build());
    }
}
