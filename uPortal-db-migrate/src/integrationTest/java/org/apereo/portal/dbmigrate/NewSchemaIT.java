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
package org.apereo.portal.dbmigrate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apereo.portal.dbmigrate.it.DbServer;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.apereo.portal.dbmigrate.it.TestDatabase;
import org.junit.jupiter.api.Test;

/**
 * A copy from a 5.17 database into the 6.0 schema of the same vendor, where the two differ: IDs
 * from one-row tables go on in sequences (MariaDB, SQL Server), and 0 and 1 become booleans
 * (Oracle). The copy back shows that the new forms also work as a source.
 */
public class NewSchemaIT {

    @Test
    public void aCopyMovesGeneratorsAndBooleansToTheNewSchemaAndBack() throws Exception {
        for (Kind kind : DbServer.enabled()) {
            if (Fixture.hasNewSchema(kind.vendor())) {
                check(kind);
            }
        }
    }

    /**
     * A unique key on a column that can be NULL is a unique index with a filter on SQL Server. The
     * NULLs that it leaves out aren't duplicates, and other values that repeat still are. CODE is
     * NULL in every third row.
     */
    @Test
    public void repeatedNullsPassAUniqueIndexThatLeavesThemOut() throws Exception {
        if (!DbServer.isEnabled(Kind.SQLSERVER)) {
            return;
        }
        String index = "CREATE UNIQUE NONCLUSTERED INDEX UK_CODE ON UP_THING (CODE)";
        assertEquals(DbMigrate.OK, copyInto(index + " WHERE CODE IS NOT NULL", null));
        assertEquals(
                DbMigrate.PLAN_ERROR,
                copyInto(
                        index + " WHERE CODE IS NOT NULL",
                        "UPDATE UP_THING SET CODE = 'C1' WHERE THING_ID = 2"));
        assertEquals(DbMigrate.PLAN_ERROR, copyInto(index, null));
    }

    private static int copyInto(String index, String sourceChange) throws Exception {
        try (TestDatabase source = DbServer.shared(Kind.SQLSERVER).create("nsrc");
                TestDatabase target = DbServer.shared(Kind.SQLSERVER).create("ntgt")) {
            createSchema(source, false);
            try (Connection c = source.connect()) {
                Fixture.insertRows(c, Vendor.SQLSERVER);
            }
            if (sourceChange != null) {
                source.execute(sourceChange);
            }
            createSchema(target, true);
            target.execute(index);
            return copy(source, target).status;
        }
    }

    private static void check(Kind kind) throws Exception {
        try (TestDatabase old = DbServer.shared(kind).create("nold");
                TestDatabase current = DbServer.shared(kind).create("nnew");
                TestDatabase back = DbServer.shared(kind).create("nback")) {
            createSchema(old, false);
            createSchema(current, true);
            createSchema(back, false);
            try (Connection c = old.connect()) {
                Fixture.insertRows(c, kind.vendor());
            }
            List<Boolean> booleans = booleans(old);

            ToolRun there = copy(old, current);
            assertEquals(DbMigrate.OK, there.status, kind + ": " + there);
            assertEquals(booleans, booleans(current), kind.toString());

            ToolRun andBack = copy(current, back);
            assertEquals(DbMigrate.OK, andBack.status, kind + ": " + andBack);
            assertEquals(booleans, booleans(back), kind.toString());

            // The values CrossVendorCopyIT expects of a one-row table, drawn after the copy back
            assertEquals(26, next(current, "UP_THING_SEQ"), kind.toString());
            assertEquals(31, next(current, "UP_THING_SEQ"), kind.toString());
            assertEquals(6, next(current, "UP_THING_TYPE_SEQ"), kind.toString());
            assertEquals(2030, next(current, "UP_RAW_EVENTS_SEQ"), kind.toString());
        }
    }

    private static ToolRun copy(TestDatabase source, TestDatabase target) throws IOException {
        if (source.vendor() != Vendor.ORACLE) {
            return ToolRun.run(source, target, Fixture.RULES);
        }
        // Two users of one server share a URL, so the tool has to be told the schemas
        return ToolRun.run(
                source,
                target,
                Fixture.RULES,
                "--source-schema",
                source.user().toUpperCase(Locale.ROOT),
                "--target-schema",
                target.user().toUpperCase(Locale.ROOT));
    }

    private static void createSchema(TestDatabase db, boolean newSchema) throws SQLException {
        try (Connection c = db.connect()) {
            Fixture.createSchema(c, db.vendor(), newSchema);
        }
    }

    /** Every boolean of the fixture's rows, nulls included, in the order of the keys. */
    private static List<Boolean> booleans(TestDatabase db) throws SQLException {
        List<Boolean> out = new ArrayList<>();
        try (Connection c = db.connect();
                Statement st = c.createStatement()) {
            for (String sql :
                    new String[] {
                        "SELECT ENABLED FROM UP_THING_TYPE ORDER BY TYPE_ID",
                        "SELECT AGGREGATED FROM UP_RAW_EVENTS ORDER BY EVENT_ID"
                    }) {
                try (ResultSet rs = st.executeQuery(sql)) {
                    while (rs.next()) {
                        boolean value = rs.getBoolean(1);
                        out.add(rs.wasNull() ? null : value);
                    }
                }
            }
        }
        return out;
    }

    private static long next(TestDatabase db, String sequence) throws SQLException {
        return db.scalar(
                db.vendor() == Vendor.ORACLE
                        ? "SELECT " + sequence + ".NEXTVAL FROM DUAL"
                        : "SELECT NEXT VALUE FOR " + sequence);
    }
}
