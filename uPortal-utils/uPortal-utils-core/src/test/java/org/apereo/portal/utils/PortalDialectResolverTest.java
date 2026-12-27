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

import static org.junit.Assert.assertEquals;

import java.sql.DatabaseMetaData;
import java.sql.Types;
import java.util.Collections;
import java.util.Map;
import org.hibernate.LockMode;
import org.hibernate.LockOptions;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.DatabaseVersion;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.jdbc.Size;
import org.hibernate.engine.jdbc.dialect.internal.StandardDialectResolver;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.junit.Test;

/**
 * The dialect uPortal uses for each database: {@link PortalDialectResolver} first, then Hibernate's
 * standard resolver, as {@code hibernate.dialect_resolvers} configures it. The dialect decides
 * column types and whether ids are backed by sequences or one-row tables, so these choices must not
 * move without a database migration.
 */
public class PortalDialectResolverTest {

    private static final String DIALECTS = "org.apereo.portal.utils.hibernate7.dialects.";

    @Test
    public void hsqldb() {
        assertDialect("HsqlFrozenDialect", "HSQL Database Engine", 2, 7, null);
    }

    @Test
    public void postgresql() {
        assertDialect("PostgreSQLFrozenDialect", "PostgreSQL", 18, 0, null);
        assertDialect("PostgreSQLFrozenDialect", "PostgreSQL", 16, 15, null);
        assertDialect("PostgreSQLFrozenDialect", "PostgreSQL", 14, 0, null);
    }

    @Test
    public void mysqlAndMariadb() {
        assertDialect("MySQLFrozenDialect", "MySQL", 8, 4, "MySQL Connector/J");
        // MySQL Connector/J reports MariaDB 10.x as 5.5.5-10.x
        assertDialect("MySQLCompressedFrozenDialect", "MySQL", 5, 5, "MySQL Connector/J");
        // MariaDB Connector/J with useMysqlMetadata=true
        assertDialect("MariaDBFrozenDialect", "MySQL", 12, 3, "MariaDB Connector/J");
        assertDialect("MariaDBFrozenDialect", "MySQL", 11, 4, "MariaDB Connector/J");
        // MariaDB Connector/J without it
        assertDialect("MariaDBFrozenDialect", "MariaDB", 12, 3, "MariaDB Connector/J");
        final DatabaseVersion version =
                resolve("MariaDB", 10, 6, "MariaDB Connector/J").getVersion();
        assertEquals(10, version.getMajor());
        assertEquals(6, version.getMinor());
    }

    @Test
    public void sqlServer() {
        assertDialect("SQLServerFrozenDialect", "Microsoft SQL Server", 17, 0, null);
        assertDialect("SQLServerFrozenDialect", "Microsoft SQL Server", 16, 0, null);
        assertDialect("SQLServerFrozenDialect", "Microsoft SQL Server", 12, 0, null);
    }

    /**
     * Hibernate reads the one-row id tables with the write lock hint. With holdlock, which
     * Hibernate 5 added, parallel inserts deadlock on SQL Server (ParallelIdAllocationTest).
     */
    @Test
    public void sqlServerWriteLockHintHasNoHoldLock() {
        final Dialect dialect = resolve("Microsoft SQL Server", 17, 0, null);
        assertEquals(
                "UP_MUTEX_SEQ with (updlock, rowlock)",
                dialect.appendLockHint(
                        new LockOptions(LockMode.PESSIMISTIC_WRITE), "UP_MUTEX_SEQ"));
        assertEquals(
                "T with (updlock, rowlock)",
                dialect.appendLockHint(new LockOptions(LockMode.WRITE), "T"));
        assertEquals(
                "T with (updlock, rowlock, nowait)",
                dialect.appendLockHint(
                        new LockOptions(LockMode.PESSIMISTIC_WRITE).setTimeOut(LockOptions.NO_WAIT),
                        "T"));
        // Unchanged from SQLServer2005Dialect
        assertEquals(
                "T with (holdlock,rowlock)",
                dialect.appendLockHint(new LockOptions(LockMode.PESSIMISTIC_READ), "T"));
        assertEquals(
                "T with (updlock,rowlock,readpast)",
                dialect.appendLockHint(
                        new LockOptions(LockMode.PESSIMISTIC_WRITE)
                                .setTimeOut(LockOptions.SKIP_LOCKED),
                        "T"));
        assertEquals("T", dialect.appendLockHint(new LockOptions(LockMode.READ), "T"));
    }

    @Test
    public void oracle() {
        assertDialect("OracleFrozenDialect", "Oracle", 23, 26, null);
        assertDialect("OracleFrozenDialect", "Oracle", 19, 0, null);
    }

    /**
     * The large-object strings (UP_RAW_EVENTS.EVENT_DATA, UP_ANALYTICS_EVENTS.EVENT_DATA) stay text
     * columns on PostgreSQL, as in every existing uPortal database (Hibernate 5.6.2+ would declare
     * them oid).
     */
    @Test
    public void postgresqlClobColumnsAreText() {
        final Dialect dialect = resolve("PostgreSQL", 16, 15, null);
        try (StandardServiceRegistry registry =
                new StandardServiceRegistryBuilder()
                        .applySetting(AvailableSettings.DIALECT, dialect)
                        .applySetting(AvailableSettings.ALLOW_METADATA_ON_BOOT, false)
                        .build()) {
            assertEquals(
                    "text",
                    new MetadataSources(registry)
                            .buildMetadata()
                            .getDatabase()
                            .getTypeConfiguration()
                            .getDdlTypeRegistry()
                            .getTypeName(Types.CLOB, Size.nil()));
        }
    }

    private static void assertDialect(
            String expected, String databaseName, int major, int minor, String driverName) {
        final Dialect dialect = resolve(databaseName, major, minor, driverName);
        assertEquals(
                databaseName + " " + major + "." + minor,
                DIALECTS + expected,
                dialect == null ? null : dialect.getClass().getName());
    }

    private static Dialect resolve(String databaseName, int major, int minor, String driverName) {
        final DialectResolutionInfo info =
                new DialectResolutionInfo() {
                    @Override
                    public String getDatabaseName() {
                        return databaseName;
                    }

                    @Override
                    public int getDatabaseMajorVersion() {
                        return major;
                    }

                    @Override
                    public int getDatabaseMinorVersion() {
                        return minor;
                    }

                    @Override
                    public String getDatabaseVersion() {
                        return major
                                + "."
                                + minor
                                + ("MariaDB Connector/J".equals(driverName) ? "-MariaDB" : "");
                    }

                    @Override
                    public DatabaseMetaData getDatabaseMetadata() {
                        return null;
                    }

                    @Override
                    public String getSQLKeywords() {
                        return "";
                    }

                    @Override
                    public Map<String, Object> getConfigurationValues() {
                        return Collections.emptyMap();
                    }

                    @Override
                    public String getDriverName() {
                        return driverName;
                    }

                    @Override
                    public int getDriverMajorVersion() {
                        return NO_VERSION;
                    }

                    @Override
                    public int getDriverMinorVersion() {
                        return NO_VERSION;
                    }
                };
        final Dialect dialect = new PortalDialectResolver().resolveDialect(info);
        return dialect != null ? dialect : new StandardDialectResolver().resolveDialect(info);
    }
}
