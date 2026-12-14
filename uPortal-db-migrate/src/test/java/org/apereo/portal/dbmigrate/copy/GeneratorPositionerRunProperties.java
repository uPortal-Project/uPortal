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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tuple;
import net.jqwik.api.lifecycle.AddLifecycleHook;
import org.apereo.portal.dbmigrate.PropertySettings;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.GeneratorTarget;
import org.apereo.portal.dbmigrate.plan.GeneratorTarget.Storage;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.Table;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link GeneratorPositioner#run} against real generators in in-memory HSQLDB databases: a
 * sequence, or Hibernate's one-row table (empty or not), serving two id columns. Whatever ids the
 * tables hold (none, negative, or near the largest long) and wherever the source's and the target's
 * generators stand, after positioning the first id Hibernate hands out is above every id in the
 * tables, under POOLED, POOLED_LO and no optimizer. Where no such position exists, the generator is
 * reported as failed with its name and left alone. The positions are never moved back.
 *
 * <p>The sibling {@code GeneratorProperties} integration test runs the whole copy against every
 * vendor's generators.
 */
@AddLifecycleHook(PropertySettings.class)
class GeneratorPositionerRunProperties {

    private static final AtomicInteger DATABASES = new AtomicInteger();
    private static final Dialect HSQLDB = Dialect.forVendor(Vendor.HSQLDB, null, "PUBLIC");

    /** What one try sets up. */
    static final class Setup {
        List<Long> firstIds;
        List<Long> secondIds;
        Storage targetStorage;

        /** Next value of the target generator; null for a generator table without a row. */
        Long targetNext;

        /** The target sequence's increment (the allocation when the catalog has none). */
        int increment;

        /** The catalog's allocationSize; 0 when the generator is not in the catalog. */
        int catalogAllocation;

        Storage sourceStorage;
        Long sourceNext;

        @Override
        public String toString() {
            return "ids "
                    + firstIds
                    + " and "
                    + secondIds
                    + ", target "
                    + targetStorage
                    + " at "
                    + targetNext
                    + " (increment "
                    + increment
                    + ", catalog allocation "
                    + catalogAllocation
                    + "), source "
                    + sourceStorage
                    + " at "
                    + sourceNext;
        }
    }

    @Provide
    Arbitrary<Long> id() {
        return Arbitraries.frequencyOf(
                Tuple.of(4, Arbitraries.longs().between(-50, 60)),
                Tuple.of(2, Arbitraries.longs().between(1, 1L << 40)),
                Tuple.of(1, Arbitraries.longs().between(Long.MAX_VALUE - 20_000, Long.MAX_VALUE)),
                Tuple.of(1, Arbitraries.longs().between(Long.MIN_VALUE, Long.MIN_VALUE + 10)));
    }

    @Provide
    Arbitrary<Setup> setups() {
        Arbitrary<List<Long>> ids = id().list().uniqueElements().ofMaxSize(4);
        Arbitrary<Storage> targetStorage = Arbitraries.of(Storage.SEQUENCE, Storage.TABLE);
        Arbitrary<Long> targetNext =
                Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.just(1L)),
                        Tuple.of(2, Arbitraries.longs().between(1, 200)),
                        Tuple.of(1, Arbitraries.longs().between(1, 1L << 41)));
        Arbitrary<Integer> increment = Arbitraries.of(1, 5, 50, 1000);
        Arbitrary<Integer> catalog = Arbitraries.of(0, 1, 10, 50, 1000);
        Arbitrary<Storage> sourceStorage =
                Arbitraries.of(Storage.NONE, Storage.SEQUENCE, Storage.TABLE);
        Arbitrary<Long> sourceNext =
                Arbitraries.frequencyOf(
                        Tuple.of(3, Arbitraries.longs().between(1, 200)),
                        Tuple.of(1, Arbitraries.longs().between(1, 1L << 41)));
        Arbitrary<Boolean> emptyTable = Arbitraries.of(true, false);
        return Combinators.combine(
                        ids,
                        ids,
                        targetStorage,
                        targetNext,
                        increment,
                        catalog,
                        sourceStorage,
                        sourceNext)
                .flatAs(
                        (a, b, ts, tn, inc, cat, ss, sn) ->
                                emptyTable.map(
                                        empty -> {
                                            Setup s = new Setup();
                                            s.firstIds = a;
                                            s.secondIds = b;
                                            s.targetStorage = ts;
                                            s.targetNext = ts == Storage.TABLE && empty ? null : tn;
                                            s.increment = ts == Storage.TABLE ? 1 : inc;
                                            s.catalogAllocation = cat;
                                            s.sourceStorage = ss;
                                            s.sourceNext = ss == Storage.NONE ? null : sn;
                                            return s;
                                        }));
    }

    @Property(tries = 300)
    void afterPositioningOnlyNewIdsAreHandedOut(@ForAll("setups") Setup s) {
        try (Databases db = new Databases(s)) {
            GeneratorPositioner.Result r = db.run(true);
            Long max = max(s);
            int allocation = s.catalogAllocation > 0 ? s.catalogAllocation : s.increment;
            assertEquals(s.toString(), allocation, r.allocationSize);
            assertEquals(s.toString(), max, r.maxId);
            assertEquals(s.toString(), s.sourceNext, r.sourceNext);
            assertEquals(s.toString(), s.targetNext, r.targetBefore);
            if (max != null && max > Long.MAX_VALUE - allocation) {
                // No value hands out ids above max: refused, and the generator stays
                assertFalse(s + ": " + r.message, r.ok);
                assertNotNull(r.message);
                assertTrue(r.message, r.message.contains(String.valueOf(max)));
                assertFalse(r.changed);
                assertEquals(s.toString(), s.targetNext, db.targetNextOrNull());
                return;
            }
            assertTrue(s + ": " + r.message, r.ok);
            long next = db.targetNext();
            assertEquals(s.toString(), Long.valueOf(next), r.targetAfter);
            assertEquals(s.toString(), s.targetNext == null || next != s.targetNext, r.changed);
            if (s.targetNext != null) {
                assertTrue(s + " moved back to " + next, next >= s.targetNext);
            }
            if (s.sourceNext != null) {
                assertTrue(s + " below the source at " + next, next >= s.sourceNext);
            }
            if (max == null && s.sourceNext == null) {
                assertEquals("no copied ids", r.message);
            }
            if (max != null) {
                long drawn = db.draw();
                assertEquals(s.toString(), next, drawn);
                // POOLED hands out drawn-allocation+1 .. drawn (from 1 when drawn is the initial
                // value 1); POOLED_LO drawn .. drawn+allocation-1; no optimizer: drawn
                long pooled = drawn == 1 ? 1 : drawn - allocation + 1;
                assertTrue(s + ": POOLED hands out " + pooled, pooled > max);
                assertTrue(s + ": POOLED_LO hands out " + drawn, drawn > max);
            }
        }
    }

    @Property(tries = 150)
    void checkingOnlyChangesNothingAndReportsTheSamePositions(@ForAll("setups") Setup s) {
        try (Databases db = new Databases(s)) {
            GeneratorPositioner.Result r = db.run(false);
            assertFalse(r.changed);
            assertEquals(s.toString(), s.targetNext, db.targetNextOrNull());
            Long max = max(s);
            int allocation = r.allocationSize;
            if (max != null && max > Long.MAX_VALUE - allocation) {
                assertFalse(r.ok);
                return;
            }
            assertEquals(s.toString(), s.targetNext, r.targetAfter);
            long floor = GeneratorPositioner.requiredNext(max, allocation);
            if (s.sourceNext != null) {
                floor = Math.max(floor, s.sourceNext);
            }
            boolean safe = s.targetNext != null && s.targetNext >= floor;
            boolean nothingToDo = max == null && s.sourceNext == null;
            assertEquals(s + ": " + r.message, safe || nothingToDo, r.ok);
            if (!r.ok) {
                assertTrue(r.message, r.message.startsWith("next value " + s.targetNext));
                assertTrue(r.message, r.message.contains("below " + floor));
                assertTrue(r.message, r.message.contains("allocationSize " + allocation));
                assertEquals(
                        r.message,
                        s.sourceNext != null,
                        r.message.contains("source next " + s.sourceNext));
            }
        }
    }

    /** The highest id across both served columns. */
    private static Long max(Setup s) {
        List<Long> all = new ArrayList<>(s.firstIds);
        all.addAll(s.secondIds);
        return all.isEmpty() ? null : Collections.max(all);
    }

    // ------------------------------------------------------------------ examples

    @Example
    void aFailedGeneratorDoesNotStopTheOthers() {
        Setup broken = new Setup();
        broken.firstIds = Collections.singletonList(Long.MAX_VALUE);
        broken.secondIds = Collections.emptyList();
        broken.targetStorage = Storage.SEQUENCE;
        broken.targetNext = 1L;
        broken.increment = 1;
        broken.catalogAllocation = 50;
        broken.sourceStorage = Storage.NONE;
        try (Databases db = new Databases(broken)) {
            // A second generator, after the one that cannot be positioned
            db.target.execute("CREATE SEQUENCE G2 AS BIGINT START WITH 1 INCREMENT BY 1");
            GeneratorTarget g2 =
                    new GeneratorTarget(
                            "G2", Storage.SEQUENCE, null, null, Storage.NONE, null, 1, "test");
            g2.addServed(new GeneratorTarget.Served(db.first, "ID"));
            db.plan.generators().add(g2);
            List<GeneratorPositioner.Result> results =
                    GeneratorPositioner.run(db.plan, db.source, db.target, db.targetTx, true);
            assertEquals(2, results.size());
            assertFalse(results.get(0).ok);
            assertEquals("G", results.get(0).name);
            assertEquals("SEQUENCE", results.get(0).targetStorage);
            assertEquals("NONE", results.get(0).sourceStorage);
            assertEquals("test", results.get(0).origin);
            assertEquals(List.of("T1.ID", "T2.ID"), results.get(0).served);
            assertEquals("G2", results.get(1).name);
            // G2 serves T1 too, with allocation 1: no next value above Long.MAX_VALUE either
            assertFalse(results.get(1).ok);
        }
    }

    @Example
    void sourceStorageIsReportedWithItsName() {
        Setup s = new Setup();
        s.firstIds = Collections.singletonList(7L);
        s.secondIds = Collections.emptyList();
        s.targetStorage = Storage.TABLE;
        s.targetNext = null;
        s.increment = 1;
        s.catalogAllocation = 1;
        s.sourceStorage = Storage.TABLE;
        s.sourceNext = 30L;
        try (Databases db = new Databases(s)) {
            GeneratorPositioner.Result r = db.run(true);
            assertEquals("TABLE SRC", r.sourceStorage);
            assertEquals("TABLE", r.targetStorage);
            assertEquals(8, r.required);
            assertEquals(Long.valueOf(30), r.targetAfter);
            assertTrue(r.changed);
            assertNull(r.message);
        }
    }

    @Example
    void identityColumnsContinueAboveTheCopiedIds() {
        Setup s = new Setup();
        s.firstIds = Collections.emptyList();
        s.secondIds = Collections.emptyList();
        s.targetStorage = Storage.SEQUENCE;
        s.targetNext = 1L;
        s.increment = 1;
        s.sourceStorage = Storage.NONE;
        try (Databases db = new Databases(s)) {
            db.target.execute(
                    "CREATE TABLE IDT (ID BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,"
                            + " V INT)");
            db.target.execute("CREATE TABLE IDE (ID BIGINT GENERATED BY DEFAULT AS IDENTITY)");
            db.target.update("INSERT INTO IDT (ID, V) VALUES (41, 0), (7, 0)");
            Table idt = new Table(null, "PUBLIC", "IDT");
            Table ide = new Table(null, "PUBLIC", "IDE");
            Column id = Column.of("ID", Types.BIGINT, "BIGINT", 19, 0);
            db.plan.identityColumns().add(new MigrationPlan.IdentityColumn(idt, id));
            db.plan.identityColumns().add(new MigrationPlan.IdentityColumn(ide, id));
            List<String> done =
                    GeneratorPositioner.resetIdentities(db.plan, db.target, db.targetTx);
            assertEquals(2, done.size());
            assertTrue(done.get(0), done.get(0).endsWith("next=42"));
            assertTrue(done.get(1), done.get(1).endsWith("next=1"));
            db.target.update("INSERT INTO IDT (V) VALUES (1)");
            assertEquals(
                    Long.valueOf(42),
                    db.target.queryForObject("SELECT ID FROM IDT WHERE V = 1", Long.class));
            db.target.update("INSERT INTO IDE DEFAULT VALUES");
            assertEquals(
                    Long.valueOf(1), db.target.queryForObject("SELECT ID FROM IDE", Long.class));
        }
    }

    @Example
    void maxIdIsReadFromTheServedColumn() {
        Setup s = new Setup();
        s.firstIds = java.util.Arrays.asList(-3L, 12L, 5L);
        s.secondIds = java.util.Arrays.asList(40L);
        s.targetStorage = Storage.SEQUENCE;
        s.targetNext = 1L;
        s.increment = 1;
        s.sourceStorage = Storage.NONE;
        try (Databases db = new Databases(s)) {
            assertEquals(
                    Long.valueOf(12), GeneratorPositioner.maxId(HSQLDB, db.target, db.first, "ID"));
            assertNull(
                    GeneratorPositioner.maxId(
                            HSQLDB, db.target, new Table(null, "PUBLIC", "T3"), "ID"));
            assertEquals(Long.valueOf(40), db.run(true).maxId);
        }
    }

    // ------------------------------------------------------------------ databases

    /** A source and a target database for one try, dropped at the end. */
    static final class Databases implements AutoCloseable {
        final Setup setup;
        final SingleConnectionDataSource sourceDs;
        final SingleConnectionDataSource targetDs;
        final JdbcTemplate source;
        final JdbcTemplate target;
        final TransactionTemplate targetTx;
        final MigrationPlan plan;
        final Table first = new Table(null, "PUBLIC", "T1");
        final Table generatorTable =
                new Table(null, "PUBLIC", "G")
                        .addColumn(Column.of("NEXT_VAL", Types.BIGINT, "BIGINT", 19, 0));

        Databases(Setup s) {
            this.setup = s;
            int n = DATABASES.incrementAndGet();
            sourceDs = open("gpsrc" + n);
            targetDs = open("gptgt" + n);
            source = new JdbcTemplate(sourceDs);
            target = new JdbcTemplate(targetDs);
            targetTx = new TransactionTemplate(new DataSourceTransactionManager(targetDs));

            target.execute("CREATE TABLE T1 (ID BIGINT)");
            target.execute("CREATE TABLE T2 (ID BIGINT)");
            target.execute("CREATE TABLE T3 (ID BIGINT)");
            for (long id : s.firstIds) {
                target.update("INSERT INTO T1 VALUES (?)", id);
            }
            for (long id : s.secondIds) {
                target.update("INSERT INTO T2 VALUES (?)", id);
            }
            if (s.targetStorage == Storage.SEQUENCE) {
                target.execute(
                        "CREATE SEQUENCE G AS BIGINT START WITH "
                                + s.targetNext
                                + " INCREMENT BY "
                                + s.increment);
            } else {
                target.execute("CREATE TABLE G (NEXT_VAL BIGINT)");
                if (s.targetNext != null) {
                    target.update("INSERT INTO G VALUES (?)", s.targetNext);
                }
            }
            Table sourceTable = null;
            if (s.sourceStorage == Storage.SEQUENCE) {
                source.execute("CREATE SEQUENCE SRC AS BIGINT START WITH " + s.sourceNext);
            } else if (s.sourceStorage == Storage.TABLE) {
                source.execute("CREATE TABLE SRC (NEXT_VAL BIGINT)");
                source.update("INSERT INTO SRC VALUES (?)", s.sourceNext);
                sourceTable =
                        new Table(null, "PUBLIC", "SRC")
                                .addColumn(Column.of("NEXT_VAL", Types.BIGINT, "BIGINT", 19, 0));
            }
            plan =
                    new MigrationPlan(
                            new SchemaModel(HSQLDB, "HSQL Database Engine", "2", "test"),
                            new SchemaModel(HSQLDB, "HSQL Database Engine", "2", "test"));
            GeneratorTarget g =
                    new GeneratorTarget(
                            "G",
                            s.targetStorage,
                            s.targetStorage == Storage.TABLE ? generatorTable : null,
                            s.sourceStorage == Storage.NONE ? null : "SRC",
                            s.sourceStorage,
                            sourceTable,
                            s.catalogAllocation,
                            "test");
            g.addServed(new GeneratorTarget.Served(first, "ID"));
            g.addServed(new GeneratorTarget.Served(new Table(null, "PUBLIC", "T2"), "ID"));
            plan.generators().add(g);
        }

        private static SingleConnectionDataSource open(String name) {
            SingleConnectionDataSource ds =
                    new SingleConnectionDataSource(
                            "jdbc:hsqldb:mem:" + name + ";shutdown=true", "SA", "", true);
            ds.setAutoCommit(true);
            return ds;
        }

        GeneratorPositioner.Result run(boolean apply) {
            List<GeneratorPositioner.Result> results =
                    GeneratorPositioner.run(plan, source, target, targetTx, apply);
            assertEquals(1, results.size());
            GeneratorPositioner.Result r = results.get(0);
            assertEquals("G", r.name);
            assertEquals(
                    setup.sourceStorage == Storage.NONE ? "NONE" : setup.sourceStorage + " SRC",
                    r.sourceStorage);
            assertEquals(List.of("T1.ID", "T2.ID"), r.served);
            return r;
        }

        Long targetNextOrNull() {
            if (setup.targetStorage == Storage.SEQUENCE) {
                return Long.parseLong(
                        target.queryForObject(
                                        "SELECT NEXT_VALUE FROM INFORMATION_SCHEMA.SEQUENCES"
                                                + " WHERE SEQUENCE_NAME = 'G'",
                                        String.class)
                                .trim());
            }
            List<Long> rows = target.queryForList("SELECT NEXT_VAL FROM G", Long.class);
            assertTrue(rows.toString(), rows.size() <= 1);
            return rows.isEmpty() ? null : rows.get(0);
        }

        long targetNext() {
            Long v = targetNextOrNull();
            assertNotNull(setup.toString(), v);
            return v;
        }

        /** The value Hibernate takes next: from the sequence, or the table's row. */
        long draw() {
            if (setup.targetStorage == Storage.SEQUENCE) {
                return target.queryForObject(
                        "SELECT NEXT VALUE FOR G FROM (VALUES (0))", Long.class);
            }
            return target.queryForObject("SELECT NEXT_VAL FROM G", Long.class);
        }

        @Override
        public void close() {
            target.execute("SHUTDOWN");
            source.execute("SHUTDOWN");
            targetDs.destroy();
            sourceDs.destroy();
        }
    }
}
