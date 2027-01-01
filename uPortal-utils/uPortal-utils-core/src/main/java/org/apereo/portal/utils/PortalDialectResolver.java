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
package org.apereo.portal.utils;

import org.apereo.portal.utils.hibernate7.dialects.PortalHsqlDialect;
import org.apereo.portal.utils.hibernate7.dialects.PortalMariaDBDialect;
import org.apereo.portal.utils.hibernate7.dialects.PortalMySQLDialect;
import org.apereo.portal.utils.hibernate7.dialects.PortalOracleDialect;
import org.apereo.portal.utils.hibernate7.dialects.PortalPostgreSQLDialect;
import org.apereo.portal.utils.hibernate7.dialects.PortalSQLServerDialect;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolver;

/**
 * Picks uPortal's dialect for a database before Hibernate's standard resolver does.
 *
 * <p>The dialect decides column types, the names of keys, and whether generated ids are backed by
 * sequences or by one-row tables. uPortal's dialects declare the schema of 6.0, which has other
 * column types than Hibernate's own dialects would choose. MySQL has no sequences, so only its ids
 * are in one-row tables.
 *
 * @see <a
 *     href="https://github.com/uPortal-Project/uPortal-start/blob/master/docs/db-upgrade-harness.md">DB
 *     upgrade harness</a>
 */
public class PortalDialectResolver implements DialectResolver {
    private static final long serialVersionUID = 1L;

    @Override
    public Dialect resolveDialect(DialectResolutionInfo info) {
        final String databaseName = info.getDatabaseName();
        if (databaseName == null) {
            return null;
        }
        switch (databaseName) {
            case "HSQL Database Engine":
                return new PortalHsqlDialect(info);
            case "PostgreSQL":
                return new PortalPostgreSQLDialect();
            case "MariaDB":
                return new PortalMariaDBDialect(info);
            case "MySQL":
                // MariaDB Connector/J with useMysqlMetadata=true
                return isMariaDb(info) ? new PortalMariaDBDialect(info) : new PortalMySQLDialect();
            case "Oracle":
                return new PortalOracleDialect();
            case "Microsoft SQL Server":
                return new PortalSQLServerDialect();
            default:
                return null;
        }
    }

    private static boolean isMariaDb(DialectResolutionInfo info) {
        final String version = info.getDatabaseVersion();
        return version != null && version.contains("MariaDB");
    }
}
