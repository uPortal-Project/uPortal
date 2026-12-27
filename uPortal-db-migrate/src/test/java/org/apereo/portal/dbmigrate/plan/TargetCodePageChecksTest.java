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
package org.apereo.portal.dbmigrate.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLSyntaxErrorException;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apereo.portal.dbmigrate.Fixture;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * The plan refuses source text that a target column's character set can't hold (MOD-I202). HSQLDB
 * holds every character, so the target encodings are given here; CopyFaultIT reads them from the
 * real servers.
 */
public class TargetCodePageChecksTest {

    private static final AtomicInteger RUN = new AtomicInteger();
    private static final TextEncoding CP1252 = TextEncoding.forSqlServerCodePage(1252);

    private SingleConnectionDataSource source;
    private SingleConnectionDataSource target;

    @Before
    public void setUp() throws Exception {
        int n = RUN.incrementAndGet();
        source =
                new SingleConnectionDataSource("jdbc:hsqldb:mem:dbmig_cp_src_" + n, "SA", "", true);
        target =
                new SingleConnectionDataSource("jdbc:hsqldb:mem:dbmig_cp_tgt_" + n, "SA", "", true);
        try (Connection s = source.getConnection();
                Connection t = target.getConnection()) {
            Fixture.createSchema(s, Vendor.HSQLDB);
            Fixture.insertRows(s, Vendor.HSQLDB);
            Fixture.createSchema(t, Vendor.HSQLDB);
        }
    }

    @After
    public void tearDown() throws Exception {
        for (SingleConnectionDataSource ds : List.of(source, target)) {
            try (Statement st = ds.getConnection().createStatement()) {
                st.execute("SHUTDOWN");
            }
            ds.destroy();
        }
    }

    private MigrationPlan plan() {
        SchemaProfile profile = SchemaProfile.load("5.17");
        org.apereo.portal.dbmigrate.rules.RuleSet rules =
                org.apereo.portal.dbmigrate.rules.RuleSet.parse(Fixture.RULES, "fixture");
        profile.generators().addRules(rules);
        return new Planner(profile, profile, rules, Collections.emptyList())
                .plan(SchemaReader.read(source, null), SchemaReader.read(target, null));
    }

    /** TITLE in windows-1252 on the target, everything else Unicode; the source all Unicode. */
    private MigrationPlan check() {
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                new JdbcTemplate(source),
                (table, column) ->
                        "UP_THING".equals(table) && "TITLE".equals(column.name()) ? CP1252 : null,
                (table, column) -> null);
        return plan;
    }

    @Test
    public void textTheTargetHoldsPasses() {
        // The fixture's titles are "Thing <n> é" and one empty string: all windows-1252
        MigrationPlan plan = check();
        assertEquals(plan.errors().toString(), 0, plan.errors().size());
    }

    @Test
    public void anEmojiTheTargetCannotHoldFailsThePlanWithTheRowKey() throws Exception {
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = 'Thing 9 🌱' WHERE THING_ID = 9");
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = 'Thing 12 研究' WHERE THING_ID = 12");
        MigrationPlan plan = check();
        assertEquals(plan.errors().toString(), 1, plan.errors().size());
        String error = plan.errors().get(0);
        assertTrue(error, error.contains("UP_THING.TITLE holds windows-1252 only"));
        assertTrue(error, error.contains("2 source rows of UP_THING.TITLE"));
        assertTrue(error, error.contains("THING_ID = 9 has U+1F331"));
    }

    @Test
    public void onlyTheLastOfTheseErrorsSaysWhatToDo() {
        JdbcTemplate s = new JdbcTemplate(source);
        s.update("UPDATE UP_THING SET TITLE = ?, CODE = ? WHERE THING_ID = 9", "\u7814", "\u7814");
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                s,
                (table, column) -> List.of("CODE", "TITLE").contains(column.name()) ? CP1252 : null,
                (table, column) -> null);
        assertEquals(plan.errors().toString(), 2, plan.errors().size());
        assertTrue(plan.errors().get(0), plan.errors().get(0).endsWith("has U+7814"));
        assertTrue(
                plan.errors().get(1),
                plan.errors()
                        .get(1)
                        .endsWith(
                                "has U+7814. To copy this data, replace those characters in the"
                                        + " source and copy again, or copy to a database with"
                                        + " a Unicode character set"));
    }

    @Test
    public void theAdviceForSqlServerNamesTheOtherDatabasesAndNvarchar() {
        assertEquals(
                "To copy this data, replace those characters in the source and copy again, or copy"
                        + " to a database with a Unicode character set, such as PostgreSQL, MySQL,"
                        + " MariaDB or Oracle with UTF-8. uPortal's own columns are nvarchar"
                        + " on SQL Server, but a portlet's can be varchar",
                TargetCodePageChecks.advice(Vendor.SQLSERVER));
    }

    @Test
    public void aSourceColumnInTheSameCodePageIsNotRead() throws Exception {
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = 'Thing 9 🌱' WHERE THING_ID = 9");
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                new JdbcTemplate(source),
                (table, column) -> "TITLE".equals(column.name()) ? CP1252 : null,
                (table, column) -> "TITLE".equals(column.name()) ? CP1252 : null);
        // A source in windows-1252 can't hold the emoji either; the check trusts its catalog
        assertEquals(plan.errors().toString(), 0, plan.errors().size());
    }

    /** An unpaired surrogate in rows 9 and 12. */
    private void unpairedSurrogates() {
        JdbcTemplate s = new JdbcTemplate(source);
        s.update("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 9", "Thing 9 \uD800");
        s.update("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 12", "\uDF31 Thing 12");
    }

    private MigrationPlan check(TextEncoding targetTitle, TextEncoding sourceTitle) {
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                new JdbcTemplate(source),
                (table, column) -> "TITLE".equals(column.name()) ? targetTitle : null,
                (table, column) -> "TITLE".equals(column.name()) ? sourceTitle : null);
        return plan;
    }

    @Test
    public void anUnpairedSurrogateForAUtf8TargetIsAWarningWithTheRowKey() {
        unpairedSurrogates();
        for (TextEncoding utf8 : new TextEncoding[] {null, TextEncoding.UNICODE}) {
            MigrationPlan plan = check(utf8, TextEncoding.UTF16);
            assertEquals(plan.errors().toString(), 0, plan.errors().size());
            assertEquals(plan.warnings().toString(), 1, plan.warnings().size());
            assertEquals(
                    "2 source rows of UP_THING.TITLE have an unpaired UTF-16 surrogate, which"
                            + " HSQLDB can't store in UP_THING.TITLE: its driver writes a"
                            + " replacement character or refuses the row, and verification"
                            + " reports the row as MISMATCH. Fix them in the source, then copy;"
                            + " the one with THING_ID = 9 has U+D800",
                    plan.warnings().get(0));
        }
    }

    @Test
    public void unpairedSurrogatesAreLookedForOnlyWhereTheSourceCanHoldThem() {
        unpairedSurrogates();
        // A UTF-16 target stores them as they are
        assertTrue(check(TextEncoding.UTF16, TextEncoding.UTF16).warnings().isEmpty());
        // A UTF-8 source has none to find
        assertTrue(check(null, null).warnings().isEmpty());
        assertTrue(check(null, TextEncoding.UNICODE).warnings().isEmpty());
        // Without any, nothing is reported
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = 'Thing' WHERE THING_ID IN (9, 12)");
        assertTrue(check(null, TextEncoding.UTF16).warnings().isEmpty());
    }

    @Test
    public void anUnpairedSurrogateForACodePageTargetFailsThePlan() {
        unpairedSurrogates();
        MigrationPlan plan = check(CP1252, TextEncoding.UTF16);
        assertEquals(plan.errors().toString(), 1, plan.errors().size());
        assertTrue(plan.errors().get(0), plan.errors().get(0).contains("THING_ID = 9 has U+D800."));
    }

    /** Counts the reads of the source. */
    private static final class CountingJdbc extends JdbcTemplate {
        int reads;

        CountingJdbc(SingleConnectionDataSource ds) {
            super(ds);
        }

        @Override
        public <T> T execute(org.springframework.jdbc.core.ConnectionCallback<T> action) {
            reads++;
            return super.execute(action);
        }
    }

    @Test
    public void aTableIsReadOnceForAllItsColumns() {
        JdbcTemplate s = new JdbcTemplate(source);
        s.update("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 14", "Thing 14 \uD83C\uDF31");
        s.update("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 11", "Thing 11 \uD800");
        s.update("UPDATE UP_THING SET CODE = ? WHERE THING_ID = 10", "C\u7814");
        MigrationPlan plan = plan();
        CountingJdbc counting = new CountingJdbc(source);
        // CODE in windows-1252 on the target, TITLE in UTF-8 from a UTF-16 source
        TargetCodePageChecks.check(
                plan,
                counting,
                (table, column) ->
                        "UP_THING".equals(table) && "CODE".equals(column.name()) ? CP1252 : null,
                (table, column) -> "UP_THING".equals(table) ? TextEncoding.UTF16 : null);
        assertEquals(1, counting.reads);
        assertEquals(plan.errors().toString(), 1, plan.errors().size());
        assertTrue(
                plan.errors().get(0),
                plan.errors()
                        .get(0)
                        .contains(
                                "1 source rows of UP_THING.CODE have other characters: the one"
                                        + " with THING_ID = 10 has U+7814."));
        assertEquals(plan.warnings().toString(), 1, plan.warnings().size());
        assertTrue(
                plan.warnings().get(0),
                plan.warnings().get(0).startsWith("1 source rows of UP_THING.TITLE"));
        // The emoji is a pair: only the unpaired surrogate of row 11 counts
        assertTrue(
                plan.warnings().get(0),
                plan.warnings().get(0).endsWith("THING_ID = 11 has U+D800"));
    }

    /**
     * A source whose result sets refuse a column before the last one read in the row, as SQL
     * Server's adaptive response buffering may after a streamed CLOB or nvarchar(max).
     */
    private static final class InOrderJdbc extends JdbcTemplate {
        InOrderJdbc(SingleConnectionDataSource ds) {
            super(ds);
        }

        @Override
        public <T> T execute(org.springframework.jdbc.core.ConnectionCallback<T> action) {
            return super.execute(
                    (org.springframework.jdbc.core.ConnectionCallback<T>)
                            c -> action.doInConnection(inOrder(c)));
        }

        private static <T> T proxy(Class<T> type, Object target, InvocationHandler h) {
            return type.cast(
                    Proxy.newProxyInstance(
                            TargetCodePageChecksTest.class.getClassLoader(),
                            new Class<?>[] {type},
                            h));
        }

        private static Object call(Method m, Object target, Object[] args) throws Throwable {
            try {
                return m.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        static Connection inOrder(Connection c) {
            return proxy(
                    Connection.class,
                    c,
                    (p, m, a) -> {
                        Object r = call(m, c, a);
                        return r instanceof PreparedStatement
                                ? statement((PreparedStatement) r)
                                : r;
                    });
        }

        static PreparedStatement statement(PreparedStatement ps) {
            return proxy(
                    PreparedStatement.class,
                    ps,
                    (p, m, a) -> {
                        Object r = call(m, ps, a);
                        return r instanceof ResultSet ? rows((ResultSet) r) : r;
                    });
        }

        static ResultSet rows(ResultSet rs) {
            int[] last = {0};
            return proxy(
                    ResultSet.class,
                    rs,
                    (p, m, a) -> {
                        if ("next".equals(m.getName())) {
                            last[0] = 0;
                        } else if (m.getName().startsWith("get")
                                && a != null
                                && a.length >= 1
                                && a[0] instanceof Integer) {
                            int column = (Integer) a[0];
                            if (column < last[0]) {
                                throw new SQLException(
                                        "column " + column + " read after column " + last[0]);
                            }
                            last[0] = column;
                        }
                        return call(m, rs, a);
                    });
        }
    }

    @Test
    public void twoLargeTextColumnsAreReadInOrderAfterTheKey() throws Exception {
        for (SingleConnectionDataSource ds : List.of(source, target)) {
            new JdbcTemplate(ds).execute("ALTER TABLE UP_THING ADD COLUMN NOTES CLOB(1M)");
        }
        JdbcTemplate s = new JdbcTemplate(source);
        s.update("UPDATE UP_THING SET NOTES = BODY");
        s.update(
                "UPDATE UP_THING SET BODY = ? WHERE THING_ID = 4",
                "body \uD800 " + "x".repeat(9000));
        s.update(
                "UPDATE UP_THING SET NOTES = ? WHERE THING_ID = 6",
                "notes " + "y".repeat(9000) + "\uDC00");
        s.update("UPDATE UP_THING SET BODY = ? WHERE THING_ID = 8", "\uDBFF body");
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                new InOrderJdbc(source),
                (table, column) -> null,
                (table, column) -> "UP_THING".equals(table) ? TextEncoding.UTF16 : null);
        assertEquals(plan.errors().toString(), 0, plan.errors().size());
        assertEquals(plan.warnings().toString(), 2, plan.warnings().size());
        String body =
                plan.warnings().stream().filter(w -> w.contains("UP_THING.BODY")).findFirst().get();
        assertTrue(body, body.startsWith("2 source rows of UP_THING.BODY"));
        assertTrue(body, body.endsWith("THING_ID = 4 has U+D800"));
        String notes =
                plan.warnings().stream()
                        .filter(w -> w.contains("UP_THING.NOTES"))
                        .findFirst()
                        .get();
        assertTrue(notes, notes.startsWith("1 source rows of UP_THING.NOTES"));
        assertTrue(notes, notes.endsWith("THING_ID = 6 has U+DC00"));
    }

    @Test
    public void hsqldbColumnsStoreUtf16() {
        MigrationPlan plan = plan();
        List<String> unknown = new java.util.ArrayList<>();
        TargetCodePageChecks.Encodings e =
                TargetCodePageChecks.read(plan.source(), new JdbcTemplate(source), unknown);
        assertSame(
                TextEncoding.UTF16,
                e.of("UP_THING", plan.source().table("UP_THING").column("TITLE")));
        assertTrue(unknown.isEmpty());
    }

    @Test
    public void hsqldbHoldsEveryCharacter() throws Exception {
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = 'Thing 9 🌱' WHERE THING_ID = 9");
        MigrationPlan plan = plan();
        new JdbcTemplate(source)
                .update("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 12", "Thing 12 \uD800");
        TargetCodePageChecks.check(plan, new JdbcTemplate(source), new JdbcTemplate(target));
        assertEquals(plan.errors().toString(), 0, plan.errors().size());
        // Unpaired surrogates included
        assertTrue(plan.warnings().toString(), plan.warnings().isEmpty());
        assertTrue(
                plan.warnings().toString(),
                plan.warnings().stream().noneMatch(w -> w.contains("character set")));
    }

    /**
     * A text column in the primary key is selected as a key and as a probed value. Oracle refuses
     * to order by a name that appears twice in the select list (ORA-00960), which the copy from
     * oracle-xe-21 into SQL Server met.
     */
    @Test
    public void aTextColumnInThePrimaryKeyIsReadOnOracle() {
        new JdbcTemplate(source)
                .update(
                        "UPDATE UP_SEQUENCE SET SEQUENCE_NAME = ? WHERE SEQUENCE_NAME = 'UP_GROUP'",
                        "UP_GROUP \uD83C\uDF31");
        MigrationPlan plan = plan();
        TargetCodePageChecks.check(
                plan,
                new OracleOrderByRules(source),
                (table, column) ->
                        "UP_SEQUENCE".equals(table) && "SEQUENCE_NAME".equals(column.name())
                                ? CP1252
                                : null,
                (table, column) -> null);
        assertEquals(plan.errors().toString(), 1, plan.errors().size());
        String error = plan.errors().get(0);
        assertTrue(error, error.contains("1 source rows of UP_SEQUENCE.SEQUENCE_NAME"));
        assertTrue(error, error.contains("SEQUENCE_NAME = UP_GROUP \uD83C\uDF31 has U+1F331."));
    }

    /** Refuses ORDER BY a column name that the select list has twice, as Oracle does. */
    private static final class OracleOrderByRules extends JdbcTemplate {
        private static final Pattern SELECT =
                Pattern.compile("SELECT (.*) FROM .* ORDER BY (.*)", Pattern.DOTALL);

        OracleOrderByRules(SingleConnectionDataSource ds) {
            super(ds);
        }

        private static void refuseAmbiguousOrder(String sql) throws SQLSyntaxErrorException {
            Matcher m = SELECT.matcher(sql);
            if (!m.matches()) {
                return;
            }
            List<String> selected = List.of(m.group(1).split(", "));
            for (String order : m.group(2).split(", ")) {
                if (selected.indexOf(order) != selected.lastIndexOf(order)) {
                    throw new SQLSyntaxErrorException(
                            "ORA-00960: ambiguous column naming in select list");
                }
            }
        }

        @Override
        public <T> T execute(org.springframework.jdbc.core.ConnectionCallback<T> action) {
            return super.execute(
                    (org.springframework.jdbc.core.ConnectionCallback<T>)
                            c ->
                                    action.doInConnection(
                                            InOrderJdbc.proxy(
                                                    Connection.class,
                                                    c,
                                                    (p, m, a) -> {
                                                        if ("prepareStatement"
                                                                .equals(m.getName())) {
                                                            refuseAmbiguousOrder((String) a[0]);
                                                        }
                                                        return InOrderJdbc.call(m, c, a);
                                                    })));
        }
    }
}
