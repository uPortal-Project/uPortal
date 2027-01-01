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

import com.zaxxer.hikari.HikariDataSource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.apereo.portal.dbmigrate.copy.MigrationRecord;
import org.apereo.portal.dbmigrate.it.DbServer;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.apereo.portal.dbmigrate.it.TestDatabase;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.report.MigrationReport;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fault injection: the copy tool must fail closed. For each target server of the run, with the
 * {@link Fixture} as source:
 *
 * <ul>
 *   <li>a copy that loses its target (sessions killed, server stopped, JVM killed or interrupted)
 *       ends with a non-zero status and never reports success; the target is left partly filled,
 *       generators unpositioned, and a rerun with {@code --resume} or {@code --clear-target}
 *       recovers;
 *   <li>one corrupted target row (changed, deleted, added, a LOB byte, a timestamp second, ...)
 *       fails {@code --verify-only}, naming the table and only that table;
 *   <li>a plan the target cannot take (a missing table, MOD-I92; an unexpected source column; a
 *       target constraint the source data violates; source text outside a target column's character
 *       set, MOD-I202) exits with 2 and writes nothing;
 *   <li>a generator set below the copied ids fails verification.
 * </ul>
 */
@ParameterizedClass(name = "{1}", allowZeroInvocations = true)
@MethodSource("targets")
public class CopyFaultIT {

    private static final String RULES = Fixture.RULES;

    /** Each target server, {@code dbmigrate.it.repeat} times (-PdbMigrateRepeat; default once). */
    public static Collection<Object[]> targets() {
        int repeat = Math.max(1, Integer.getInteger("dbmigrate.it.repeat", 1));
        List<Object[]> out = new ArrayList<>();
        for (Kind k : DbServer.enabled()) {
            if (k != Kind.HSQLDB) {
                for (int i = 1; i <= repeat; i++) {
                    out.add(new Object[] {k, repeat == 1 ? k.toString() : k + " #" + i});
                }
            }
        }
        return out;
    }

    private final Kind kind;

    public CopyFaultIT(Kind kind, String label) {
        this.kind = kind;
    }

    private Vendor vendor() {
        return kind.vendor();
    }

    // ------------------------------------------------------------------ fixtures

    /** The fixture's source, in this JVM's HSQLDB. */
    private static TestDatabase source() throws Exception {
        TestDatabase s = DbServer.shared(Kind.HSQLDB).create("fsrc");
        try (Connection c = s.connect()) {
            Fixture.createSchema(c, Vendor.HSQLDB);
            Fixture.insertRows(c, Vendor.HSQLDB);
        }
        return s;
    }

    private TestDatabase target() throws Exception {
        return target(DbServer.shared(kind));
    }

    private TestDatabase target(DbServer server) throws Exception {
        TestDatabase t = server.create("ftgt");
        try (Connection c = t.connect()) {
            c.setAutoCommit(true);
            Fixture.createSchema(c, vendor());
        }
        return t;
    }

    /**
     * Adds {@code n} UP_SEQUENCE rows, so a copy takes long enough to be interrupted (plain rows:
     * HSQLDB keeps LOBs of an in-memory database on the heap).
     */
    private static void addCounters(TestDatabase db, int n) throws SQLException {
        try (Connection c = db.connect()) {
            addCounters(c, n);
        }
    }

    private static void addCounters(Connection c, int n) throws SQLException {
        c.setAutoCommit(false);
        try (PreparedStatement ps =
                c.prepareStatement(
                        "INSERT INTO UP_SEQUENCE (SEQUENCE_NAME, SEQUENCE_VALUE) VALUES (?, ?)")) {
            for (int i = 0; i < n; i++) {
                ps.setString(1, "COUNTER_" + i);
                ps.setInt(2, i);
                ps.addBatch();
                // HSQLDB refuses to execute an empty batch
                if (i % 1000 == 999 || i == n - 1) {
                    ps.executeBatch();
                }
            }
        }
        c.commit();
    }

    /** The fixture's two counters plus the added ones. */
    private static final int COUNTERS = 30_000;

    private static final long ALL_COUNTERS = COUNTERS + 2;

    private static long count(TestDatabase db, String table) throws SQLException {
        return db.scalar("SELECT COUNT(*) FROM " + table);
    }

    private static final String[] TABLES = {
        "UP_THING_TYPE", "UP_THING", "UP_RAW_EVENTS", "UP_SEQUENCE"
    };

    /** The next value of a generator, read without using it. */
    private long nextValue(TestDatabase db, String generator) throws SQLException {
        if (Fixture.usesSequenceTables(vendor())) {
            return db.scalar("SELECT next_val FROM " + generator);
        }
        switch (kind) {
            case POSTGRES:
                {
                    String seq = generator.toLowerCase(Locale.ROOT);
                    return db.scalar(
                            "SELECT CASE WHEN is_called THEN last_value + (SELECT increment_by"
                                    + " FROM pg_sequences WHERE sequencename = '"
                                    + seq
                                    + "') ELSE last_value END FROM "
                                    + seq);
                }
            case ORACLE:
                return db.scalar(
                        "SELECT LAST_NUMBER FROM USER_SEQUENCES WHERE SEQUENCE_NAME = '"
                                + generator
                                + "'");
            default:
                throw new IllegalStateException(kind.toString());
        }
    }

    private void setNext(TestDatabase db, String generator, long next) throws SQLException {
        if (Fixture.usesSequenceTables(vendor())) {
            db.execute("UPDATE " + generator + " SET next_val = " + next);
        } else if (kind == Kind.POSTGRES) {
            db.execute(
                    "SELECT setval('"
                            + generator.toLowerCase(Locale.ROOT)
                            + "', "
                            + next
                            + ", false)");
        } else {
            db.execute("ALTER SEQUENCE " + generator + " RESTART START WITH " + next);
        }
    }

    private static void assertFailedClosed(ToolRun run) {
        assertNotEquals(DbMigrate.OK, run.status, run.toString());
        assertFalse(run.output.contains("SUCCESS"), run.toString());
        if (run.report != null) {
            assertFalse(run.report.success(), run.toString());
            for (MigrationReport.TableEntry e : run.report.tables) {
                if (e.error != null) {
                    assertNotEquals("OK", e.verify, e.source);
                }
            }
        }
    }

    // ------------------------------------------------------------------ corruption

    /** One way to corrupt a copied target, and the table it must be reported for. */
    private static final class Corruption {
        final String name;
        final String table;
        final ThrowingConsumer<TestDatabase> apply;

        Corruption(String name, String table, ThrowingConsumer<TestDatabase> apply) {
            this.name = name;
            this.table = table;
            this.apply = apply;
        }
    }

    interface ThrowingConsumer<T> {
        void accept(T t) throws Exception;
    }

    private List<Corruption> corruptions() {
        List<Corruption> c = new ArrayList<>();
        c.add(
                new Corruption(
                        "a changed value",
                        "UP_THING",
                        t ->
                                t.execute(
                                        "UPDATE UP_THING SET TITLE = 'changed' WHERE THING_ID = 9")));
        c.add(
                new Corruption(
                        "a deleted row",
                        "UP_RAW_EVENTS",
                        t -> t.execute("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID = 1015")));
        c.add(
                new Corruption(
                        "an added row",
                        "UP_THING_TYPE",
                        t -> {
                            try (Connection con = t.connect();
                                    PreparedStatement ps =
                                            con.prepareStatement(
                                                    "INSERT INTO UP_THING_TYPE (TYPE_ID, NAME,"
                                                            + " ENABLED) VALUES (99, 'extra', ?)")) {
                                ps.setBoolean(1, true);
                                ps.executeUpdate();
                            }
                        }));
        c.add(
                new Corruption(
                        "one BLOB byte",
                        "UP_THING",
                        t ->
                                flipByte(
                                        t,
                                        "SELECT PAYLOAD FROM UP_THING WHERE THING_ID = 6",
                                        "UPDATE UP_THING SET PAYLOAD = ? WHERE THING_ID = 6",
                                        100)));
        c.add(
                new Corruption(
                        "one CLOB character",
                        "UP_THING",
                        t -> {
                            String body;
                            try (Connection con = t.connect();
                                    Statement st = con.createStatement();
                                    ResultSet rs =
                                            st.executeQuery(
                                                    "SELECT BODY FROM UP_THING WHERE THING_ID = 3")) {
                                rs.next();
                                body = rs.getString(1);
                            }
                            StringBuilder sb = new StringBuilder(body);
                            int i = body.length() / 2;
                            sb.setCharAt(i, body.charAt(i) == 'x' ? 'y' : 'x');
                            try (Connection con = t.connect();
                                    PreparedStatement ps =
                                            con.prepareStatement(
                                                    "UPDATE UP_THING SET BODY = ? WHERE THING_ID = 3")) {
                                ps.setString(1, sb.toString());
                                ps.executeUpdate();
                            }
                        }));
        c.add(
                new Corruption(
                        "a timestamp one second off",
                        "UP_THING",
                        t -> {
                            LocalDateTime created;
                            try (Connection con = t.connect();
                                    Statement st = con.createStatement();
                                    ResultSet rs =
                                            st.executeQuery(
                                                    "SELECT CREATED FROM UP_THING WHERE THING_ID = 4")) {
                                rs.next();
                                created = rs.getObject(1, LocalDateTime.class);
                            }
                            try (Connection con = t.connect();
                                    PreparedStatement ps =
                                            con.prepareStatement(
                                                    "UPDATE UP_THING SET CREATED = ? WHERE THING_ID = 4")) {
                                ps.setObject(1, created.plusSeconds(1));
                                ps.executeUpdate();
                            }
                        }));
        c.add(
                new Corruption(
                        "values swapped between rows",
                        "UP_THING",
                        // Read, then written back: MySQL refuses an UPDATE whose subquery reads
                        // the table it updates
                        t -> {
                            BigDecimal ten = amount(t, 10);
                            BigDecimal eleven = amount(t, 11);
                            assertNotEquals(ten, eleven);
                            setAmount(t, 10, eleven);
                            setAmount(t, 11, ten);
                        }));
        c.add(
                new Corruption(
                        "a re-pointed self-reference",
                        "UP_THING",
                        t -> t.execute("UPDATE UP_THING SET PARENT_ID = 12 WHERE THING_ID = 1")));
        c.add(
                new Corruption(
                        "a flipped boolean",
                        "UP_RAW_EVENTS",
                        t -> {
                            try (Connection con = t.connect();
                                    PreparedStatement ps =
                                            con.prepareStatement(
                                                    "UPDATE UP_RAW_EVENTS SET AGGREGATED = ?"
                                                            + " WHERE EVENT_ID = 1002")) {
                                ps.setBoolean(1, false); // event 2 is aggregated
                                ps.executeUpdate();
                            }
                        }));
        if (kind != Kind.ORACLE) {
            // Oracle stores '' as NULL; elsewhere the two must not verify as equal
            c.add(
                    new Corruption(
                            "an empty string made NULL",
                            "UP_THING",
                            t -> t.execute("UPDATE UP_THING SET TITLE = NULL WHERE THING_ID = 7")));
        }
        if (kind == Kind.POSTGRES) {
            // The large object behind an OID-in-text column changes, the OID does not (MOD-I24)
            c.add(
                    new Corruption(
                            "one byte of a large object",
                            "UP_RAW_EVENTS",
                            t ->
                                    t.execute(
                                            "SELECT lo_put(CAST(event_data AS oid), 3,"
                                                    + " CAST('Z' AS bytea)) FROM up_raw_events"
                                                    + " WHERE event_id = 1020")));
        } else {
            c.add(
                    new Corruption(
                            "one character of an event",
                            "UP_RAW_EVENTS",
                            t ->
                                    t.execute(
                                            "UPDATE UP_RAW_EVENTS SET EVENT_DATA ="
                                                    + " '{\"@c\":\".LoginEvent\",\"id\":20,\"user\":\"u20\"}'"
                                                    + " WHERE EVENT_ID = 1020")));
        }
        return c;
    }

    private static BigDecimal amount(TestDatabase t, long thingId) throws SQLException {
        try (Connection con = t.connect();
                Statement st = con.createStatement();
                ResultSet rs =
                        st.executeQuery(
                                "SELECT AMOUNT FROM UP_THING WHERE THING_ID = " + thingId)) {
            rs.next();
            return rs.getBigDecimal(1);
        }
    }

    private static void setAmount(TestDatabase t, long thingId, BigDecimal amount)
            throws SQLException {
        try (Connection con = t.connect();
                PreparedStatement ps =
                        con.prepareStatement("UPDATE UP_THING SET AMOUNT = ? WHERE THING_ID = ?")) {
            ps.setBigDecimal(1, amount);
            ps.setLong(2, thingId);
            ps.executeUpdate();
        }
    }

    private static void flipByte(TestDatabase t, String select, String update, int index)
            throws SQLException {
        byte[] b;
        try (Connection con = t.connect();
                Statement st = con.createStatement();
                ResultSet rs = st.executeQuery(select)) {
            rs.next();
            b = rs.getBytes(1);
        }
        b[index] ^= 0x01;
        try (Connection con = t.connect();
                PreparedStatement ps = con.prepareStatement(update)) {
            ps.setBytes(1, b);
            ps.executeUpdate();
        }
    }

    /** The fixture's rules plus, on PostgreSQL, the OID-in-text event column. */
    private String rules() {
        return RULES + (kind == Kind.POSTGRES ? "lob-oid UP_RAW_EVENTS.EVENT_DATA\n" : "");
    }

    @Test
    public void everyCorruptionFailsVerificationAndNamesItsTable() throws Exception {
        List<String> missed = new ArrayList<>();
        for (Corruption c : corruptions()) {
            try (TestDatabase s = source();
                    TestDatabase t = target()) {
                ToolRun copy = ToolRun.run(s, t, rules());
                assertEquals(DbMigrate.OK, copy.status, copy.toString());
                c.apply.accept(t);
                ToolRun verify = ToolRun.run(s, t, rules(), "--verify-only");
                List<String> mismatched = new ArrayList<>();
                for (MigrationReport.TableEntry e : verify.report.tables) {
                    if (!"OK".equals(e.verify)) {
                        mismatched.add(e.source.toUpperCase(Locale.ROOT));
                    }
                }
                boolean named =
                        verify.output.toUpperCase(Locale.ROOT).contains(c.table)
                                && verify.output.contains("MISMATCH");
                if (verify.status != DbMigrate.FAILED
                        || !mismatched.equals(Arrays.asList(c.table))
                        || !named) {
                    missed.add(
                            c.name
                                    + ": exit "
                                    + verify.status
                                    + ", mismatched "
                                    + mismatched
                                    + " (expected ["
                                    + c.table
                                    + "])\n"
                                    + verify.output);
                }
            }
        }
        assertTrue(missed.isEmpty(), String.join("\n", missed));
    }

    @Test
    public void aGeneratorBelowTheCopiedIdsFailsVerification() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            assertEquals(DbMigrate.OK, ToolRun.run(s, t, rules()).status);
            // max(THING_ID) = 20, allocationSize 5: 24 would hand out 20 again under POOLED
            setNext(t, "UP_THING_SEQ", 24);
            ToolRun verify = ToolRun.run(s, t, rules(), "--verify-only");
            assertEquals(DbMigrate.FAILED, verify.status, verify.toString());
            assertTrue(
                    verify.output.toUpperCase(Locale.ROOT).contains("UP_THING_SEQ"), verify.output);
            assertTrue(verify.output.contains("FAILED: next value"), verify.output);
        }
    }

    // ------------------------------------------------------------------ lost target

    /**
     * Where a copy under a fault is held: one source counter's key, which a {@link Blocker} keeps
     * uncommitted in the target. The copy's insert of it waits on the unique key, after thousands
     * of rows in key order and in insertion order alike, until the blocker ends. So the fault
     * always meets a running copy, however fast the copy and however slow the test machine.
     */
    private static final String HELD_KEY = "COUNTER_15000";

    /** A target session that holds {@link #HELD_KEY} uncommitted until it is closed. */
    private static final class Blocker implements AutoCloseable {
        final Connection connection;
        final String sessionId;

        Blocker(TestDatabase t) throws SQLException {
            // SQL Server's readers would wait for the uncommitted row too, the tool's own checks
            // included; with a snapshot they see what the other servers' readers see
            t.server().readCommittedSnapshot(t);
            connection = t.connect();
            connection.setAutoCommit(false);
            try (PreparedStatement ps =
                    connection.prepareStatement(
                            "INSERT INTO UP_SEQUENCE (SEQUENCE_NAME, SEQUENCE_VALUE) VALUES (?, ?)")) {
                ps.setString(1, HELD_KEY);
                ps.setInt(2, -1);
                ps.executeUpdate();
            }
            sessionId = t.server().sessionId(connection);
        }

        /** Rolls the row back, so a copy waiting for it goes on; quiet when the server is gone. */
        @Override
        public void close() {
            try {
                connection.rollback();
            } catch (SQLException e) {
                // the session or the server has ended
            }
            try {
                connection.close();
            } catch (SQLException e) {
                // likewise
            }
        }
    }

    interface Fault {
        void inject(Thread copy, Blocker blocker) throws Exception;
    }

    /**
     * Runs a copy in another thread, waits until it is held at {@link #HELD_KEY} with rows already
     * committed, injects {@code fault}, then releases the copy.
     */
    private ToolRun copyWithFault(TestDatabase s, TestDatabase t, Fault fault, String... options)
            throws Exception {
        AtomicReference<ToolRun> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        List<String> args = new ArrayList<>(Arrays.asList("--batch-size", "20", "--threads", "1"));
        args.addAll(Arrays.asList(options));
        Thread copy =
                new Thread(
                        () -> {
                            try {
                                result.set(ToolRun.run(s, t, rules(), args.toArray(new String[0])));
                            } catch (Throwable e) {
                                error.set(e);
                            }
                        },
                        "copy-under-fault");
        boolean held;
        try (Blocker blocker = new Blocker(t)) {
            copy.start();
            held = waitUntilHeld(t, copy::isAlive);
            if (held) {
                fault.inject(copy, blocker);
            }
        }
        copy.join(TimeUnit.MINUTES.toMillis(5));
        assertFalse(copy.isAlive(), "the copy hung after the fault");
        if (error.get() != null) {
            throw new AssertionError("the tool threw instead of reporting", error.get());
        }
        if (!held) {
            throw new AssertionError(
                    "the copy ended without waiting for " + HELD_KEY + ":\n" + result.get());
        }
        return result.get();
    }

    /**
     * Waits until the copy waits for the blocker's row, with some of its chunks committed: the
     * server reports the lock wait, or the committed rows stop growing for five seconds (the copy
     * cannot get past the held row, so a stall means it waits there). Returns false when the copy
     * ended first.
     */
    private static boolean waitUntilHeld(TestDatabase t, BooleanSupplier running) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        long last = -1;
        long since = System.nanoTime();
        while (running.getAsBoolean()) {
            assertTrue(
                    System.nanoTime() < deadline,
                    "the copy did not reach " + HELD_KEY + " within 3 minutes");
            long committed = count(t, "UP_SEQUENCE");
            if (committed != last) {
                last = committed;
                since = System.nanoTime();
            }
            boolean stalled = System.nanoTime() - since > TimeUnit.SECONDS.toNanos(5);
            if (committed > 0 && (stalled || t.server().lockWaits(t) > 0)) {
                System.out.println(
                        "Held at "
                                + HELD_KEY
                                + " with "
                                + committed
                                + " rows committed ("
                                + (stalled ? "no progress for 5 s" : "lock wait")
                                + ")");
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    @Test
    public void killedTargetSessionsFailTheCopyAndARerunRecovers() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            addCounters(s, COUNTERS);
            ToolRun run =
                    copyWithFault(
                            s,
                            t,
                            // The held insert's session among them; the blocker's stays
                            (thread, blocker) ->
                                    assertTrue(
                                            t.server().killSessions(t, blocker.sessionId) > 0,
                                            "no session ended: " + t.server().lastKillFailures()));
            assertFailedClosed(run);
            assertEquals(DbMigrate.FAILED, run.status, run.toString());
            MigrationReport.TableEntry counters = run.table("UP_SEQUENCE");
            assertNotNull(counters.error);
            // What is left: the committed chunks; generators not positioned
            long partial = count(t, "UP_SEQUENCE");
            assertTrue(partial > 0 && partial < ALL_COUNTERS, partial + " rows");
            assertEquals(1, nextValue(t, "UP_THING_SEQ"));
            // A plain rerun refuses the partly filled target ...
            ToolRun again = ToolRun.run(s, t, rules());
            assertEquals(DbMigrate.PLAN_ERROR, again.status, again.toString());
            assertTrue(again.output.contains("--clear-target"), again.output);
            assertEquals(partial, count(t, "UP_SEQUENCE"));
            // ... and with --resume keeps the other tables, copies this one and verifies
            ToolRun resumed = ToolRun.run(s, t, rules(), "--resume");
            assertEquals(DbMigrate.OK, resumed.status, resumed.toString());
            assertEquals(ALL_COUNTERS, count(t, "UP_SEQUENCE"));
            assertEquals(5, resumed.table("UP_THING_TYPE").keptRows);
            assertEquals(ALL_COUNTERS, resumed.table("UP_SEQUENCE").copiedRows);
            // ... and with --clear-target starts over
            ToolRun clean =
                    ToolRun.run(s, t, rules(), "--clear-target", "--discard-target-changes");
            assertEquals(DbMigrate.OK, clean.status, clean.toString());
            assertEquals(ALL_COUNTERS, count(t, "UP_SEQUENCE"));
        }
    }

    @Test
    public void aFinishedCopyIsKeptAndCanBeASource() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target();
                TestDatabase next = DbServer.shared(Kind.HSQLDB).create("fnext")) {
            assertEquals(DbMigrate.OK, ToolRun.run(s, t, rules()).status);
            t.execute("UPDATE UP_THING SET TITLE = 'changed' WHERE THING_ID = 9");
            for (String how : new String[] {"--resume", "--clear-target"}) {
                ToolRun again = ToolRun.run(s, t, rules(), how);
                assertEquals(DbMigrate.PLAN_ERROR, again.status, again.toString());
                assertTrue(again.output.contains("has finished"), again.output);
                assertEquals(1, count(t, "UP_THING WHERE TITLE = 'changed'"));
            }
            try (Connection c = next.connect()) {
                Fixture.createSchema(c, Vendor.HSQLDB);
            }
            ToolRun copy = ToolRun.run(t, next, rules());
            assertEquals(DbMigrate.OK, copy.status, copy.toString());
            assertEquals(1, count(next, "UP_THING WHERE TITLE = 'changed'"));
            assertEquals(1, count(next, "UP_DB_MIGRATE"), "its own record");
        }
    }

    @Test
    public void aRowWithoutItsParentFailsTheCopyAndNamesItsTable() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            // The source has the key as well, so the plan trusts it
            s.execute(
                    "SET DATABASE REFERENTIAL INTEGRITY FALSE",
                    "UPDATE UP_THING SET TYPE_ID = 99 WHERE THING_ID = 7",
                    "SET DATABASE REFERENTIAL INTEGRITY TRUE");
            for (String[] how : new String[][] {{}, {"--resume"}}) {
                ToolRun run = ToolRun.run(s, t, rules(), how);
                assertFailedClosed(run);
                assertEquals(DbMigrate.FAILED, run.status, run.toString());
                assertNotNull(run.table("UP_THING").error, run.toString());
                assertEquals(1, count(t, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
                assertEquals(1, nextValue(t, "UP_THING_SEQ"), "generators must not move");
            }
        }
    }

    @Test
    public void postgresLeavesTheForeignKeyChecksOutOnlyWithTheRightTo() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "the others check them cheaply");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            ToolRun run = ToolRun.run(s, t, rules());
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertTrue(run.output.contains("checked after the copy"), run.output);
            // A copy that stopped before its check, and then goes on as a user without the right
            t.execute("UPDATE UP_DB_MIGRATE SET FINISHED_AT = NULL");
            s.execute(
                    "SET DATABASE REFERENTIAL INTEGRITY FALSE",
                    "UPDATE UP_THING SET TYPE_ID = 99 WHERE THING_ID = 7",
                    "SET DATABASE REFERENTIAL INTEGRITY TRUE");
            t.execute(
                    "BEGIN; SET LOCAL session_replication_role = replica;"
                            + " UPDATE up_thing SET type_id = 99 WHERE thing_id = 7; COMMIT");
            run = asPlainUser(s, t, "--resume");
            assertEquals(DbMigrate.FAILED, run.status, run.toString());
            assertEquals(0, run.table("UP_THING").copiedRows, "kept, not copied again");
            assertTrue(run.table("UP_THING").error.contains("violate the foreign key"), run.output);
        }
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            ToolRun run = asPlainUser(s, t);
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertTrue(run.output.contains("checked for each row"), run.output);
        }
    }

    /** Runs the tool as the owner of the tables, who is no superuser. */
    private ToolRun asPlainUser(TestDatabase s, TestDatabase t, String... options)
            throws Exception {
        String user = "plain_" + System.nanoTime();
        t.execute(
                "CREATE USER " + user + " PASSWORD 'x'",
                "GRANT ALL ON SCHEMA public TO " + user,
                "DO $$ DECLARE r record; BEGIN FOR r IN SELECT oid, relkind FROM pg_class WHERE"
                        + " relnamespace = 'public'::regnamespace AND relkind IN ('r', 'S')"
                        + " LOOP EXECUTE format('ALTER %s %s OWNER TO "
                        + user
                        + "', CASE r.relkind WHEN 'r' THEN 'TABLE' ELSE 'SEQUENCE' END,"
                        + " r.oid::regclass); END LOOP; FOR r IN SELECT oid FROM pg_largeobject_metadata LOOP EXECUTE"
                        + " format('ALTER LARGE OBJECT %s OWNER TO "
                        + user
                        + "', r.oid); END LOOP; END $$");
        try {
            List<String> args =
                    new ArrayList<>(List.of("--target-user", user, "--target-password", "x"));
            args.addAll(Arrays.asList(options));
            return ToolRun.run(s, t, rules(), args.toArray(new String[0]));
        } finally {
            t.execute("REASSIGN OWNED BY " + user + " TO CURRENT_USER");
            t.execute("DROP OWNED BY " + user, "DROP USER " + user);
        }
    }

    @Test
    public void aFailedChunkLeavesNoneOfItsRows() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            addCounters(s, 100);
            t.execute("ALTER TABLE UP_SEQUENCE ADD CONSTRAINT ck_f CHECK (SEQUENCE_VALUE <> 50)");
            ToolRun run = ToolRun.run(s, t, rules(), "--batch-size", "20", "--threads", "1");
            assertFailedClosed(run);
            long rows = count(t, "UP_SEQUENCE");
            assertTrue(rows < 102 && rows % 20 == 0, rows + " rows");
            assertEquals(0, count(t, "UP_SEQUENCE WHERE SEQUENCE_NAME = 'COUNTER_50'"));
        }
    }

    @Test
    public void aCharacterPostgresCannotStoreFailsTheCopy() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "the others store U+0000");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            s.execute("UPDATE UP_THING SET TITLE = 'a' || CHAR(0) || 'b' WHERE THING_ID = 5");
            ToolRun run = ToolRun.run(s, t, rules());
            assertFailedClosed(run);
            assertNotNull(run.table("UP_THING").error, run.toString());
            assertEquals(0, count(t, "UP_THING"));
        }
    }

    @Test
    public void postgresLoadsWithItsBulkLoaderExceptWhereItCannot() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "COPY is PostgreSQL's");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            t.execute(
                    "CREATE TABLE my_statements (t text, q text)",
                    "CREATE FUNCTION my_statement() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN"
                            + " INSERT INTO my_statements VALUES (TG_TABLE_NAME, current_query());"
                            + " RETURN NULL; END $$",
                    "CREATE TRIGGER q AFTER INSERT ON up_thing FOR EACH STATEMENT EXECUTE FUNCTION"
                            + " my_statement()",
                    "CREATE TRIGGER q AFTER INSERT ON up_raw_events FOR EACH STATEMENT EXECUTE"
                            + " FUNCTION my_statement()");
            ToolRun run = ToolRun.run(s, t, rules());
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertEquals(1, count(t, "my_statements WHERE t = 'up_thing' AND q LIKE 'COPY%'"));
            assertEquals(1, count(t, "my_statements WHERE t = 'up_thing'"));
            assertEquals(
                    0,
                    count(t, "my_statements WHERE t = 'up_raw_events' AND q LIKE 'COPY%'"),
                    "large objects");
        }
    }

    @Test
    public void aSitesTriggerStillFiresOnPostgres() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "only there could it be left out");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            t.execute(
                    "CREATE TABLE my_audit (thing_id bigint)",
                    "CREATE FUNCTION my_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN"
                            + " INSERT INTO my_audit VALUES (NEW.thing_id); RETURN NEW; END $$",
                    "CREATE TRIGGER my_audit AFTER INSERT ON up_thing FOR EACH ROW EXECUTE"
                            + " FUNCTION my_audit()");
            ToolRun run = ToolRun.run(s, t, rules());
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertEquals(20, count(t, "my_audit"));
        }
    }

    @Test
    public void ofTwoRunsThatStartAtOnceOneGoesOn() throws Exception {
        try (TestDatabase t = target();
                HikariDataSource pool = new HikariDataSource()) {
            pool.setJdbcUrl(t.url());
            pool.setUsername(t.user());
            pool.setPassword(t.password());
            JdbcTemplate jdbc = new JdbcTemplate(pool);
            TransactionTemplate tx = new TransactionTemplate(new JdbcTransactionManager(pool));
            ExecutorService runs = Executors.newFixedThreadPool(2);
            try {
                // Without the table, with an empty one, and with the row of a copy that stopped
                for (int round = 0; round < 24; round++) {
                    SchemaModel schema = SchemaReader.read(pool, null);
                    if (round % 2 == 1) {
                        t.execute("DELETE FROM UP_DB_MIGRATE");
                    }
                    MigrationPlan plan = new MigrationPlan(schema, schema);
                    CyclicBarrier together = new CyclicBarrier(2);
                    List<MigrationRecord> records = new ArrayList<>();
                    List<Future<Boolean>> started = new ArrayList<>();
                    for (int i = 0; i < 2; i++) {
                        MigrationRecord r = MigrationRecord.read(schema, jdbc);
                        records.add(r);
                        started.add(
                                runs.submit(
                                        () -> {
                                            together.await();
                                            try {
                                                r.start(
                                                        MigrationRecord.Copy.FIRST,
                                                        plan,
                                                        null,
                                                        Instant.now(),
                                                        tx);
                                                return true;
                                            } catch (IllegalStateException e) {
                                                return false;
                                            }
                                        }));
                    }
                    boolean first = started.get(0).get(1, TimeUnit.MINUTES);
                    boolean second = started.get(1).get(1, TimeUnit.MINUTES);
                    assertTrue(first ^ second, "round " + round + ": " + first + ", " + second);
                    assertEquals(1, count(t, "UP_DB_MIGRATE"));
                    // A later run takes over, and the one before can't finish its row
                    MigrationRecord before = records.get(first ? 0 : 1);
                    MigrationRecord later =
                            MigrationRecord.read(SchemaReader.read(pool, null), jdbc);
                    later.start(MigrationRecord.Copy.FIRST, plan, null, Instant.now(), tx);
                    assertThrows(
                            IllegalStateException.class,
                            () -> before.finish(MigrationRecord.Copy.FIRST, Instant.now(), tx));
                    assertEquals(1, count(t, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
                }
            } finally {
                runs.shutdownNow();
            }
        }
    }

    @Test
    public void clearTargetRemovesMoreLargeObjectsThanOneTransactionCanLock() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "large objects are PostgreSQL's");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            // What a copy of raw events that stopped leaves behind, so with a date of the source's
            t.execute(
                    "INSERT INTO up_raw_events (event_id, event_data, \"timestamp\")"
                            + " SELECT n, CAST(lo_from_bytea(0, 'x') AS text),"
                            + " TIMESTAMP '2026-10-10 12:00:00'"
                            + " FROM generate_series(1, 40000) n");
            ToolRun run = ToolRun.run(s, t, rules(), "--clear-target");
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertEquals(30, count(t, "up_raw_events"));
            assertEquals(30, count(t, "pg_largeobject_metadata"));
        }
    }

    @Test
    public void resumeRecoversFromAClearingThatLeftRowsWithoutTheirLargeObjects() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "large objects are PostgreSQL's");
        for (String partRows : new String[] {"6", "1000"}) {
            try (TestDatabase s = source();
                    TestDatabase t = target()) {
                assertEquals(DbMigrate.OK, ToolRun.run(s, t, rules()).status);
                t.execute("UPDATE UP_DB_MIGRATE SET FINISHED_AT = NULL");
                // --clear-target unlinks the objects in batches first, and was killed there
                t.execute(
                        "SELECT lo_unlink(CAST(event_data AS oid)) FROM up_raw_events"
                                + " WHERE event_id <= 1009");
                ToolRun run = ToolRun.run(s, t, rules(), "--resume", "--part-rows", partRows);
                assertEquals(DbMigrate.OK, run.status, run.toString());
                assertEquals(30, count(t, "up_raw_events"));
                assertEquals(30, count(t, "pg_largeobject_metadata"));
            }
        }
    }

    @Test
    public void clearTargetTruncatesOnPostgresUnlessAnotherTableRefersToTheRows() throws Exception {
        Assumptions.assumeTrue(kind == Kind.POSTGRES, "the others delete the rows");
        String files = "SELECT pg_relation_filenode('up_thing_type')";
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            assertEquals(DbMigrate.OK, ToolRun.run(s, t, rules()).status);
            long before = t.scalar(files);
            ToolRun run = ToolRun.run(s, t, rules(), "--clear-target", "--discard-target-changes");
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertNotEquals(before, t.scalar(files), "a large table would take hours row by row");
            assertEquals(57, run.report.clearedRows);
            // A site's own table, which the copy leaves alone
            t.execute("CREATE TABLE my_things (thing_id bigint REFERENCES up_thing)");
            run = ToolRun.run(s, t, rules(), "--clear-target", "--discard-target-changes");
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertEquals(57, run.report.clearedRows);
        }
    }

    /** Adds the table that says how far the aggregator counted, at the 20th of the 30 events. */
    private static void aggregatorStatus(TestDatabase db, Vendor v) throws SQLException {
        db.execute(
                "CREATE TABLE UP_EVENT_AGGR_STATUS (N INTEGER NOT NULL PRIMARY KEY,"
                        + " LAST_EVENT_DATE "
                        + (v.isMySqlFamily() || v == Vendor.SQLSERVER ? "DATETIME" : "TIMESTAMP")
                        + ", PROCESSING_TYPE VARCHAR(50))");
    }

    @Test
    public void olderRawEventsArriveBesideTheOnesOfARunningPortal() throws Exception {
        rawEventsInTwoRuns(LocalDateTime.of(2026, 10, 10, 12, 0));
    }

    /** 02:15 doesn't exist that day in New York, the zone these tests run in; in UTC it does. */
    @Test
    public void rawEventsAreSplitInsideADaylightSavingGapOfTheJvmsZone() throws Exception {
        rawEventsInTwoRuns(LocalDateTime.of(2026, 3, 8, 2, 15));
    }

    /**
     * Events 1001 to 1030 follow {@code base} by a second each, and the aggregator has counted up
     * to 21.4 s. Around that second there are more, since not every target keeps the fraction.
     */
    private void rawEventsInTwoRuns(LocalDateTime base) throws Exception {
        String before = base.plusSeconds(21).toString();
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            aggregatorStatus(s, Vendor.HSQLDB);
            aggregatorStatus(t, vendor());
            String sql = "TIMESTAMP '" + base.toString().replace('T', ' ') + ":";
            s.execute(
                    "UPDATE UP_RAW_EVENTS SET \"TIMESTAMP\" ="
                            + " DATEADD('second', EVENT_ID - 1000, "
                            + sql
                            + "00')",
                    "INSERT INTO UP_EVENT_AGGR_STATUS VALUES (1, " + sql + "21.4', 'AGGREGATION')");
            String[] more = {"20.9", "21.0", "21.3", "21.9"};
            for (int i = 0; i < more.length; i++) {
                s.execute(
                        "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, \"TIMESTAMP\") VALUES ("
                                + (2001 + i)
                                + ", '{}', "
                                + sql
                                + more[i]
                                + "')");
            }
            ToolRun recent = ToolRun.run(s, t, rules(), "--raw-events", "recent");
            assertEquals(DbMigrate.OK, recent.status, recent.toString());
            assertEquals(
                    1,
                    t.scalar(
                            "SELECT COUNT(*) FROM UP_DB_MIGRATE WHERE FINISHED_AT IS NOT NULL AND"
                                    + " RAW_EVENTS_FROM = '"
                                    + before
                                    + "'"));
            assertEquals(13, count(t, "UP_RAW_EVENTS"));
            assertEquals(0, t.scalar("SELECT COUNT(*) FROM UP_RAW_EVENTS WHERE EVENT_ID = 2001"));

            // The portal on the target writes an event; then the older ones start over from
            // nothing, which must not touch it
            try (Connection c = t.connect();
                    PreparedStatement ps =
                            c.prepareStatement(
                                    "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, "
                                            + (kind == Kind.POSTGRES
                                                    ? "\"timestamp\""
                                                    : Fixture.timestampColumn(vendor()))
                                            + ") VALUES (9001, "
                                            + (kind == Kind.POSTGRES
                                                    ? "CAST(lo_from_bytea(0, 'x') AS text)"
                                                    : "'x'")
                                            + ", ?)")) {
                ps.setObject(1, base.plusDays(1));
                ps.executeUpdate();
            }
            for (String[] options :
                    new String[][] {{"--clear-target"}, {"--clear-target"}, {"--resume"}}) {
                ToolRun older =
                        ToolRun.run(
                                s,
                                t,
                                rules(),
                                "--raw-events",
                                "older",
                                "--part-rows",
                                "6",
                                options[0]);
                assertEquals(DbMigrate.OK, older.status, older.toString());
                assertEquals(35, count(t, "UP_RAW_EVENTS"));
            }
            assertEquals(1, t.scalar("SELECT COUNT(*) FROM UP_RAW_EVENTS WHERE EVENT_ID = 9001"));
        }
    }

    @Test
    public void aSqlServerTargetWithoutSnapshotReadsGetsAWarning() throws Exception {
        Assumptions.assumeTrue(kind == Kind.SQLSERVER, "READ_COMMITTED_SNAPSHOT is SQL Server's");
        String warning = "READ_COMMITTED_SNAPSHOT is off";
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            ToolRun off = ToolRun.run(s, t, rules(), "--dry-run");
            assertEquals(DbMigrate.OK, off.status, off.toString());
            assertTrue(off.output.contains(warning), off.toString());

            t.server().readCommittedSnapshot(t);
            ToolRun on = ToolRun.run(s, t, rules(), "--dry-run");
            assertEquals(DbMigrate.OK, on.status, on.toString());
            assertFalse(on.output.contains(warning), on.toString());
        }
    }

    @Test
    public void partsOfATableWithAnIdentityKeyAreCopiedAtTheSameTime() throws Exception {
        Assumptions.assumeTrue(kind == Kind.SQLSERVER, "IDENTITY_INSERT is SQL Server's");
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            s.execute(
                    "CREATE TABLE UP_NUMBERED (ID BIGINT PRIMARY KEY, NAME VARCHAR(20))",
                    "INSERT INTO UP_NUMBERED SELECT ID, 'row' FROM UNNEST(SEQUENCE_ARRAY(1, 5000,"
                            + " 1)) AS N(ID)");
            t.execute(
                    "CREATE TABLE UP_NUMBERED (ID BIGINT IDENTITY(1,1) PRIMARY KEY,"
                            + " NAME VARCHAR(20))");
            t.server().readCommittedSnapshot(t);
            ExecutorService copy = Executors.newSingleThreadExecutor();
            ToolRun run;
            // Another session holds a key of the first part, so that part waits. Rows of a later
            // one can only arrive when the parts don't follow one another
            try (Connection holder = t.connect();
                    Statement st = holder.createStatement()) {
                holder.setAutoCommit(false);
                st.execute("SET IDENTITY_INSERT UP_NUMBERED ON");
                st.execute("INSERT INTO UP_NUMBERED (ID, NAME) VALUES (5, 'held')");
                Future<ToolRun> result =
                        copy.submit(
                                () ->
                                        ToolRun.run(
                                                s,
                                                t,
                                                rules(),
                                                "--part-rows",
                                                "250",
                                                "--batch-size",
                                                "10",
                                                "--threads",
                                                "4"));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
                while (t.scalar("SELECT COUNT(*) FROM UP_NUMBERED WHERE ID > 250") == 0) {
                    assertFalse(result.isDone(), "the copy ended early");
                    assertTrue(
                            System.nanoTime() < deadline,
                            "no row of another part while the first one waits");
                    Thread.sleep(50);
                }
                assertEquals(0, t.scalar("SELECT COUNT(*) FROM UP_NUMBERED WHERE ID <= 10"));
                holder.rollback();
                run = result.get(5, TimeUnit.MINUTES);
            } finally {
                copy.shutdownNow();
            }
            assertEquals(DbMigrate.OK, run.status, run.toString());
            assertEquals(20, run.table("UP_NUMBERED").parts);
            t.execute("INSERT INTO UP_NUMBERED (NAME) VALUES ('next')");
            assertEquals(5001, t.scalar("SELECT MAX(ID) FROM UP_NUMBERED"));
        }
    }

    @Test
    public void aStoppedTargetServerFailsTheCopy() throws Exception {
        DbServer server = DbServer.dedicated(kind);
        try (TestDatabase s = source()) {
            TestDatabase t = target(server);
            addCounters(s, COUNTERS);
            ToolRun run = copyWithFault(s, t, (thread, blocker) -> server.stop());
            assertFailedClosed(run);
            assertEquals(DbMigrate.FAILED, run.status, run.toString());
            // The table being copied when the server stopped failed for the lost connection, not
            // for a fault of the tool (any exception ends as FAILED)
            String error = run.table("UP_SEQUENCE").error;
            assertNotNull(error, run.toString());
            assertTrue(
                    error.toLowerCase(Locale.ROOT).contains("connection")
                            || error.contains("I/O error occurred while sending"),
                    error);
        } finally {
            server.stop();
        }
    }

    @Test
    public void anInterruptedCopyNeverReportsAnUnverifiedSuccess() throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            addCounters(s, COUNTERS);
            ToolRun run = copyWithFault(s, t, (thread, blocker) -> thread.interrupt());
            if (run.status == DbMigrate.OK) {
                // The interrupt was absorbed: then everything must be there and verified
                assertEquals(ALL_COUNTERS, count(t, "UP_SEQUENCE"));
                for (MigrationReport.TableEntry e : run.report.tables) {
                    assertEquals("OK", e.verify, e.source);
                }
            } else {
                assertFailedClosed(run);
            }
            ToolRun clean =
                    ToolRun.run(s, t, rules(), "--clear-target", "--discard-target-changes");
            assertEquals(DbMigrate.OK, clean.status, clean.toString());
        }
    }

    /** Starts the tool's JVM and kills it at one point of the run. */
    interface KillPoint {
        void startAndKill(TestDatabase t, Callable<Process> start) throws Exception;
    }

    private static void kill(Process p) throws InterruptedException {
        p.destroyForcibly(); // SIGKILL: no shutdown hook, no last words
        assertTrue(p.waitFor(1, TimeUnit.MINUTES));
    }

    @Test
    public void aKilledJvmLeavesNoSuccessAndResumeRecovers() throws Exception {
        killAndResume(
                (t, start) -> {
                    try (Blocker blocker = new Blocker(t)) {
                        Process p = start.call();
                        assertTrue(waitUntilHeld(t, p::isAlive), "no wait for " + HELD_KEY);
                        kill(p);
                    }
                    long partial = count(t, "UP_SEQUENCE");
                    assertTrue(partial < ALL_COUNTERS, partial + " rows");
                    assertEquals(1, nextValue(t, "UP_THING_SEQ"));
                });
    }

    /** Holds a generator, so the tool waits when it positions it, with every row copied. */
    private Connection holdGenerator(TestDatabase t) throws SQLException {
        Connection c = t.connect();
        c.setAutoCommit(false);
        try (Statement st = c.createStatement()) {
            st.execute(
                    kind == Kind.POSTGRES
                            ? "ALTER SEQUENCE up_thing_seq INCREMENT BY 5"
                            : "UPDATE UP_THING_SEQ SET next_val = next_val");
        }
        return c;
    }

    private void waitForLock(TestDatabase t, Process p) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        while (true) {
            if (t.server().lockWaits(t) > 0) {
                return;
            }
            assertTrue(p.isAlive(), "the tool ended without waiting for the lock");
            assertTrue(System.nanoTime() < deadline, "no lock wait within 3 minutes");
            // INNODB_TRX is refreshed only when nobody has read it for 100 ms
            Thread.sleep(200);
        }
    }

    @Test
    public void resumeRecoversFromAJvmKilledWhileItPositionsTheGenerators() throws Exception {
        assumeLocksThatStopTheTool();
        MigrationReport resumed =
                killAndResume(
                        (t, start) -> {
                            try (Connection generator = holdGenerator(t)) {
                                Process p = start.call();
                                waitForLock(t, p);
                                kill(p);
                                generator.rollback();
                            }
                            assertEquals(ALL_COUNTERS, count(t, "UP_SEQUENCE"));
                            // The server may still move the generator the tool was waiting for,
                            // but nobody is left to move the one after it
                            assertEquals(1, nextValue(t, "UP_THING_TYPE_SEQ"));
                        });
        assertEquals(0, resumed.totalRows(), "every row was there");
    }

    @Test
    public void resumeRecoversFromAJvmKilledWhileItVerifies() throws Exception {
        assumeLocksThatStopTheTool();
        MigrationReport resumed =
                killAndResume(
                        (t, start) -> {
                            Process p;
                            // The tool waits between the copy and the verification, while this
                            // locks a table that only the verification still reads
                            try (Connection table = t.connect();
                                    Statement st = table.createStatement()) {
                                table.setAutoCommit(false);
                                try (Connection generator = holdGenerator(t)) {
                                    p = start.call();
                                    waitForLock(t, p);
                                    st.execute(
                                            kind == Kind.POSTGRES
                                                    ? "LOCK TABLE up_sequence IN ACCESS EXCLUSIVE"
                                                            + " MODE"
                                                    : "LOCK TABLES UP_SEQUENCE WRITE");
                                    generator.rollback();
                                }
                                // The generator is positioned once the tool gets this far
                                while (nextValue(t, "UP_THING_SEQ") == 1) {
                                    assertTrue(p.isAlive(), "the tool ended early");
                                    Thread.sleep(20);
                                }
                                waitForLock(t, p);
                                kill(p);
                                table.rollback();
                            }
                        });
        assertEquals(0, resumed.totalRows(), "every row was there");
    }

    private void assumeLocksThatStopTheTool() {
        Assumptions.assumeTrue(
                kind == Kind.POSTGRES || kind.isMySqlFamily(),
                "the locks are written for these servers");
    }

    /** Copies in a JVM of its own that is killed, then resumes; returns the second run's report. */
    private MigrationReport killAndResume(KillPoint point) throws Exception {
        Path dir = Files.createTempDirectory("dbmig-kill");
        String url = "jdbc:hsqldb:file:" + dir.resolve("src") + ";hsqldb.lock_file=false";
        try (TestDatabase t = target()) {
            try (Connection c = java.sql.DriverManager.getConnection(url, "SA", "")) {
                Fixture.createSchema(c, Vendor.HSQLDB);
                Fixture.insertRows(c, Vendor.HSQLDB);
            }
            // Fill through a JDBC URL the child JVM can open too, then close it
            try (Connection c = java.sql.DriverManager.getConnection(url, "SA", "")) {
                addCounters(c, COUNTERS);
                try (Statement st = c.createStatement()) {
                    st.execute("SHUTDOWN");
                }
            }
            List<String> cmd =
                    new ArrayList<>(
                            Arrays.asList(
                                    new File(System.getProperty("java.home"), "bin/java").getPath(),
                                    "-cp",
                                    System.getProperty("java.class.path"),
                                    "org.apereo.portal.dbmigrate.DbMigrateCli",
                                    "--source-url",
                                    url,
                                    "--source-user",
                                    "SA",
                                    "--source-password",
                                    "",
                                    "--batch-size",
                                    "20",
                                    "--threads",
                                    "1"));
            cmd.addAll(t.args("target"));
            Path rulesFile = Files.createTempFile(dir, "rules", ".rules");
            Files.write(rulesFile, rules().getBytes(StandardCharsets.UTF_8));
            cmd.add("--rules");
            cmd.add(rulesFile.toString());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            AtomicReference<Process> process = new AtomicReference<>();
            AtomicReference<Thread> pump = new AtomicReference<>();
            point.startAndKill(
                    t,
                    () -> {
                        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                        process.set(p);
                        pump.set(pump(p.getInputStream(), out));
                        return p;
                    });
            pump.get().join(10_000);
            String output = out.toString(StandardCharsets.UTF_8);
            assertNotEquals(0, process.get().exitValue(), output);
            assertFalse(output.contains("SUCCESS"), output);
            assertFalse(output.contains("Verified"), output);
            assertEquals(1, count(t, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
            ToolRun clean =
                    ToolRun.run(
                            concat(
                                    Arrays.asList(
                                            "--source-url",
                                            url,
                                            "--source-user",
                                            "SA",
                                            "--source-password",
                                            "",
                                            "--rules",
                                            rulesFile.toString(),
                                            "--resume"),
                                    t.args("target")));
            assertEquals(DbMigrate.OK, clean.status, clean.toString());
            assertEquals(ALL_COUNTERS, count(t, "UP_SEQUENCE"));
            // max(THING_ID) = 20 + 5, and the source's own next value 26
            assertEquals(26, nextValue(t, "UP_THING_SEQ"));
            assertEquals(6, nextValue(t, "UP_THING_TYPE_SEQ")); // max(TYPE_ID) = 5, by 1
            return clean.report;
        } finally {
            try (Connection c = java.sql.DriverManager.getConnection(url, "SA", "");
                    Statement st = c.createStatement()) {
                st.execute("SHUTDOWN");
            } catch (SQLException e) {
                // already closed
            }
            deleteRecursively(dir.toFile());
        }
    }

    private static String[] concat(List<String> a, List<String> b) {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all.toArray(new String[0]);
    }

    private static Thread pump(InputStream in, ByteArrayOutputStream out) {
        Thread t =
                new Thread(
                        () -> {
                            try {
                                in.transferTo(out);
                            } catch (IOException e) {
                                // the process is gone
                            }
                        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecursively(c);
            }
        }
        f.delete();
    }

    // ------------------------------------------------------------------ plan errors

    /** A change to one side that the plan must refuse, before anything is written. */
    private void assertPlanRefused(
            ThrowingConsumer<TestDatabase> onSource,
            ThrowingConsumer<TestDatabase> onTarget,
            String expectedInMessage)
            throws Exception {
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            onSource.accept(s);
            onTarget.accept(t);
            ToolRun run = ToolRun.run(s, t, rules());
            assertEquals(DbMigrate.PLAN_ERROR, run.status, run.toString());
            assertTrue(
                    run.output
                            .toUpperCase(Locale.ROOT)
                            .contains(expectedInMessage.toUpperCase(Locale.ROOT)),
                    run.toString());
            assertFailedClosed(run);
            assertNothingWritten(t);
        }
    }

    private void assertNothingWritten(TestDatabase t) throws SQLException {
        for (String table : TABLES) {
            try {
                assertEquals(0, count(t, table), table + " must stay empty");
            } catch (SQLException e) {
                // the table this case dropped
            }
        }
        assertEquals(1, nextValue(t, "UP_THING_SEQ"), "generators must not move");
    }

    private static void noChange(TestDatabase db) {}

    @Test
    public void aMissingTargetTableFailsThePlan() throws Exception {
        // MOD-I92: e.g. a portlet table that only appears after the first portal start
        assertPlanRefused(
                CopyFaultIT::noChange,
                t -> t.execute("DROP TABLE UP_RAW_EVENTS"),
                "has no target table");
    }

    @Test
    public void anUnexpectedSourceColumnFailsThePlan() throws Exception {
        assertPlanRefused(
                s -> s.execute("ALTER TABLE UP_THING ADD COLUMN EXTRA VARCHAR(10)"),
                CopyFaultIT::noChange,
                "has no target column");
    }

    @Test
    public void aTargetColumnNothingFillsFailsThePlan() throws Exception {
        assertPlanRefused(
                CopyFaultIT::noChange,
                t -> t.execute(addColumn("UP_THING", "NEWCOL", "VARCHAR(10)", true)),
                "NOT NULL without a default");
    }

    @Test
    public void aTargetNotNullTheSourceDataViolatesFailsThePlan() throws Exception {
        // CODE is NULL in every third source row
        assertPlanRefused(
                CopyFaultIT::noChange,
                t -> t.execute(notNull("UP_THING", "CODE", "CHAR(8)")),
                "UP_THING.CODE is NOT NULL, but");
    }

    @Test
    public void aTargetColumnTooShortForTheDataFailsThePlan() throws Exception {
        // TITLE values are up to 10 characters long
        assertPlanRefused(
                CopyFaultIT::noChange,
                t -> t.execute(resize("UP_THING", "TITLE", 5)),
                "UP_THING.TITLE holds 5 characters, but");
    }

    @Test
    public void aTargetUniqueKeyTheSourceDataViolatesFailsThePlan() throws Exception {
        // Four things per type
        assertPlanRefused(
                CopyFaultIT::noChange,
                t -> t.execute("CREATE UNIQUE INDEX UQ_THING_TYPE ON UP_THING (TYPE_ID)"),
                "has a unique key on [TYPE_ID], but");
    }

    @Test
    public void aTargetForeignKeyTheSourceDataViolatesFailsThePlan() throws Exception {
        assertPlanRefused(
                s -> {
                    s.execute("ALTER TABLE UP_THING DROP CONSTRAINT FK_THING_TYPE");
                    s.execute("UPDATE UP_THING SET TYPE_ID = 77 WHERE THING_ID = 15");
                },
                CopyFaultIT::noChange,
                "reference no row of UP_THING_TYPE");
    }

    /** An emoji in one source title (THING_ID 9). */
    private static void emojiTitle(TestDatabase s) throws SQLException {
        s.execute("UPDATE UP_THING SET TITLE = 'Thing 9 \uD83C\uDF31' WHERE THING_ID = 9");
    }

    @Test
    public void sourceTextOutsideTheTargetCodePageFailsThePlan() throws Exception {
        // MOD-I201, MOD-I202: VARCHAR on SQL Server's default collation, and a latin1 column on
        // MySQL/MariaDB, keep windows-1252
        Assumptions.assumeTrue(
                kind == Kind.SQLSERVER || kind.isMySqlFamily(),
                "PostgreSQL and Oracle choose the character set per database");
        assertPlanRefused(
                CopyFaultIT::emojiTitle,
                t -> {
                    if (kind.isMySqlFamily()) {
                        t.execute(
                                "ALTER TABLE UP_THING MODIFY TITLE VARCHAR(200) CHARACTER SET latin1");
                    }
                },
                "UP_THING.TITLE holds windows-1252 only, but 1 source rows of UP_THING.TITLE have"
                        + " other characters: the one with THING_ID = 9 has U+1F331. To copy this"
                        + " data, replace those characters in the source and copy again, or copy to"
                        + " a database with a Unicode character set"
                        + (kind == Kind.SQLSERVER ? ", such as PostgreSQL, MySQL, MariaDB" : ""));
    }

    @Test
    public void anEmojiForAUtf8mb3TargetColumnFailsThePlan() throws Exception {
        Assumptions.assumeTrue(kind.isMySqlFamily(), "utf8mb3 is MySQL's and MariaDB's");
        assertPlanRefused(
                CopyFaultIT::emojiTitle,
                t ->
                        t.execute(
                                "ALTER TABLE UP_THING MODIFY TITLE VARCHAR(200) CHARACTER SET utf8mb3"),
                "UP_THING.TITLE holds Unicode without supplementary characters only");
    }

    /**
     * HSQLDB can hold a string with an unpaired UTF-16 surrogate, which a UTF-8 target can't store.
     * The plan warns with the row key, and the row never verifies as copied unless the target holds
     * the same string. SQL Server's varchar in windows-1252 refuses it in the plan.
     */
    @Test
    public void anUnpairedSurrogateIsReportedAndNeverCopiedSilently() throws Exception {
        String title = "Thing 9 \uD800";
        if (kind == Kind.SQLSERVER) {
            assertPlanRefused(
                    s -> unpairedSurrogateTitle(s, title),
                    CopyFaultIT::noChange,
                    "the one with THING_ID = 9 has U+D800");
            return;
        }
        try (TestDatabase s = source();
                TestDatabase t = target()) {
            unpairedSurrogateTitle(s, title);
            ToolRun run = ToolRun.run(s, t, rules());
            assertTrue(
                    run.output.contains(
                            "1 source rows of UP_THING.TITLE have an unpaired UTF-16 surrogate"),
                    run.toString());
            assertTrue(run.output.contains("THING_ID = 9 has U+D800"), run.toString());
            String arrived = null;
            try (Connection c = t.connect();
                    Statement st = c.createStatement();
                    ResultSet rs =
                            st.executeQuery("SELECT TITLE FROM UP_THING WHERE THING_ID = 9")) {
                if (rs.next()) {
                    arrived = rs.getString(1);
                }
            }
            if (run.status == DbMigrate.OK) {
                assertEquals(title, arrived, run.toString());
            } else {
                assertEquals(DbMigrate.FAILED, run.status, run.toString());
                assertFalse(run.output.contains("SUCCESS"), run.toString());
            }
            // Recorded for the note: what this server made of it
            System.out.println(
                    kind
                            + ": status "
                            + run.status
                            + ", stored "
                            + (arrived == null
                                    ? "nothing"
                                    : arrived.chars()
                                            .mapToObj(Integer::toHexString)
                                            .collect(java.util.stream.Collectors.joining(" "))));
        }
    }

    private static void unpairedSurrogateTitle(TestDatabase s, String title) throws SQLException {
        try (Connection c = s.connect();
                PreparedStatement ps =
                        c.prepareStatement("UPDATE UP_THING SET TITLE = ? WHERE THING_ID = 9")) {
            ps.setString(1, title);
            assertEquals(1, ps.executeUpdate());
        }
    }

    private String addColumn(String table, String column, String type, boolean notNull) {
        String t = kind == Kind.SQLSERVER ? "N" + type : type;
        return "ALTER TABLE "
                + table
                + (kind.isMySqlFamily() || kind == Kind.SQLSERVER || kind == Kind.ORACLE
                        ? " ADD "
                        : " ADD COLUMN ")
                + column
                + " "
                + t
                + (notNull ? " NOT NULL" : "");
    }

    private String notNull(String table, String column, String type) {
        switch (kind) {
            case POSTGRES:
                return "ALTER TABLE " + table + " ALTER COLUMN " + column + " SET NOT NULL";
            case MARIADB:
            case MYSQL:
                return "ALTER TABLE " + table + " MODIFY " + column + " " + type + " NOT NULL";
            case SQLSERVER:
                return "ALTER TABLE "
                        + table
                        + " ALTER COLUMN "
                        + column
                        + " "
                        + type
                        + " NOT NULL";
            case ORACLE:
                return "ALTER TABLE " + table + " MODIFY " + column + " NOT NULL";
            default:
                throw new IllegalStateException(kind.toString());
        }
    }

    private String resize(String table, String column, int length) {
        switch (kind) {
            case POSTGRES:
                return "ALTER TABLE "
                        + table
                        + " ALTER COLUMN "
                        + column
                        + " TYPE VARCHAR("
                        + length
                        + ")";
            case MARIADB:
            case MYSQL:
                return "ALTER TABLE " + table + " MODIFY " + column + " VARCHAR(" + length + ")";
            case SQLSERVER:
                return "ALTER TABLE "
                        + table
                        + " ALTER COLUMN "
                        + column
                        + " VARCHAR("
                        + length
                        + ")";
            case ORACLE:
                return "ALTER TABLE " + table + " MODIFY " + column + " VARCHAR2(" + length + ")";
            default:
                throw new IllegalStateException(kind.toString());
        }
    }
}
