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

import org.hibernate.boot.model.TypeContributions;
import org.hibernate.community.dialect.MariaDBLegacyDialect;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.sequence.NoSequenceSupport;
import org.hibernate.dialect.sequence.SequenceSupport;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.service.ServiceRegistry;

/**
 * MariaDB with the column types and keys of uPortal 5.17, and ids in one-row tables.
 *
 * <p>MariaDB can't use the dialect of MySQL. In a delete, Hibernate 7 puts a subquery into another
 * one there, and MariaDB doesn't find the columns of the outer table in it.
 */
public class MariaDBFrozenDialect extends MariaDBLegacyDialect {

    private final UniqueDelegate uniqueKeys = new FrozenSchema.UniqueKeys(this);

    /** Takes the version of the server, because Hibernate uses what each version can do. */
    public MariaDBFrozenDialect(DialectResolutionInfo info) {
        super(DatabaseVersion.make(info.getDatabaseMajorVersion(), info.getDatabaseMinorVersion()));
    }

    @Override
    protected void registerColumnTypes(
            TypeContributions contributions, ServiceRegistry serviceRegistry) {
        super.registerColumnTypes(contributions, serviceRegistry);
        FrozenSchema.registerMySqlTypes(contributions, this, getMaxVarcharLength());
    }

    /** The ids of uPortal 5.17 are in one-row tables. */
    @Override
    public SequenceSupport getSequenceSupport() {
        return NoSequenceSupport.INSTANCE;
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
