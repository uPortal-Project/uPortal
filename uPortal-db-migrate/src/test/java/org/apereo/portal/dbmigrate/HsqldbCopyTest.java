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

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;
import org.apereo.portal.dbmigrate.copy.GeneratorPositioner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Copies the {@link Fixture} between two in-memory HSQLDB databases through the command line and
 * checks the copy, the verification, the generator positions and the failure modes. Runs in a JVM
 * whose zone has a DST gap (America/New_York, set by the build).
 */
public class HsqldbCopyTest {

    private static final AtomicInteger RUN = new AtomicInteger();

    private String sourceUrl;
    private String targetUrl;
    private Connection source;
    private Connection target;
    private Path rules;
    private Path report;

    @BeforeEach
    public void setUp() throws Exception {
        int n = RUN.incrementAndGet();
        sourceUrl = "jdbc:hsqldb:mem:dbmig_src_" + n;
        targetUrl = "jdbc:hsqldb:mem:dbmig_tgt_" + n;
        source = DriverManager.getConnection(sourceUrl, "SA", "");
        target = DriverManager.getConnection(targetUrl, "SA", "");
        Fixture.createSchema(source, Vendor.HSQLDB);
        Fixture.insertRows(source, Vendor.HSQLDB);
        Fixture.createSchema(target, Vendor.HSQLDB);
        rules = Files.createTempFile("dbmig", ".rules");
        Files.write(rules, Fixture.RULES.getBytes(StandardCharsets.UTF_8));
        report = Files.createTempFile("dbmig", ".json");
    }

    @AfterEach
    public void tearDown() throws Exception {
        for (Connection c : Arrays.asList(source, target)) {
            try (Statement st = c.createStatement()) {
                st.execute("SHUTDOWN");
            }
            c.close();
        }
        Files.deleteIfExists(rules);
        Files.deleteIfExists(report);
        Files.deleteIfExists(
                report.resolveSibling(report.getFileName().toString().replace(".json", ".txt")));
    }

    private String output;

    private int run(String... extra) {
        List<String> args =
                new ArrayList<>(
                        Arrays.asList(
                                "--source-url",
                                sourceUrl,
                                "--source-user",
                                "SA",
                                "--source-password",
                                "",
                                "--target-url",
                                targetUrl,
                                "--target-user",
                                "SA",
                                "--target-password",
                                "",
                                "--rules",
                                rules.toString(),
                                "--report",
                                report.toString(),
                                "--batch-size",
                                "7",
                                "--threads",
                                "3"));
        args.addAll(Arrays.asList(extra));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int status =
                DbMigrateCli.run(
                        args.toArray(new String[0]),
                        new PrintStream(out, true),
                        new PrintStream(out, true));
        output = out.toString();
        System.out.println(output);
        return status;
    }

    @Test
    public void runsInAZoneWithDaylightSavingGaps() {
        assertEquals("America/New_York", TimeZone.getDefault().getID());
    }

    @Test
    public void copiesVerifiesAndPositionsGenerators() throws Exception {
        assertEquals(0, run());

        assertEquals(20, count(target, "UP_THING"));
        assertEquals(30, count(target, "UP_RAW_EVENTS"));
        assertEquals(2, count(target, "UP_SEQUENCE"));
        // The DST-gap wall-clock time is copied unchanged (not shifted to 03:30)
        try (Statement st = target.createStatement();
                ResultSet rs = st.executeQuery("SELECT CREATED FROM UP_THING WHERE THING_ID = 1")) {
            rs.next();
            assertEquals(Fixture.DST_GAP, rs.getObject(1, LocalDateTime.class));
        }
        // The self-reference was loaded in the second pass
        try (Statement st = target.createStatement();
                ResultSet rs =
                        st.executeQuery("SELECT PARENT_ID FROM UP_THING WHERE THING_ID = 3")) {
            rs.next();
            assertEquals(13, rs.getLong(1));
        }
        try (Statement st = target.createStatement();
                ResultSet rs = st.executeQuery("SELECT BODY FROM UP_THING WHERE THING_ID = 3")) {
            rs.next();
            assertEquals(Fixture.longText(), rs.getString(1));
        }
        // Generators: max(id) + allocationSize, never below the source's own position
        assertEquals(26, next(target, "UP_THING_SEQ")); // source next 26 >= 20 + 5
        assertEquals(6, next(target, "UP_THING_TYPE_SEQ")); // source next 3 < 5 + 1
        assertEquals(2030, next(target, "UP_RAW_EVENTS_SEQ")); // 1030 + 1000 > source 2001

        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"result\": \"SUCCESS\""), json);
        assertTrue(json.contains("\"verify\": \"OK\""), json);
    }

    @Test
    public void verifyOnlyDetectsAChangedValue() throws Exception {
        assertEquals(0, run());
        try (Statement st = target.createStatement()) {
            st.execute("UPDATE UP_THING SET TITLE = 'changed' WHERE THING_ID = 9");
        }
        assertEquals(1, run("--verify-only"));
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"verify\": \"MISMATCH\""), json);
    }

    @Test
    public void verifyOnlyDetectsAGeneratorBehindTheData() throws Exception {
        assertEquals(0, run());
        try (Statement st = target.createStatement()) {
            st.execute("ALTER SEQUENCE UP_THING_SEQ RESTART WITH 21");
        }
        assertEquals(1, run("--verify-only"));
    }

    @Test
    public void dryRunWritesNothing() throws Exception {
        assertEquals(0, run("--dry-run"));
        assertEquals(0, count(target, "UP_THING"));
        assertEquals(1, next(target, "UP_THING_SEQ"));
    }

    @Test
    public void refusesANonEmptyTargetUnlessCleared() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute("INSERT INTO UP_THING_TYPE VALUES (77, 'dataInit', TRUE)");
        }
        assertEquals(2, run());
        assertTrue(output.contains("Only if nobody has used it yet, pass --clear-target"), output);
        assertEquals(0, run("--clear-target"));
        assertEquals(20, count(target, "UP_THING"));
        assertEquals(5, count(target, "UP_THING_TYPE"));
    }

    /** Makes a finished copy look like one that stopped before its end. */
    private void stoppedBeforeItsEnd() throws Exception {
        try (Statement st = target.createStatement()) {
            assertEquals(1, st.executeUpdate("UPDATE UP_DB_MIGRATE SET FINISHED_AT = NULL"));
        }
    }

    @Test
    public void aFinishedCopyIsNotRepeatedWithoutAFlag() throws Exception {
        assertEquals(0, run());
        try (Statement st = target.createStatement()) {
            st.execute("UPDATE UP_THING SET TITLE = 'changed in 6.0' WHERE THING_ID = 9");
        }
        for (String[] how :
                new String[][] {
                    {},
                    {"--resume"},
                    {"--clear-target"},
                    {"--clear-target", "--dry-run"},
                    {"--clear-target", "--include", "UP_THING*"}
                }) {
            assertEquals(2, run(how));
            assertTrue(output.contains("The copy into this target has finished"), output);
            assertFalse(output.contains("pass --clear-target"), "a flag that would not help");
            assertFalse(output.contains("--discard-target-changes"), "a flag for rehearsals");
            assertEquals(1, count(target, "UP_THING WHERE TITLE = 'changed in 6.0'"));
        }
        assertEquals(0, run("--dry-run"), "only looks");
        assertEquals(0, run("--clear-target", "--discard-target-changes"));
        assertEquals(0, count(target, "UP_THING WHERE TITLE = 'changed in 6.0'"));
        assertEquals(2, run("--resume"), "finished again");
    }

    @Test
    public void onlyACopyThatPassedEveryCheckCountsAsFinished() throws Exception {
        try (Statement st = target.createStatement()) {
            // A constraint the plan can't check: the copy stops at it
            st.execute("ALTER TABLE UP_RAW_EVENTS ADD CONSTRAINT CK_FAULT CHECK (EVENT_ID < 1030)");
            assertEquals(1, run());
            assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
            st.execute("ALTER TABLE UP_RAW_EVENTS DROP CONSTRAINT CK_FAULT");
            // Copied, but the verification fails: a resumed run keeps the part as it is
            st.execute("UPDATE UP_RAW_EVENTS SET EVENT_DATA = '{}' WHERE EVENT_ID = 1010");
        }
        assertEquals(1, run("--resume", "--part-rows", "4"));
        assertTrue(output.contains("MISMATCH"), output);
        assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
        assertEquals(0, run("--clear-target"));
        assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NOT NULL"));
    }

    @Test
    public void aCheckOfAnUnfinishedCopyIsNoSuccess() throws Exception {
        assertEquals(0, run());
        stoppedBeforeItsEnd();
        assertEquals(1, run("--verify-only"));
        assertTrue(output.contains("Verified 4 of 4 tables"), output);
        assertTrue(output.contains("hasn't finished"), output);
        assertFalse(output.contains("SUCCESS"), output);
        assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"), "it only looks");
        assertEquals(0, run("--resume"));
        assertEquals(0, run("--verify-only"));
    }

    @Test
    public void lookingLeavesNoTableBehind() throws Exception {
        assertEquals(0, run("--dry-run"));
        assertEquals(1, run("--verify-only"));
        assertEquals(0, count(target, "INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME LIKE 'UP_DB%'"));
        assertEquals(0, run());
        try (Statement st = target.createStatement()) {
            st.execute("DELETE FROM UP_DB_MIGRATE");
        }
        assertEquals(0, run("--dry-run", "--clear-target"));
        assertEquals(0, run("--verify-only"));
        assertEquals(0, count(target, "UP_DB_MIGRATE"));
        // An empty table is no record
        assertEquals(0, run("--resume"));
        assertTrue(output.contains("no record of an earlier copy"), output);
        assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NOT NULL"));
    }

    @Test
    public void theRecordComesBeforeTheFirstDeletion() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute("INSERT INTO UP_THING_TYPE VALUES (77, 'dataInit', TRUE)");
            // A site's own table, which stops the clearing
            st.execute("CREATE TABLE MY_THINGS (T BIGINT REFERENCES UP_THING_TYPE)");
            st.execute("INSERT INTO MY_THINGS VALUES (77)");
        }
        assertEquals(1, run("--clear-target"));
        assertEquals(1, count(target, "UP_THING_TYPE"));
        assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
    }

    @Test
    public void withoutTheRightToCreateItsTableTheToolDeletesNothing() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute("INSERT INTO UP_THING_TYPE VALUES (77, 'dataInit', TRUE)");
            st.execute("CREATE USER LIMITED PASSWORD 'x'");
            for (String t :
                    new String[] {"UP_THING", "UP_THING_TYPE", "UP_RAW_EVENTS", "UP_SEQUENCE"}) {
                st.execute("GRANT ALL ON TABLE " + t + " TO LIMITED");
            }
            for (String g : Fixture.GENERATORS) {
                st.execute("GRANT ALL ON SEQUENCE " + g + " TO LIMITED");
            }
        }
        assertEquals(
                1, run("--clear-target", "--target-user", "LIMITED", "--target-password", "x"));
        assertTrue(output.contains("needs the right to create tables"), output);
        assertEquals(1, count(target, "UP_THING_TYPE"));
    }

    @Test
    public void aPartialRunDoesNotFinishAnUnfinishedCopyOfMoreTables() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute("ALTER TABLE UP_RAW_EVENTS ADD CONSTRAINT CK_FAULT CHECK (EVENT_ID < 1030)");
            assertEquals(1, run());
            st.execute("ALTER TABLE UP_RAW_EVENTS DROP CONSTRAINT CK_FAULT");
        }
        for (String[] options :
                new String[][] {
                    {"--resume", "--include", "UP_THING*"},
                    {"--clear-target", "--include", "UP_THING*"},
                    {"--resume", "--exclude", "UP_RAW_EVENTS"},
                    {"--clear-target", "--skip-raw-events"}
                }) {
            assertEquals(2, run(options));
            assertTrue(output.contains("it had other tables than this run"), output);
            assertEquals(1, count(target, "UP_DB_MIGRATE WHERE FINISHED_AT IS NULL"));
            assertEquals(28, count(target, "UP_RAW_EVENTS"));
        }
        assertEquals(0, run("--resume"));
        assertEquals(30, count(target, "UP_RAW_EVENTS"));
    }

    /** Another run takes over as soon as a row arrives in a table. */
    private void takenOverAt(String table) throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute(
                    "CREATE TRIGGER TAKE_OVER AFTER INSERT ON "
                            + table
                            + " FOR EACH STATEMENT UPDATE UP_DB_MIGRATE SET RUN_ID = 'other'");
        }
    }

    @Test
    public void aRunThatAnotherOneReplacedDeletesNothing() throws Exception {
        assertEquals(0, run());
        stoppedBeforeItsEnd();
        try (Statement st = target.createStatement()) {
            st.execute("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID = 1010");
        }
        takenOverAt("UP_DB_MIGRATE");
        for (String how : new String[] {"--clear-target", "--resume"}) {
            assertEquals(1, run(how));
            assertTrue(output.contains("Another run of this tool"), output);
            assertEquals(29, count(target, "UP_RAW_EVENTS"));
            assertEquals(20, count(target, "UP_THING"));
        }
    }

    @Test
    public void aRunThatAnotherOneReplacedCopiesNoFurtherTable() throws Exception {
        assertEquals(0, run("--dry-run"), "a dry run makes no table");
        try (Statement st = target.createStatement()) {
            st.execute("INSERT INTO UP_SEQUENCE VALUES ('dataInit', 1)");
            st.execute("CREATE TABLE MY_COUNTERS (S VARCHAR(255) REFERENCES UP_SEQUENCE)");
            st.execute("INSERT INTO MY_COUNTERS VALUES ('dataInit')");
            assertEquals(1, run("--clear-target"), "stops, but leaves the table");
            st.execute("DROP TABLE MY_COUNTERS");
        }
        takenOverAt("UP_THING_TYPE");
        assertEquals(1, run("--clear-target"));
        assertTrue(output.contains("Another run of this tool"), output);
        assertEquals(5, count(target, "UP_THING_TYPE"), "it had begun");
        assertEquals(0, count(target, "UP_THING"), "the next level");
        assertEquals(1, next(target, "UP_THING_SEQ"));
    }

    @Test
    public void aMigratedDatabaseIsASourceWithoutTheToolsTable() throws Exception {
        assertEquals(0, run());
        String url = targetUrl + "_next";
        try (Connection next = DriverManager.getConnection(url, "SA", "")) {
            Fixture.createSchema(next, Vendor.HSQLDB);
            assertEquals(0, run("--source-url", targetUrl, "--target-url", url));
            assertEquals(20, count(next, "UP_THING"));
            assertFalse(output.contains("UP_DB_MIGRATE"), output);
            assertEquals(1, count(next, "UP_DB_MIGRATE"), "its own record");
            try (Statement st = next.createStatement()) {
                st.execute("SHUTDOWN");
            }
        }
    }

    @Test
    public void failsOnAnUnmappedSourceTableUnlessExcluded() throws Exception {
        try (Statement st = source.createStatement()) {
            st.execute("CREATE TABLE UP_EXTRA (ID INTEGER PRIMARY KEY)");
        }
        assertEquals(2, run());
        assertEquals(0, count(target, "UP_THING"));
        assertEquals(0, run("--exclude", "UP_EXTRA"));
    }

    /** The servers of 5.17 found each other in it, and 6.0 has another table for that. */
    @ParameterizedTest
    @ValueSource(strings = {"", "--source-zone=America/New_York"})
    public void theTableOfJGroupsIsLeftOut(String zone) throws Exception {
        try (Statement st = source.createStatement()) {
            st.execute(
                    "CREATE TABLE \"jgroupsping\" (OWN_ADDR VARCHAR(200) NOT NULL, CLUSTER_NAME"
                            + " VARCHAR(200) NOT NULL, PING_DATA VARBINARY(5000), PRIMARY KEY"
                            + " (OWN_ADDR, CLUSTER_NAME))");
        }
        assertEquals(0, zone.isEmpty() ? run() : run(zone.split("=")), output);
        assertEquals(20, count(target, "UP_THING"));
    }

    @Test
    public void failsOnAnUnmappedSourceColumn() throws Exception {
        try (Statement st = source.createStatement()) {
            st.execute("ALTER TABLE UP_THING ADD COLUMN EXTRA VARCHAR(10)");
        }
        assertEquals(2, run());
    }

    @Test
    public void skipRawEventsLeavesTheTableOut() throws Exception {
        assertEquals(0, run("--skip-raw-events"));
        assertEquals(0, count(target, "UP_RAW_EVENTS"));
        assertEquals(20, count(target, "UP_THING"));
    }

    /** 5.17 has no such tables, and what the servers of 6.0 left in them is none of the copy's. */
    @Test
    public void theTablesOfTheCacheRemovalsNeedNoSource() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute(
                    "CREATE TABLE UP_CACHE_SERVER (SERVER_ID VARCHAR(36) NOT NULL, LAST_BATCH"
                            + " INTEGER NOT NULL, HEARTBEAT INTEGER NOT NULL, PRIMARY KEY"
                            + " (SERVER_ID))");
            st.execute(
                    "CREATE TABLE UP_CACHE_BATCH (SERVER_ID VARCHAR(36) NOT NULL, BATCH INTEGER NOT"
                            + " NULL, PART INTEGER NOT NULL, DATA VARBINARY(30000) NOT NULL,"
                            + " PRIMARY KEY (SERVER_ID, BATCH, PART))");
            st.execute("INSERT INTO UP_CACHE_SERVER VALUES ('a server', 1, 2)");
        }
        assertEquals(0, run(), output);
        assertEquals(20, count(target, "UP_THING"));
        assertEquals(1, count(target, "UP_CACHE_SERVER"));
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"result\": \"SUCCESS\""), json);
        assertTrue(json.contains("UP_CACHE_BATCH"), json);
    }

    /** The report's entry of a table, as text. */
    private String reported(String table) throws Exception {
        String json = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
        int start = json.indexOf("\"source\": \"" + table + "\"");
        return json.substring(start, json.indexOf('}', start));
    }

    @Test
    public void copiesAndVerifiesALargeTableInParts() throws Exception {
        assertEquals(0, run("--part-rows", "4"));
        assertEquals(30, count(target, "UP_RAW_EVENTS"));
        assertEquals(20, count(target, "UP_THING"));
        // Keys 1001 to 1030; the text key of UP_SEQUENCE can't be split
        String events = reported("UP_RAW_EVENTS");
        assertTrue(events.contains("\"parts\": 8,"), events);
        assertTrue(events.contains("\"copiedRows\": 30,"), events);
        assertTrue(events.contains("\"verifiedTargetRows\": 30,"), events);
        // The same rows in one part have the same hash
        String hash = events.replaceAll("(?s).*\"targetHash\": \"(\\w+)\".*", "$1");
        assertEquals(0, run("--verify-only"));
        assertTrue(reported("UP_RAW_EVENTS").contains(hash));
    }

    @Test
    public void aRowBesideTheKeysOfEveryPartFailsTheVerification() throws Exception {
        try (Statement st = source.createStatement()) {
            st.execute("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID BETWEEN 1009 AND 1020");
        }
        assertEquals(0, run("--part-rows", "4"));
        // Before the first key, in the gap, and after the last key
        for (int id : new int[] {-1, 1015, 5000}) {
            try (Statement st = target.createStatement()) {
                st.execute(
                        "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, \"TIMESTAMP\")"
                                + " VALUES ("
                                + id
                                + ", '{}', TIMESTAMP '2026-10-10 12:00:00')");
                assertEquals(1, run("--verify-only", "--part-rows", "4"), "row " + id);
                // Not only for the generator that is behind the last id
                assertTrue(reported("UP_RAW_EVENTS").contains("\"verify\": \"MISMATCH\""));
                st.execute("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID = " + id);
            }
        }
        assertEquals(0, run("--verify-only", "--part-rows", "4"));
    }

    @Test
    public void onePartThatFailsFailsItsTable() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute("ALTER TABLE UP_RAW_EVENTS ADD CHECK (EVENT_ID <> 1017)");
        }
        assertEquals(1, run("--part-rows", "4"));
        String events = reported("UP_RAW_EVENTS");
        assertTrue(events.contains("\"verify\": \"SKIPPED\""), events);
        assertEquals(1, next(target, "UP_RAW_EVENTS_SEQ"), "generators must not move");
    }

    @Test
    public void resumeCopiesOnlyTheRestOfACopyThatFailed() throws Exception {
        try (Statement st = target.createStatement()) {
            st.execute(
                    "ALTER TABLE UP_RAW_EVENTS ADD CONSTRAINT CK_FAULT CHECK (EVENT_ID <> 1017)");
        }
        assertEquals(1, run("--part-rows", "4"));
        // Still failing: a resumed copy that stops again reports it too
        assertEquals(1, run("--resume", "--part-rows", "4"));
        assertEquals(1, next(target, "UP_RAW_EVENTS_SEQ"), "generators must not move");
        try (Statement st = target.createStatement()) {
            st.execute("ALTER TABLE UP_RAW_EVENTS DROP CONSTRAINT CK_FAULT");
        }
        assertEquals(2, run("--part-rows", "4"), "needs --resume");
        assertEquals(0, run("--resume", "--part-rows", "4"));
        assertEquals(30, count(target, "UP_RAW_EVENTS"));
        assertEquals(2030, next(target, "UP_RAW_EVENTS_SEQ"));
        // Keys 1017 to 1020 are the part that failed
        String events = reported("UP_RAW_EVENTS");
        assertTrue(events.contains("\"copiedRows\": 4,"), events);
        assertTrue(events.contains("\"keptRows\": 26,"), events);
        assertTrue(events.contains("\"verifiedTargetRows\": 30,"), events);
        assertEquals(0, run("--verify-only"));
    }

    @Test
    public void resumeClearsAPartThatWasCutOffAndRowsOfDataInit() throws Exception {
        assertEquals(0, run());
        stoppedBeforeItsEnd();
        try (Statement st = target.createStatement()) {
            st.execute("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID IN (1011, 1012)");
            // As many rows as the source has, but not its rows. UP_THING references them, so it is
            // copied again too
            st.execute("UPDATE UP_THING_TYPE SET NAME = 'from dataInit' WHERE TYPE_ID = 2");
        }
        assertEquals(0, run("--resume", "--part-rows", "5"));
        String events = reported("UP_RAW_EVENTS");
        assertTrue(events.contains("\"keptRows\": 25,"), events);
        assertTrue(reported("UP_THING").contains("\"keptRows\": 0,"));
        assertEquals(20, count(target, "UP_THING"));
        assertEquals(0, run("--verify-only"));
    }

    @Test
    public void resumeLoadsTheForeignKeysOfASecondPassThatWasCutOff() throws Exception {
        for (String partRows : new String[] {"100", "4"}) {
            assertEquals(0, run("--clear-target", "--discard-target-changes"));
            stoppedBeforeItsEnd();
            try (Statement st = target.createStatement()) {
                st.execute("UPDATE UP_THING SET PARENT_ID = NULL WHERE THING_ID IN (3, 4)");
            }
            assertEquals(0, run("--resume", "--part-rows", partRows));
            assertEquals(0, run("--verify-only"));
        }
    }

    @Test
    public void resumeSetsTheSelfReferencesOfTheKeptPartsAgain() throws Exception {
        assertEquals(0, run());
        stoppedBeforeItsEnd();
        try (Statement st = target.createStatement()) {
            // 9 to 12 are a part. Clearing it first removes every self-reference of the table
            st.execute("UPDATE UP_THING SET PARENT_ID = NULL WHERE PARENT_ID = 12");
            st.execute("DELETE FROM UP_THING WHERE THING_ID = 12");
        }
        assertEquals(0, run("--resume", "--part-rows", "4"));
        String things = reported("UP_THING");
        assertTrue(things.contains("\"keptRows\": 16,"), things);
        assertTrue(things.contains("\"copiedRows\": 4,"), things);
        assertTrue(things.contains("\"deferredForeignKeyRows\": 10,"), things);
        try (Statement st = target.createStatement();
                ResultSet rs =
                        st.executeQuery(
                                "SELECT COUNT(*) FROM UP_THING WHERE PARENT_ID = THING_ID + 10")) {
            assertTrue(rs.next());
            assertEquals(10, rs.getInt(1));
        }
    }

    @Test
    public void resumeReportsAKeptPartWithOtherContent() throws Exception {
        assertEquals(0, run());
        stoppedBeforeItsEnd();
        try (Statement st = target.createStatement()) {
            st.execute("UPDATE UP_RAW_EVENTS SET EVENT_DATA = '{}' WHERE EVENT_ID = 1010");
        }
        assertEquals(1, run("--resume", "--part-rows", "4"));
        assertTrue(reported("UP_RAW_EVENTS").contains("\"verify\": \"MISMATCH\""));
        assertTrue(output.contains("repeat this command with --clear-target"), output);
        assertEquals(0, run("--clear-target"));
    }

    @Test
    public void resumeAlwaysVerifies() throws Exception {
        assertEquals(2, run("--resume", "--no-verify"));
        assertEquals(2, run("--resume", "--clear-target"));
    }

    @Test
    public void positionFormulaMatchesTheCopy() {
        assertEquals(26, GeneratorPositioner.position(20L, 5, 26L, 1L));
        assertEquals(6, GeneratorPositioner.position(5L, 1, 3L, 1L));
    }

    private static long count(Connection c, String table) throws SQLException {
        try (Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static long next(Connection c, String sequence) throws SQLException {
        try (Statement st = c.createStatement();
                ResultSet rs =
                        st.executeQuery(
                                "SELECT NEXT_VALUE FROM INFORMATION_SCHEMA.SEQUENCES"
                                        + " WHERE SEQUENCE_NAME = '"
                                        + sequence
                                        + "'")) {
            rs.next();
            return Long.parseLong(rs.getString(1));
        }
    }
}
