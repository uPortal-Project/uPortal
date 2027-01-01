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
package org.apereo.portal.dbmigrate.copy;

import static java.util.stream.Collectors.joining;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What this tool has done to a target, kept there in a table of its own, {@value
 * SchemaModel#RECORD_TABLE}. It says whether the first copy has finished, after which people may
 * have used the portal on the target, and where that copy split the raw events.
 *
 * <p>The portal doesn't know the table, and no plan contains it. Its dates are text, so that no
 * database rounds them or moves them to another zone.
 */
@SuppressFBWarnings(
        value = "SQL_INJECTION_SPRING_JDBC",
        justification =
                "The table's name is a constant or comes from the database's own metadata, quoted"
                        + " by Dialect.qualify; every value is a parameter.")
public final class MigrationRecord {

    /** The two copies of a migration. The constants' names are stored. */
    public enum Copy {
        /** Everything, or everything but the older raw events. */
        FIRST,
        /** {@code --raw-events older}. */
        OLDER_RAW_EVENTS
    }

    /**
     * @param run names the run that wrote the row
     * @param tables which tables the copy has, see {@link #tables}
     */
    private record Entry(String run, String finished, LocalDateTime rawEventsFrom, String tables) {}

    private final Dialect dialect;
    private final JdbcTemplate jdbc;
    private final String run = UUID.randomUUID().toString();
    private String table;
    private final Map<Copy, Entry> entries;

    private MigrationRecord(SchemaModel target, JdbcTemplate jdbc) {
        this.dialect = target.dialect();
        this.jdbc = jdbc;
        this.table = target.recordTable();
        this.entries = table == null ? Map.of() : entries();
    }

    public static MigrationRecord read(SchemaModel target, JdbcTemplate jdbc) {
        return new MigrationRecord(target, jdbc);
    }

    private Map<Copy, Entry> entries() {
        Map<Copy, Entry> out = new EnumMap<>(Copy.class);
        jdbc.query(
                "SELECT COPY_NAME, RUN_ID, FINISHED_AT, RAW_EVENTS_FROM, COPIED_TABLES FROM "
                        + dialect.qualify(table),
                rs -> {
                    String from = rs.getString(4);
                    out.put(
                            Copy.valueOf(rs.getString(1)),
                            new Entry(
                                    rs.getString(2),
                                    rs.getString(3),
                                    from == null ? null : LocalDateTime.parse(from),
                                    rs.getString(5)));
                });
        return out;
    }

    /** Whether the target has a record of the first copy, finished or not. */
    public boolean hasFirstCopy() {
        return entries.containsKey(Copy.FIRST);
    }

    /**
     * Whether people may have used the target: the first copy has finished, or one of the older raw
     * events has begun.
     */
    public boolean mayBeInUse() {
        Entry first = entries.get(Copy.FIRST);
        return first != null && first.finished() != null
                || entries.containsKey(Copy.OLDER_RAW_EVENTS);
    }

    /** The date from which the first copy has the raw events, in UTC; null when it didn't split. */
    public LocalDateTime rawEventsFrom() {
        Entry e = entries.get(Copy.FIRST);
        return e == null ? null : e.rawEventsFrom();
    }

    /** Whether the first copy, as far as it came, was one of the plan's tables and no others. */
    public boolean firstCopyHasTheTablesOf(MigrationPlan plan) {
        Entry e = entries.get(Copy.FIRST);
        return e != null && tables(plan).equals(e.tables());
    }

    /** Names a set of tables: their number, and a hash of their names. */
    private static String tables(MigrationPlan plan) {
        String names = plan.tables().stream().map(TableMapping::key).sorted().collect(joining(","));
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(names.getBytes(StandardCharsets.UTF_8));
            return plan.tables().size() + " " + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Notes that a copy begins, before it changes anything else in the target.
     *
     * @throws IllegalStateException when another run has changed the record since this one read it;
     *     what this run then decided may be wrong
     */
    public void start(
            Copy copy,
            MigrationPlan plan,
            LocalDateTime rawEventsFrom,
            Instant now,
            TransactionTemplate tx) {
        if (table == null) {
            createTable();
        }
        String t = dialect.qualify(table);
        try {
            tx.executeWithoutResult(
                    status -> {
                        // Locks the rows on every database, where SELECT ... FOR UPDATE doesn't
                        jdbc.update("UPDATE " + t + " SET COPY_NAME = COPY_NAME");
                        if (!entries().equals(entries)) {
                            throw anotherRun("Nothing was changed.");
                        }
                        // Only the rows that were read: a row that another run has added since
                        // stays, and the primary key refuses this run's
                        for (Map.Entry<Copy, Entry> e : entries.entrySet()) {
                            if (copy == Copy.FIRST || copy == e.getKey()) {
                                jdbc.update(
                                        "DELETE FROM " + t + " WHERE RUN_ID = ?",
                                        e.getValue().run());
                            }
                        }
                        jdbc.update(
                                "INSERT INTO "
                                        + t
                                        + " (COPY_NAME, RUN_ID, STARTED_AT, RAW_EVENTS_FROM,"
                                        + " COPIED_TABLES) VALUES (?, ?, ?, ?, ?)",
                                copy.name(),
                                run,
                                text(now),
                                rawEventsFrom == null ? null : rawEventsFrom.toString(),
                                tables(plan));
                    });
        } catch (DuplicateKeyException | PessimisticLockingFailureException e) {
            // The other run's row was not there yet when this one looked
            IllegalStateException another = anotherRun("Nothing was changed.");
            another.initCause(e);
            throw another;
        }
    }

    private void createTable() {
        String name =
                dialect.vendor() == Vendor.POSTGRESQL
                        ? SchemaModel.RECORD_TABLE.toLowerCase(Locale.ROOT)
                        : SchemaModel.RECORD_TABLE;
        try {
            jdbc.execute(
                    "CREATE TABLE "
                            + dialect.qualify(name)
                            + " (COPY_NAME VARCHAR(30) NOT NULL PRIMARY KEY,"
                            + " RUN_ID VARCHAR(36) NOT NULL,"
                            + " STARTED_AT VARCHAR(30) NOT NULL, FINISHED_AT VARCHAR(30),"
                            + " RAW_EVENTS_FROM VARCHAR(30),"
                            + " COPIED_TABLES VARCHAR(80) NOT NULL)");
        } catch (DataAccessException e) {
            throw new IllegalStateException(
                    "Can't create the tool's own table "
                            + name
                            + " in the target. Its user needs the right to create tables, and no"
                            + " other run may start at the same time. Nothing was changed",
                    e);
        }
        table = name;
    }

    /**
     * Checks that no other run has taken the copy over. In a transaction, none can until it ends.
     *
     * @throws IllegalStateException when another run has started since
     */
    public void hold(Copy copy) {
        int rows =
                jdbc.update(
                        "UPDATE "
                                + dialect.qualify(table)
                                + " SET RUN_ID = RUN_ID WHERE COPY_NAME = ? AND RUN_ID = ?",
                        copy.name(),
                        run);
        if (rows != 1) {
            throw anotherRun("This one stopped.");
        }
    }

    /**
     * Notes that a copy is complete, after everything else that the run had to do.
     *
     * @throws IllegalStateException when another run has started since
     */
    public void finish(Copy copy, Instant now, TransactionTemplate tx) {
        tx.executeWithoutResult(
                status -> {
                    int rows =
                            jdbc.update(
                                    "UPDATE "
                                            + dialect.qualify(table)
                                            + " SET FINISHED_AT = ? WHERE COPY_NAME = ? AND RUN_ID"
                                            + " = ?",
                                    text(now),
                                    copy.name(),
                                    run);
                    if (rows != 1) {
                        throw anotherRun("This copy doesn't count as finished.");
                    }
                });
    }

    private static IllegalStateException anotherRun(String effect) {
        return new IllegalStateException(
                "Another run of this tool has changed "
                        + SchemaModel.RECORD_TABLE
                        + " in the target since this one started. "
                        + effect
                        + " Let only one run at a time work on a target");
    }

    private static String text(Instant t) {
        return t.truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
