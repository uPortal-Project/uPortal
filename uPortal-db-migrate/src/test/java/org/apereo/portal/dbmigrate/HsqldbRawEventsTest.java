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
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * The raw events in two runs: what the portal still has to count with everything else, while both
 * portals are off, and the rest while 6.0 runs. The fixture's 30 events have the ids 1001 to 1030,
 * a second apart, from 2026-10-10 12:00:01 on.
 */
public class HsqldbRawEventsTest {

    private static final AtomicInteger N = new AtomicInteger();

    private Connection sourceConnection;
    private Connection targetConnection;
    private JdbcTemplate source;
    private JdbcTemplate target;
    private Path rules;
    private String sourceUrl;
    private String targetUrl;
    private String output;

    @BeforeEach
    public void setUp() throws Exception {
        int n = N.incrementAndGet();
        sourceUrl = "jdbc:hsqldb:mem:dbmig_raw_src_" + n;
        targetUrl = "jdbc:hsqldb:mem:dbmig_raw_tgt_" + n;
        sourceConnection = DriverManager.getConnection(sourceUrl, "SA", "");
        targetConnection = DriverManager.getConnection(targetUrl, "SA", "");
        source = new JdbcTemplate(new SingleConnectionDataSource(sourceConnection, true));
        target = new JdbcTemplate(new SingleConnectionDataSource(targetConnection, true));
        Fixture.createSchema(sourceConnection, Vendor.HSQLDB);
        Fixture.insertRows(sourceConnection, Vendor.HSQLDB);
        Fixture.createSchema(targetConnection, Vendor.HSQLDB);
        for (JdbcTemplate db : Arrays.asList(source, target)) {
            db.execute(
                    "CREATE TABLE UP_EVENT_AGGR_STATUS (N BIGINT PRIMARY KEY,"
                            + " LAST_EVENT_DATE TIMESTAMP, PROCESSING_TYPE VARCHAR(50))");
        }
        // The aggregator has counted the events before 12:00:21, ids 1001 to 1020
        status(1, "AGGREGATION", "2026-10-10 12:00:21.4");
        rules = Files.createTempFile("dbmig", ".rules");
        Files.write(rules, Fixture.RULES.getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    public void tearDown() throws Exception {
        for (Connection c : Arrays.asList(sourceConnection, targetConnection)) {
            try (Statement st = c.createStatement()) {
                st.execute("SHUTDOWN");
            }
            c.close();
        }
        Files.deleteIfExists(rules);
    }

    private void status(int id, String type, String date) {
        source.update("INSERT INTO UP_EVENT_AGGR_STATUS VALUES (?, ?, ?)", id, date, type);
    }

    /** A target without the tool's table, as after a site has deleted it. */
    private void forgetTheFirstRun() {
        target.execute("DROP TABLE UP_DB_MIGRATE");
    }

    /** Makes a finished first run look like one that stopped before its end. */
    private void stoppedBeforeItsEnd() {
        assertEquals(1, target.update("UPDATE UP_DB_MIGRATE SET FINISHED_AT = NULL"));
    }

    /** An hour after the last event. */
    private Instant now = Instant.parse("2026-10-10T13:00:00Z");

    /** Happens while the tool plans, after it has read its table. */
    private Runnable meanwhile = () -> {};

    private Clock clock() {
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Instant instant() {
                Runnable once = meanwhile;
                meanwhile = () -> {};
                once.run();
                return now;
            }
        };
    }

    private int run(String... extra) {
        List<String> args =
                new ArrayList<>(
                        List.of(
                                "--source-url=" + sourceUrl,
                                "--source-user=SA",
                                "--source-password=",
                                "--target-url=" + targetUrl,
                                "--target-user=SA",
                                "--target-password=",
                                "--rules=" + rules,
                                "--part-rows=4"));
        args.addAll(Arrays.asList(extra));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        int status;
        try {
            MigrationOptions options = DbMigrateCli.parse(args.toArray(new String[0]));
            status = new DbMigrate(options.clock(clock()), out).run();
        } catch (IllegalArgumentException | IOException e) {
            out.println(e.getMessage());
            status = DbMigrate.PLAN_ERROR;
        }
        output = bytes.toString(StandardCharsets.UTF_8);
        System.out.println(output);
        return status;
    }

    private long count(String condition) {
        return target.queryForObject(
                "SELECT COUNT(*) FROM UP_RAW_EVENTS WHERE " + condition, Long.class);
    }

    /** An event of the portal that now runs on the target. */
    private void newEvent(long id) {
        target.update(
                "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, \"TIMESTAMP\")"
                        + " VALUES (?, '{}', TIMESTAMP '2026-10-11 08:00:00')",
                id);
    }

    @Test
    public void recentEventsFirstAndTheOlderOnesWhileThePortalRuns() {
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(10, count("EVENT_ID BETWEEN 1021 AND 1030"));
        assertEquals(10, count("1 = 1"));
        assertEquals(
                20, target.queryForObject("SELECT COUNT(*) FROM UP_THING", Long.class).longValue());
        assertTrue(output.contains("Raw events before 2026-10-10 12:00:21 (UTC)"), output);
        assertEquals(0, run("--raw-events=recent", "--verify-only"));

        newEvent(5001);
        // Lower than the first run would set it for that event, so that any change shows
        target.execute("ALTER SEQUENCE UP_RAW_EVENTS_SEQ RESTART WITH 4001");
        assertEquals(0, run("--raw-events=older"));
        assertEquals(31, count("1 = 1"));
        assertEquals(20, count("EVENT_ID <= 1020"));
        assertEquals(0, run("--raw-events=older", "--verify-only"));
        // The portal moves its generators itself
        assertEquals("4001", nextRawEventId());
    }

    private String nextRawEventId() {
        return target.queryForObject(
                "SELECT NEXT_VALUE FROM INFORMATION_SCHEMA.SEQUENCES"
                        + " WHERE SEQUENCE_NAME = 'UP_RAW_EVENTS_SEQ'",
                String.class);
    }

    @Test
    public void theFirstRunKeepsTheIdsOfTheEventsThatFollow() {
        // Ids don't have to follow the time: each server takes a block of them. And after an
        // import the generator can be behind the rows
        source.update("UPDATE UP_RAW_EVENTS SET EVENT_ID = 9000 WHERE EVENT_ID = 1005");
        assertEquals(0, run("--raw-events=recent"));
        assertEquals("10000", nextRawEventId());
    }

    @Test
    public void aMissingOlderEventFailsTheSecondRunsVerification() {
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(0, run("--raw-events=older"));
        target.update("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID = 1003");
        assertEquals(1, run("--raw-events=older", "--verify-only"));
        assertEquals(0, run("--raw-events=older", "--resume"));
        assertEquals(30, count("1 = 1"));
    }

    @Test
    public void startingTheSecondRunOverLeavesTheOtherEventsAlone() {
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(0, run("--raw-events=older"));
        newEvent(5001);
        assertEquals(2, run("--raw-events=older"), "the older events are there");
        assertEquals(0, run("--raw-events=older", "--clear-target"));
        assertEquals(31, count("1 = 1"));
    }

    @Test
    public void eventsThePortalIsAboutToDeleteStayBehind() {
        source.update(
                "UPDATE UP_RAW_EVENTS SET \"TIMESTAMP\" = TIMESTAMP '2026-10-08 12:00:00'"
                        + " WHERE EVENT_ID <= 1005");
        status(2, "PURGING", "2026-10-08 10:00:00");
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(0, run("--raw-events=older"));
        // The portal deletes them during or after the run
        assertEquals(0, count("EVENT_ID <= 1005"));
        assertEquals(25, count("1 = 1"));
        // Purged up to 10:00 on the 8th when 12:00:21.4 was counted; it is 13:00 now, and a day
        assertTrue(output.contains("Raw events before 2026-10-09 10:59:38"), output);
    }

    @Test
    public void aLongDowntimeMovesTheEventsThatStayBehind() {
        source.update(
                "UPDATE UP_RAW_EVENTS SET \"TIMESTAMP\" = TIMESTAMP '2026-10-09 18:00:00'"
                        + " WHERE EVENT_ID <= 1005");
        status(2, "PURGING", "2026-10-08 10:00:00");
        // Both portals were off for a day and a half. When the 6.0 portal has caught up, it deletes
        // events up to the evening of the 9th, though it hasn't started to yet
        now = Instant.parse("2026-10-12T00:00:00Z");
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(0, run("--raw-events=older"));
        assertEquals(0, count("EVENT_ID <= 1005"));
        assertEquals(10, count("1 = 1"), "nothing left to copy");
    }

    @Test
    public void resumingTheFirstRunIsRefusedOnceThePortalHasRunOnTheTarget() {
        assertEquals(0, run("--raw-events=recent"));
        stoppedBeforeItsEnd();
        // Before that, it is allowed
        assertEquals(0, run("--raw-events=recent", "--resume"));
        stoppedBeforeItsEnd();
        target.update("UPDATE UP_THING SET TITLE = 'changed in 6.0' WHERE THING_ID = 9");
        // A sign-in, before the aggregator has started
        newEvent(5001);
        assertRefusedAsUsed();
        assertFalse(output.contains("--raw-events older"), "it would be refused");
        // The aggregator has moved on, and the purge has taken the events
        target.update("DELETE FROM UP_RAW_EVENTS WHERE EVENT_ID = 5001");
        target.update(
                "UPDATE UP_EVENT_AGGR_STATUS SET LAST_EVENT_DATE ="
                        + " TIMESTAMP '2026-10-11 08:00:00'");
        assertRefusedAsUsed();
        assertEquals(2, run("--skip-raw-events", "--resume"), "without the raw events");
        target.update("DELETE FROM UP_EVENT_AGGR_STATUS");
        newEvent(5001);
        assertEquals(2, run("--skip-raw-events", "--resume"), "by the event alone");
    }

    @Test
    public void theSecondRunIsRefusedWhenTheOldPortalHasRunAgain() {
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(0, run("--raw-events=older"));
        newEvent(5001);
        // 5.17 was started again after 6.0, and its aggregator counted up to then
        source.update(
                "UPDATE UP_EVENT_AGGR_STATUS SET LAST_EVENT_DATE ="
                        + " TIMESTAMP '2026-10-11 10:00:00'");
        for (String how : new String[] {"--clear-target", "--resume"}) {
            assertEquals(2, run("--raw-events=older", how));
            assertTrue(output.contains("the source's portal has run again"), output);
            assertFalse(output.contains("2026-10-11 10:00:00"), "the wrong date to give");
            assertEquals(1, count("EVENT_ID = 5001"));
            assertEquals(31, count("1 = 1"));
        }
        // Someone looks the new date up and gives that one
        String wrong = "--raw-events-before=2026-10-11T10:00:00";
        assertEquals(2, run("--raw-events=older", "--resume", wrong));
        assertTrue(output.contains("the date of the first copy into this target"), output);
        forgetTheFirstRun();
        for (String how : new String[] {"--clear-target", "--resume", "--dry-run"}) {
            assertEquals(2, run("--raw-events=older", how, wrong));
            assertTrue(output.contains("such as 5001 of 2026-10-11 08:00:00"), output);
            assertEquals(31, count("1 = 1"));
        }
        assertEquals(2, run("--raw-events=older", "--resume"), "without the date");
        assertTrue(output.contains("add --raw-events-before"), output);
    }

    @Test
    public void theSecondRunGoesOnWithoutTheTableWhenItGetsTheDate() {
        assertEquals(0, run("--raw-events=recent"));
        forgetTheFirstRun();
        assertEquals(0, run("--raw-events=older", "--raw-events-before=2026-10-10T12:00:21"));
        assertEquals(30, count("1 = 1"));
        // 6.0 runs by then, whatever became of the first run's row
        assertEquals(2, run("--raw-events=recent", "--resume"));
        assertTrue(output.contains("The copy into this target has finished"), output);
    }

    @Test
    public void theSecondRunNeedsAFirstOneThatFinishedAndLeftSomething() {
        assertEquals(2, run("--raw-events=older"));
        assertTrue(output.contains("no record of a first copy"), output);
        assertEquals(0, run("--raw-events=recent"));
        stoppedBeforeItsEnd();
        assertEquals(2, run("--raw-events=older"));
        assertTrue(output.contains("hasn't finished"), output);
        assertTrue(output.contains("never run the first copy again"), output);
        assertEquals(0, run("--skip-raw-events", "--clear-target", "--discard-target-changes"));
        assertEquals(2, run("--raw-events=older"));
        assertTrue(output.contains("didn't leave older raw events"), output);
        assertEquals(2, run("--raw-events=recent", "--resume"));
        assertFalse(output.contains("use --raw-events older"), "it would be refused");
    }

    @Test
    public void anIdlePortalOnTheTargetIsKeptAlsoWhenTheOldOneRanAgain() {
        assertEquals(0, run("--raw-events=recent"));
        target.update("UPDATE UP_THING SET TITLE = 'changed in 6.0' WHERE THING_ID = 9");
        // Nobody visited 6.0 for hours, so it purged its events; 5.17 was started again later
        target.update("DELETE FROM UP_RAW_EVENTS");
        source.update(
                "UPDATE UP_EVENT_AGGR_STATUS SET LAST_EVENT_DATE ="
                        + " TIMESTAMP '2026-10-11 10:00:00'");
        assertRefusedAsUsed("The copy into this target has finished");
        assertEquals(2, run("--raw-events=recent", "--clear-target"));
        assertEquals(
                "changed in 6.0",
                target.queryForObject(
                        "SELECT TITLE FROM UP_THING WHERE THING_ID = 9", String.class));
    }

    @Test
    public void theSecondRunCopiesNothingElse() {
        assertEquals(0, run("--raw-events=recent"));
        assertEquals(2, run("--raw-events=older", "--include=UP_THING"));
        assertTrue(output.contains("excludes --include"), output);
    }

    @Test
    public void resumingTheFirstRunIsRefusedAlsoWhenTheOldPortalRanAfterTheNewOne() {
        assertEquals(0, run("--raw-events=recent"));
        forgetTheFirstRun();
        target.update("UPDATE UP_THING SET TITLE = 'changed in 6.0' WHERE THING_ID = 9");
        newEvent(5001);
        // 5.17 was started again: its events and its aggregator are later than 6.0's
        source.update(
                "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, \"TIMESTAMP\")"
                        + " VALUES (2001, '{}', TIMESTAMP '2026-10-11 09:00:00')");
        source.update(
                "UPDATE UP_EVENT_AGGR_STATUS SET LAST_EVENT_DATE ="
                        + " TIMESTAMP '2026-10-11 10:00:00'");
        assertRefusedAsUsed("such as 5001 of");
        // Also when 5.17 has given the same id to an event of its own
        source.update("UPDATE UP_RAW_EVENTS SET EVENT_ID = 5001 WHERE EVENT_ID = 2001");
        assertRefusedAsUsed("such as 5001 of");
        // And when the run doesn't copy the raw events
        for (String option :
                new String[] {
                    "--skip-raw-events", "--exclude=UP_RAW_EVENTS", "--include=UP_THING*"
                }) {
            assertEquals(2, run("--resume", option), option);
            assertTrue(output.contains("such as 5001 of"), output);
            assertTrue(output.contains("delete those rows there"), output);
            assertTrue(output.contains("--raw-events-before and the date"), output);
            assertEquals(
                    "changed in 6.0",
                    target.queryForObject(
                            "SELECT TITLE FROM UP_THING WHERE THING_ID = 9", String.class));
        }
    }

    @Test
    public void anEventFromAClockThatWasAheadDoesNotHideThoseOfThePortal() {
        source.update(
                "UPDATE UP_RAW_EVENTS SET \"TIMESTAMP\" = TIMESTAMP '2027-01-01 00:00:00'"
                        + " WHERE EVENT_ID = 1030");
        assertEquals(0, run("--raw-events=recent"));
        forgetTheFirstRun();
        assertEquals(0, run("--raw-events=recent", "--resume"), "all are the source's");
        assertTrue(output.contains("no record of an earlier copy"), output);
        forgetTheFirstRun();
        target.update("UPDATE UP_THING SET TITLE = 'changed in 6.0' WHERE THING_ID = 9");
        newEvent(5001);
        assertRefusedAsUsed("such as 5001 of");
    }

    @Test
    public void aTargetWithoutAnySignOfAPortalIsNamedBeforeItsRowsAreDeleted() {
        String warning = "can't tell whether people have used it";
        assertEquals(0, run("--skip-raw-events"));
        assertFalse(output.contains(warning), "an empty target");
        target.update("DELETE FROM UP_EVENT_AGGR_STATUS");
        stoppedBeforeItsEnd();
        assertEquals(0, run("--skip-raw-events", "--clear-target"));
        assertTrue(output.contains(warning), output);
        stoppedBeforeItsEnd();
        assertEquals(0, run("--skip-raw-events", "--clear-target"));
        assertFalse(output.contains(warning), "it has the date now");
    }

    @Test
    public void startingTheFirstRunOverNeedsAFlagOnceThePortalHasRunOnTheTarget() {
        assertEquals(0, run("--raw-events=recent"));
        forgetTheFirstRun();
        assertEquals(0, run("--raw-events=recent", "--clear-target"), "nobody has used it");
        forgetTheFirstRun();
        newEvent(5001);
        for (String mode : new String[] {"--raw-events=recent", "--dry-run", "--skip-raw-events"}) {
            assertEquals(2, run(mode, "--clear-target"));
            assertTrue(output.contains("A portal has run on the target"), output);
            assertEquals(1, count("EVENT_ID = 5001"));
        }
        assertEquals(0, run("--raw-events=recent", "--clear-target", "--discard-target-changes"));
        assertEquals(0, count("EVENT_ID = 5001"));
        assertEquals(2, run("--resume", "--discard-target-changes"), "not for --resume");
        forgetTheFirstRun();
        // Back to 5.17 and on with it for a day: its events are later, so a new try needs no flag
        newEvent(5001);
        source.update(
                "INSERT INTO UP_RAW_EVENTS (EVENT_ID, EVENT_DATA, \"TIMESTAMP\")"
                        + " VALUES (2001, '{}', TIMESTAMP '2026-10-12 09:00:00')");
        assertEquals(0, run("--raw-events=recent", "--clear-target"));
    }

    private void assertRefusedAsUsed() {
        assertRefusedAsUsed("A portal has run on the target");
    }

    private void assertRefusedAsUsed(String reason) {
        for (String events : new String[] {"recent", "all"}) {
            assertEquals(2, run("--raw-events=" + events, "--resume"));
            assertTrue(output.contains(reason), output);
            assertEquals(
                    "changed in 6.0",
                    target.queryForObject(
                            "SELECT TITLE FROM UP_THING WHERE THING_ID = 9", String.class));
        }
    }

    @Test
    public void withoutAnAggregatedEventTheFirstRunCopiesAll() {
        source.update("DELETE FROM UP_EVENT_AGGR_STATUS");
        assertEquals(0, run("--raw-events=recent"));
        assertTrue(output.contains("so all raw events are copied"), output);
        assertEquals(30, count("1 = 1"));
        assertEquals(2, run("--raw-events=older"));
        assertTrue(output.contains("didn't leave older raw events"), output);
    }

    @Test
    public void aCopyThatFinishesWhileAnotherRunPlansIsKept() {
        assertEquals(0, run("--raw-events=recent"));
        for (String how : new String[] {"--resume", "--clear-target"}) {
            stoppedBeforeItsEnd();
            meanwhile =
                    () -> {
                        target.update("UPDATE UP_DB_MIGRATE SET FINISHED_AT = 'now'");
                        target.update("UPDATE UP_THING SET TITLE = 'live' WHERE THING_ID = 9");
                    };
            assertEquals(1, run("--raw-events=recent", how));
            assertTrue(output.contains("Another run of this tool"), output);
            assertEquals(
                    "live",
                    target.queryForObject(
                            "SELECT TITLE FROM UP_THING WHERE THING_ID = 9", String.class));
        }
        assertEquals(2, run("--raw-events=recent", "--resume"), "still finished");
    }

    @Test
    public void aRunWithoutTheRawEventsCannotSplitThem() {
        assertEquals(2, run("--raw-events=recent", "--exclude=UP_RAW_EVENTS"));
        assertTrue(output.contains("which this run doesn't copy"), output);
        assertEquals(
                0, target.queryForObject("SELECT COUNT(*) FROM UP_THING", Long.class).longValue());
    }
}
