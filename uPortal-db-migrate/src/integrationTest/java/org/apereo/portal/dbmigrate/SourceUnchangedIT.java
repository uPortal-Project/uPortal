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

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.apereo.portal.dbmigrate.it.DbServer;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.apereo.portal.dbmigrate.it.TestDatabase;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.apereo.portal.dbmigrate.schema.Table;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The copy tool only reads its source. In every mode it works with a source user who may only read
 * ({@link DbServer#readOnly}), so a write fails the run, and every table, sequence and large object
 * of the source is the same before and after. The source is on each server of the run, the target
 * in this JVM's HSQLDB.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("sources")
public class SourceUnchangedIT {

    public static Collection<Kind> sources() {
        return DbServer.enabled();
    }

    private final Kind kind;

    public SourceUnchangedIT(Kind kind) {
        this.kind = kind;
    }

    @Test
    public void everyModeWorksWithAUserWhoMayOnlyRead() throws Exception {
        try (TestDatabase source = DbServer.shared(kind).create("rsrc");
                TestDatabase target = DbServer.shared(Kind.HSQLDB).create("rtgt")) {
            try (Connection c = source.connect()) {
                c.setAutoCommit(false); // PostgreSQL's large objects need a transaction
                Fixture.createSchema(c, kind.vendor());
                Fixture.insertRows(c, kind.vendor());
            }
            try (Connection c = target.connect()) {
                Fixture.createSchema(c, Vendor.HSQLDB);
            }
            TestDatabase reader = DbServer.shared(kind).readOnly(source);
            List<String> before = contents(source);
            Dialect dialect = schema(source).dialect();
            assertThrows(
                    SQLException.class,
                    () -> reader.execute("DELETE FROM " + dialect.qualify(name("UP_SEQUENCE"))),
                    "the user may only read");

            for (String[] mode : new String[][] {{"--dry-run"}, {}, {"--verify-only"}}) {
                List<String> options = new ArrayList<>(Arrays.asList(mode));
                if (kind == Kind.ORACLE) {
                    options.add("--source-schema");
                    options.add(name(source.name()));
                }
                ToolRun run =
                        ToolRun.run(reader, target, Fixture.RULES, options.toArray(new String[0]));
                assertEquals(DbMigrate.OK, run.status, run.toString());
                assertEquals(before, contents(source), "source after " + options);
                assertNull(schema(source).recordTable(), "the tool's own table");
            }
            assertEquals(30, target.scalar("SELECT COUNT(*) FROM UP_RAW_EVENTS"));
        }
    }

    /** A name in the case the server keeps it in. */
    private String name(String name) {
        return kind == Kind.POSTGRES
                ? name.toLowerCase(Locale.ROOT)
                : name.toUpperCase(Locale.ROOT);
    }

    private static SchemaModel schema(TestDatabase db) {
        return SchemaReader.read(
                new DriverManagerDataSource(db.url(), db.user(), db.password()), null);
    }

    /** Every table with a hash of its rows, every sequence with its next value, as the owner. */
    private List<String> contents(TestDatabase db) throws Exception {
        SchemaModel schema = schema(db);
        JdbcTemplate jdbc =
                new JdbcTemplate(new DriverManagerDataSource(db.url(), db.user(), db.password()));
        List<String> out = new ArrayList<>();
        try (Connection c = db.connect();
                Statement st = c.createStatement()) {
            for (Table t : schema.tables()) {
                out.add(
                        t.name()
                                + " "
                                + rows(st, "SELECT * FROM " + schema.dialect().qualify(t.name())));
            }
            if (kind == Kind.POSTGRES) {
                out.add(
                        "large objects "
                                + rows(st, "SELECT oid, lo_get(oid) FROM pg_largeobject_metadata"));
            }
        }
        for (String sequence : schema.sequences()) {
            out.add(sequence + " " + schema.dialect().readSequence(jdbc, sequence).nextValue());
        }
        return out;
    }

    /** The number of rows and a hash of them, in any order. */
    private static String rows(Statement st, String sql) throws Exception {
        List<String> rows = new ArrayList<>();
        try (ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                    int type = rs.getMetaData().getColumnType(i);
                    boolean binary =
                            type == Types.BLOB
                                    || type == Types.BINARY
                                    || type == Types.VARBINARY
                                    || type == Types.LONGVARBINARY;
                    row.append(binary ? Arrays.toString(rs.getBytes(i)) : rs.getString(i))
                            .append('|');
                }
                rows.add(row.toString());
            }
        }
        Collections.sort(rows);
        byte[] hash =
                MessageDigest.getInstance("SHA-256")
                        .digest(
                                rows.stream()
                                        .collect(Collectors.joining("\n"))
                                        .getBytes(StandardCharsets.UTF_8));
        return rows.size() + " rows " + Arrays.toString(hash);
    }
}
