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
package org.apereo.portal.test.golden;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;
import javax.sql.DataSource;

/**
 * The database the JPA/DAO tests run on (dataSource.properties, set by db-integration.yml). Goldens
 * are recorded on {@link #HSQLDB}; each documented difference of another vendor is keyed by this
 * enum.
 */
public enum DatabaseVendor {
    HSQLDB,
    POSTGRESQL,
    MYSQL,
    MARIADB,
    SQLSERVER,
    ORACLE;

    public static DatabaseVendor of(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            return of(connection.getMetaData());
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read the database metadata", e);
        }
    }

    public static DatabaseVendor of(DatabaseMetaData metaData) throws SQLException {
        final String product = metaData.getDatabaseProductName().toLowerCase(Locale.ROOT);
        final String version =
                String.valueOf(metaData.getDatabaseProductVersion()).toLowerCase(Locale.ROOT);
        final String driver = String.valueOf(metaData.getDriverName()).toLowerCase(Locale.ROOT);
        if (product.contains("hsql")) {
            return HSQLDB;
        }
        if (product.contains("postgres")) {
            return POSTGRESQL;
        }
        // db-integration.yml connects to MariaDB with useMysqlMetadata=true (Hibernate 4.3 has no
        // dialect for the product name "MariaDB"), so look at the version and driver as well
        if (product.contains("mariadb")
                || version.contains("mariadb")
                || driver.contains("mariadb")) {
            return MARIADB;
        }
        if (product.contains("mysql")) {
            return MYSQL;
        }
        if (product.contains("microsoft") || product.contains("sql server")) {
            return SQLSERVER;
        }
        if (product.contains("oracle")) {
            return ORACLE;
        }
        throw new IllegalStateException("Unknown database: " + product + " " + version);
    }

    /** A string as it reads back from this database: Oracle stores the empty string as null. */
    public String storedString(String value) {
        return this == ORACLE && value != null && value.isEmpty() ? null : value;
    }

    /** Lower-case name used in messages and file names */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
