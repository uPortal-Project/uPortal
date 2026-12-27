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
package org.apereo.portal.hibernate;

import java.sql.Types;
import org.hibernate.dialect.Dialect;

/**
 * The column types that {@code tables.xml} gets on each database: the ones that Hibernate 5.6 gave
 * them, which existing databases have. They are written out here because Hibernate's own choice
 * changes with its version. Hibernate picks others for VARBINARY and TIMESTAMP, for example.
 */
enum TableColumnTypes {
    /** Also stands in for a database that isn't listed here */
    HSQLDB,
    POSTGRESQL,
    MYSQL,
    SQL_SERVER,
    ORACLE;

    /** What Hibernate takes for a column without a length */
    private static final int DEFAULT_LENGTH = 255;

    /**
     * Goes by the names of the dialect and its superclasses: Hibernate moves the old dialects to
     * another package, and changes which class they extend.
     */
    static TableColumnTypes of(Dialect dialect) {
        for (Class<?> type = dialect.getClass(); type != null; type = type.getSuperclass()) {
            final String name = type.getSimpleName();
            if (name.startsWith("Postgre")) {
                return POSTGRESQL;
            }
            if (name.startsWith("MySQL") || name.startsWith("MariaDB")) {
                return MYSQL;
            }
            if (name.startsWith("SQLServer")) {
                return SQL_SERVER;
            }
            if (name.startsWith("Oracle")) {
                return ORACLE;
            }
        }
        return HSQLDB;
    }

    /** The type of the column in a create table statement, with its length if it takes one. */
    String getTypeName(TableDefinition.Column column) {
        final int length = column.getLength() == null ? DEFAULT_LENGTH : column.getLength();
        switch (column.getSqlType()) {
            case Types.BIT:
            case Types.BOOLEAN:
                return pick("boolean", "boolean", "bit", "bit", "number(1,0)");
            case Types.TINYINT:
                return pick("tinyint", "int2", "tinyint", "smallint", "number(3,0)");
            case Types.SMALLINT:
                return pick("smallint", "int2", "smallint", "smallint", "number(5,0)");
            case Types.INTEGER:
                return pick("integer", "int4", "integer", "int", "number(10,0)");
            case Types.BIGINT:
            case Types.NUMERIC:
            case Types.DECIMAL:
                return pick(
                        "numeric",
                        "numeric(19, 2)",
                        "decimal(19,2)",
                        "numeric(19,2)",
                        "number(19,2)");
            case Types.FLOAT:
            case Types.REAL:
                return pick("float", "float4", "float", "float", "float");
            case Types.DOUBLE:
                return pick(
                        "double",
                        "float8",
                        "double precision",
                        "double precision",
                        "double precision");
            case Types.CHAR:
                return pick(
                        "char(" + length + ")", "char(1)", "char(1)", "char(1)", "char(1 char)");
            case Types.VARCHAR:
                return varchar(length);
            case Types.NVARCHAR:
                return (this == ORACLE ? "nvarchar2(" : "nvarchar(") + length + ")";
            case Types.LONGVARCHAR:
                return pick("longvarchar", "text", "longtext", "varchar(MAX)", "long");
            case Types.CLOB:
                return pick("longvarchar", "text", "longtext", "varchar(MAX)", "clob");
            case Types.DATE:
                return pick("date", "date", "date", "datetime", "date");
            case Types.TIME:
                return pick("time", "time", "time", "datetime", "date");
            case Types.TIMESTAMP:
                return pick(
                        "timestamp(6)",
                        "timestamp(6)",
                        "datetime(6)",
                        "datetime2(6)",
                        "timestamp(6)");
            case Types.BINARY:
            case Types.VARBINARY:
                return varbinary(length);
            case Types.LONGVARBINARY:
                return pick(
                        "longvarbinary",
                        "bytea",
                        length <= 16777215 ? "mediumblob" : "longblob",
                        "varbinary(MAX)",
                        "long raw");
            case Types.BLOB:
                return pick("longvarbinary", "oid", "longblob", "varbinary(MAX)", "blob");
            default:
                throw new IllegalArgumentException(
                        "No column type for the java.sql.Types value "
                                + column.getSqlType()
                                + " of column '"
                                + column.getName()
                                + "'");
        }
    }

    private String varchar(int length) {
        if (this == MYSQL && length > 65535) {
            return "longtext";
        }
        if (this == SQL_SERVER && length > 8000) {
            return "varchar(MAX)";
        }
        if (this == ORACLE) {
            return length > 4000 ? "clob" : "varchar2(" + length + " char)";
        }
        return "varchar(" + length + ")";
    }

    private String varbinary(int length) {
        switch (this) {
            case POSTGRESQL:
                return "bytea";
            case MYSQL:
                if (length <= 255) {
                    return "tinyblob";
                }
                if (length <= 65535) {
                    return "blob";
                }
                return length <= 16777215 ? "mediumblob" : "longblob";
            case SQL_SERVER:
                return length > 8000 ? "varbinary(MAX)" : "varbinary(" + length + ")";
            case ORACLE:
                return length > 2000 ? "long raw" : "raw(" + length + ")";
            default:
                return "varbinary(" + length + ")";
        }
    }

    private String pick(
            String hsqldb, String postgresql, String mysql, String sqlServer, String oracle) {
        switch (this) {
            case POSTGRESQL:
                return postgresql;
            case MYSQL:
                return mysql;
            case SQL_SERVER:
                return sqlServer;
            case ORACLE:
                return oracle;
            default:
                return hsqldb;
        }
    }
}
