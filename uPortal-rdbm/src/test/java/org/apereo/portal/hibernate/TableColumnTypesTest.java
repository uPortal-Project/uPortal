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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Types;
import org.hibernate.dialect.HSQLDialect;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.dialect.SQLServerDialect;
import org.junit.jupiter.api.Test;

/** {@code PersistenceUnitDdlTest} checks the types that uPortal's own tables.xml uses. */
public class TableColumnTypesTest {

    private static class Oracle99Dialect extends HSQLDialect {}

    private static class SiteDialect extends Oracle99Dialect {}

    @Test
    public void findsTheDatabaseOfADialect() {
        assertEquals(TableColumnTypes.HSQLDB, TableColumnTypes.of(new HSQLDialect()));
        assertEquals(TableColumnTypes.POSTGRESQL, TableColumnTypes.of(new PostgreSQLDialect()));
        assertEquals(TableColumnTypes.MYSQL, TableColumnTypes.of(new MySQLDialect()));
        assertEquals(TableColumnTypes.SQL_SERVER, TableColumnTypes.of(new SQLServerDialect()));
        assertEquals(TableColumnTypes.ORACLE, TableColumnTypes.of(new SiteDialect()));
    }

    @Test
    public void longColumnsGetALargerType() {
        assertType("varchar(65535)", TableColumnTypes.MYSQL, Types.VARCHAR, 65535);
        assertType("longtext", TableColumnTypes.MYSQL, Types.VARCHAR, 65536);
        assertType("nvarchar(4000)", TableColumnTypes.SQL_SERVER, Types.VARCHAR, 4000);
        assertType("nvarchar(max)", TableColumnTypes.SQL_SERVER, Types.VARCHAR, 4001);
        assertType("varchar2(4000 char)", TableColumnTypes.ORACLE, Types.VARCHAR, 4000);
        assertType("clob", TableColumnTypes.ORACLE, Types.VARCHAR, 4001);

        assertType("tinyblob", TableColumnTypes.MYSQL, Types.VARBINARY, 255);
        assertType("blob", TableColumnTypes.MYSQL, Types.VARBINARY, 256);
        assertType("mediumblob", TableColumnTypes.MYSQL, Types.VARBINARY, 65536);
        assertType("longblob", TableColumnTypes.MYSQL, Types.VARBINARY, 16777216);
        assertType("varbinary(8000)", TableColumnTypes.SQL_SERVER, Types.VARBINARY, 8000);
        assertType("varbinary(MAX)", TableColumnTypes.SQL_SERVER, Types.VARBINARY, 8001);
        assertType("raw(2000)", TableColumnTypes.ORACLE, Types.VARBINARY, 2000);
        assertType("long raw", TableColumnTypes.ORACLE, Types.VARBINARY, 2001);
    }

    @Test
    public void columnWithoutLengthGets255() {
        assertType("varchar(255)", TableColumnTypes.POSTGRESQL, Types.VARCHAR, null);
    }

    @Test
    public void rejectsATypeWithoutAColumnType() {
        final TableDefinition.Column column = column(Types.ARRAY, null);
        assertThrows(
                IllegalArgumentException.class, () -> TableColumnTypes.HSQLDB.getTypeName(column));
    }

    private static void assertType(
            String expected, TableColumnTypes types, int sqlType, Integer length) {
        assertEquals(expected, types.getTypeName(column(sqlType, length)));
    }

    private static TableDefinition.Column column(int sqlType, Integer length) {
        final TableDefinition.Column column = new TableDefinition("T").addColumn("C", sqlType);
        column.setLength(length);
        return column;
    }
}
