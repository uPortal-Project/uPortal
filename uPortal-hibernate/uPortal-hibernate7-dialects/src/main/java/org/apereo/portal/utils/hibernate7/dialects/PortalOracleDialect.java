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
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.OracleDialect;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.jdbc.spi.JdbcTypeRegistry;

/** Oracle 23 without checks. */
public class PortalOracleDialect extends OracleDialect {

    public PortalOracleDialect() {
        super(DatabaseVersion.make(23, 26));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        PortalColumnTypes.register(contributions, this, Types.CHAR, "char(1 char)");
        PortalColumnTypes.register(contributions, this, Types.TIME, "date");
    }

    @Override
    public void contributeTypes(TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.contributeTypes(contributions, serviceRegistry);
        final JdbcTypeRegistry jdbcTypes =
                contributions.getTypeConfiguration().getJdbcTypeRegistry();
        jdbcTypes.addDescriptor(Types.CLOB, OracleClobJdbcType.INSTANCE);
        // A String that is too long for varchar2, such as the value of a portlet preference
        jdbcTypes.addDescriptor(SqlTypes.MATERIALIZED_CLOB, OracleClobJdbcType.INSTANCE);
        jdbcTypes.addDescriptor(SqlTypes.LONG32VARCHAR, OracleClobJdbcType.INSTANCE);
    }

    @Override
    public int getDefaultTimestampPrecision() {
        return PortalColumnTypes.TIMESTAMP_DIGITS;
    }

    @Override
    public boolean supportsColumnCheck() {
        return false;
    }

    @Override
    public boolean supportsTableCheck() {
        return false;
    }
}
