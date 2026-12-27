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
package org.apereo.portal.utils.hibernate6.dialects;

import java.sql.Types;
import org.hibernate.boot.model.TypeContributions;
import org.hibernate.dialect.HSQLDialect;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.service.ServiceRegistry;

/** HSQLDB with the column types and keys of uPortal 5.17. */
public class HsqlFrozenDialect extends HSQLDialect {

    private final UniqueDelegate uniqueKeys = new FrozenSchema.UniqueKeys(this);

    public HsqlFrozenDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerDouble(contributions, this, "double");
        FrozenSchema.register(contributions, this, Types.TIMESTAMP, "timestamp");
        FrozenSchema.register(contributions, this, Types.TIME, "time");
        FrozenSchema.register(contributions, this, Types.CLOB, "clob($l)");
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
