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
import org.hibernate.community.dialect.OracleLegacyDialect;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.unique.AlterTableUniqueDelegate;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.sql.ast.spi.SqlAppender;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.jdbc.BooleanJdbcType;
import org.hibernate.type.descriptor.jdbc.spi.JdbcTypeRegistry;

/** Oracle with the column types and keys of uPortal 5.17. */
public class OracleFrozenDialect extends OracleLegacyDialect {

    private final UniqueDelegate uniqueKeys = new AlterTableUniqueDelegate(this);

    public OracleFrozenDialect() {
        super(DatabaseVersion.make(10));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerDouble(contributions, this, "binary_double");
        FrozenSchema.register(contributions, this, Types.BOOLEAN, "boolean");
        FrozenSchema.register(contributions, this, Types.CHAR, "char(1 char)");
        FrozenSchema.register(contributions, this, Types.TIMESTAMP, "timestamp(6)");
        FrozenSchema.register(contributions, this, Types.TIME, "date");
    }

    @Override
    public int getPreferredSqlTypeCodeForBoolean() {
        return Types.BOOLEAN;
    }

    @Override
    public void appendBooleanValueString(SqlAppender appender, boolean value) {
        appender.appendSql(value);
    }

    @Override
    public void contributeTypes(TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.contributeTypes(contributions, serviceRegistry);
        final JdbcTypeRegistry jdbcTypes =
                contributions.getTypeConfiguration().getJdbcTypeRegistry();
        jdbcTypes.addDescriptor(BooleanJdbcType.INSTANCE);
        jdbcTypes.addDescriptor(Types.CLOB, OracleClobJdbcType.INSTANCE);
        jdbcTypes.addDescriptor(SqlTypes.LONG32VARCHAR, OracleClobJdbcType.INSTANCE);
    }

    @Override
    public boolean supportsColumnCheck() {
        return false;
    }

    @Override
    public boolean supportsTableCheck() {
        return false;
    }

    @Override
    public UniqueDelegate getUniqueDelegate() {
        return uniqueKeys;
    }
}
