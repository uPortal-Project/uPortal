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
import org.hibernate.community.dialect.PostgreSQLLegacyDialect;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.service.ServiceRegistry;

/**
 * PostgreSQL with the column types and keys of uPortal 5.17.
 *
 * <p>The {@code @Lob} strings {@code UP_RAW_EVENTS.EVENT_DATA} and {@code
 * UP_ANALYTICS_EVENTS.EVENT_DATA} are {@code text} columns in every existing database. Hibernate
 * keeps their values as large objects and stores each object's OID in the column. Its own dialects
 * declare such a column as {@code oid}, so a new database would no longer match the existing ones.
 * Until a migration converts them, {@code vacuumlo} must not be run against a uPortal database: it
 * deletes large objects that are referenced only from {@code text} columns.
 */
public class PostgreSQLFrozenDialect extends PostgreSQLLegacyDialect {

    private final UniqueDelegate uniqueKeys = new FrozenSchema.UniqueKeys(this);

    public PostgreSQLFrozenDialect() {
        super(DatabaseVersion.make(10));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerDouble(contributions, this, "float8");
        FrozenSchema.register(contributions, this, Types.CLOB, "text");
        FrozenSchema.register(contributions, this, Types.TIMESTAMP, "timestamp");
        FrozenSchema.register(contributions, this, Types.TIME, "time");
        FrozenSchema.register(contributions, this, Types.BIGINT, "int8");
        FrozenSchema.register(contributions, this, Types.INTEGER, "int4");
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
