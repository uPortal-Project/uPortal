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

import org.apereo.portal.utils.hibernate7.dialects.HsqlFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.MariaDBFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.MySQLCompressedFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.MySQLFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.OracleFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.PostgreSQLFrozenDialect;
import org.apereo.portal.utils.hibernate7.dialects.SQLServerFrozenDialect;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolver;

/**
 * Picks uPortal's dialect for a database before Hibernate's standard resolver does.
 *
 * <p>The dialect decides column types, the names of keys, and whether generated ids are backed by
 * sequences or by one-row tables. Existing databases only keep working unchanged if none of that
 * moves, so each database gets a dialect that declares the schema of uPortal 5.17. Hibernate's own
 * dialects would use real sequences on SQL Server and MariaDB in place of the {@code UP_*_SEQ}
 * tables, and other column types on every database.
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
                return new HsqlFrozenDialect(info);
            case "PostgreSQL":
                return new PostgreSQLFrozenDialect();
            case "MariaDB":
                return new MariaDBFrozenDialect(info);
            case "MySQL":
                // MySQL Connector/J reports MariaDB 10.x as 5.5.5-10.x
                if (info.getDatabaseMajorVersion() == 5) {
                    return new MySQLCompressedFrozenDialect();
                }
                // MariaDB Connector/J with useMysqlMetadata=true
                return isMariaDb(info) ? new MariaDBFrozenDialect(info) : new MySQLFrozenDialect();
            case "Oracle":
                return new OracleFrozenDialect();
            case "Microsoft SQL Server":
                return new SQLServerFrozenDialect();
            default:
                return null;
        }
    }

    private static boolean isMariaDb(DialectResolutionInfo info) {
        final String version = info.getDatabaseVersion();
        return version != null && version.contains("MariaDB");
    }
}
