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
import org.hibernate.community.dialect.MySQLLegacyDialect;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.descriptor.sql.internal.CapacityDependentDdlType;

/** MySQL and MariaDB with the column types and keys of uPortal 5.17, and ids in one-row tables. */
public class MySQLFrozenDialect extends MySQLLegacyDialect {

    private final UniqueDelegate uniqueKeys = new FrozenSchema.UniqueKeys(this);

    private static final long MAX_MEDIUMTEXT = 16_777_215;

    public MySQLFrozenDialect() {
        super(DatabaseVersion.make(5, 5));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerDouble(contributions, this, "double precision");
        FrozenSchema.register(contributions, this, Types.CLOB, "longtext");
        FrozenSchema.register(contributions, this, Types.TIME, "time");
        // PREF_NAME and PREF_VALUE of the portlet preferences: Hibernate 6 declares mediumtext
        FrozenSchema.register(
                contributions,
                CapacityDependentDdlType.builder(Types.VARCHAR, "longtext", "char", this)
                        .withTypeCapacity(getMaxVarcharLength(), "varchar($l)")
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

    @Override
    public UniqueDelegate getUniqueDelegate() {
        return uniqueKeys;
    }
}
