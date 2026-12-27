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
import org.hibernate.Length;
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.jdbc.Size;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.Type;
import org.hibernate.type.descriptor.sql.internal.CapacityDependentDdlType;
import org.hibernate.type.descriptor.sql.internal.DdlTypeImpl;
import org.hibernate.type.descriptor.sql.spi.DdlTypeRegistry;

/** MySQL 9.7 without checks. */
public class PortalMySQLDialect extends MySQLDialect {

    private static final long MAX_MEDIUMTEXT = 16_777_215;

    public PortalMySQLDialect() {
        super(DatabaseVersion.make(9, 7));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        PortalMySQLDialect.registerColumnTypes(contributions, this, getMaxVarcharLength());
    }

    /** The types of MySQL and MariaDB. */
    static void registerColumnTypes(
            TypeContributions contributions, Dialect dialect, int maxVarcharLength) {
        // Hibernate declares an enum column, which has to change for each new value
        PortalColumnTypes.register(contributions, new EnumAsText(dialect));
        // TD_TIME of the statistics has whole minutes
        PortalColumnTypes.register(contributions, dialect, Types.TIME, "time");
        // PREF_NAME and PREF_VALUE of the portlet preferences: Hibernate declares mediumtext
        PortalColumnTypes.register(
                contributions,
                CapacityDependentDdlType.builder(Types.VARCHAR, "longtext", "char", dialect)
                        .withTypeCapacity(maxVarcharLength, "varchar($l)")
                        .withTypeCapacity(MAX_MEDIUMTEXT, "longtext")
                        .build());
    }

    @Override
    public boolean supportsColumnCheck() {
        return false;
    }

    @Override
    public boolean supportsTableCheck() {
        return false;
    }

    private static final class EnumAsText extends DdlTypeImpl {

        EnumAsText(Dialect dialect) {
            super(SqlTypes.ENUM, "varchar($l)", dialect);
        }

        @Override
        public String getTypeName(Size size, Type type, DdlTypeRegistry registry) {
            final Long length = size.getLength();
            return getTypeName(length == null ? Long.valueOf(Length.DEFAULT) : length, null, null);
        }
    }
}
