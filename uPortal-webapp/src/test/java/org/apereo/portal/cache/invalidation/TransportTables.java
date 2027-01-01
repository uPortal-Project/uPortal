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
package org.apereo.portal.cache.invalidation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.apache.tomcat.jdbc.pool.DataSource;

/**
 * The tables of both transports for their tests, on HSQLDB or on the database of the
 * uportal.test.db.* system properties.
 */
final class TransportTables {

    private TransportTables() {}

    /** The given database, or null for HSQLDB. */
    static String url() {
        return System.getProperty("uportal.test.db.url");
    }

    static String username() {
        return System.getProperty("uportal.test.db.username", "sa");
    }

    static String password() {
        return System.getProperty("uportal.test.db.password", "");
    }

    /** A pool as the portal has it. */
    static DataSource pool(String url, String username, String password) {
        final DataSource pool = new DataSource();
        pool.setUrl(url);
        pool.setUsername(username);
        pool.setPassword(password);
        pool.setInitialSize(1);
        pool.setMinIdle(1);
        pool.setRollbackOnReturn(true);
        pool.setJdbcInterceptors("ConnectionState(useEquals=true);StatementFinalizer");
        return pool;
    }

    /** Creates them as the portal does. With another column type, SQL Server takes more locks. */
    static void create(Connection connection) throws SQLException, IOException {
        drop(connection);
        final String script = script(connection.getMetaData().getDatabaseProductName());
        try (InputStream in =
                        TransportTables.class.getResourceAsStream(
                                "/org/apereo/portal/hibernate/ddl/" + script + ".sql");
                Statement statement = connection.createStatement()) {
            for (String sql : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (sql.startsWith("create table UP_CACHE_")
                        || sql.startsWith("create table UP_JGROUPS_SERVER ")) {
                    statement.execute(sql);
                }
            }
        }
    }

    static void drop(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS UP_CACHE_BATCH");
            statement.execute("DROP TABLE IF EXISTS UP_CACHE_SERVER");
            statement.execute("DROP TABLE IF EXISTS UP_JGROUPS_SERVER");
        }
    }

    private static String script(String product) {
        return switch (product) {
            case "PostgreSQL" -> "postgres-18";
            case "MySQL" -> "mysql-9.7";
            case "MariaDB" -> "mariadb-12.3";
            case "Microsoft SQL Server" -> "sqlserver-2025";
            case "Oracle" -> "oracle-23";
            case "HSQL Database Engine" -> "hsqldb";
            default -> throw new IllegalArgumentException(product);
        };
    }
}
