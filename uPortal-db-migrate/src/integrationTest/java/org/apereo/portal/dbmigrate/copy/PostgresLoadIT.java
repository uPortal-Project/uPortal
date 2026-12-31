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

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.dbmigrate.DbMigrate;
import org.apereo.portal.dbmigrate.ToolRun;
import org.apereo.portal.dbmigrate.it.DbServer;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.apereo.portal.dbmigrate.it.TestDatabase;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.Planner;
import org.apereo.portal.dbmigrate.plan.SchemaProfile;
import org.apereo.portal.dbmigrate.rules.RuleSet;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What PostgreSQL leaves out together with the foreign key checks, and what COPY can't load. */
public class PostgresLoadIT {

    private TestDatabase db;
    private SingleConnectionDataSource connection;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;

    @BeforeEach
    public void setUp() throws Exception {
        Assumptions.assumeTrue(DbServer.isEnabled(Kind.POSTGRES));
        db = DbServer.shared(Kind.POSTGRES).create("pload");
        connection = new SingleConnectionDataSource(db.connect(), true);
        jdbc = new JdbcTemplate(connection);
        tx = new TransactionTemplate(new JdbcTransactionManager(connection));
        db.execute(
                "CREATE TABLE up_a (id bigint PRIMARY KEY, x integer, y integer, UNIQUE (x, y))",
                "INSERT INTO up_a VALUES (1, 1, 1), (2, 2, 2)");
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (db != null) {
            connection.destroy();
            db.close();
        }
    }

    private MigrationPlan plan() throws Exception {
        SchemaModel schema = SchemaReader.read(connection, null);
        MigrationPlan plan =
                new Planner(
                                SchemaProfile.load("5.17"),
                                SchemaProfile.load("5.17"),
                                RuleSet.empty(),
                                List.of())
                        .plan(schema, schema);
        assertEquals(List.of(), plan.errors());
        return plan;
    }

    private boolean canSkip() throws Exception {
        return PostgresForeignKeys.canSkip(plan(), jdbc, tx);
    }

    private String violations() throws Exception {
        return PostgresForeignKeys.violations(plan(), jdbc).entrySet().stream()
                .map(e -> e.getKey().target().name() + ": " + e.getValue())
                .collect(Collectors.joining("; "));
    }

    @Test
    public void theChecksComeBackAfterTheTransaction() throws Exception {
        db.execute("CREATE TABLE up_b (id bigint PRIMARY KEY, a_id bigint REFERENCES up_a)");
        assertTrue(canSkip(), "foreign keys alone");
        tx.executeWithoutResult(
                status -> {
                    PostgresForeignKeys.skip(jdbc);
                    jdbc.update("INSERT INTO up_b VALUES (1, 99)");
                });
        assertEquals("origin", jdbc.queryForObject("SHOW session_replication_role", String.class));
        assertEquals("up_b: 1 rows violate the foreign key up_b_a_id_fkey", violations());
    }

    @Test
    public void aDeferrableUniqueKeyKeepsTheTriggers() throws Exception {
        db.execute("CREATE TABLE up_b (id bigint, UNIQUE (id) DEFERRABLE)");
        assertFalse(canSkip());
    }

    @Test
    public void aTriggerOnAPartitionKeepsTheTriggers() throws Exception {
        db.execute(
                "CREATE TABLE up_b (id bigint PRIMARY KEY) PARTITION BY RANGE (id)",
                "CREATE TABLE up_b_1 PARTITION OF up_b FOR VALUES FROM (0) TO (10)");
        assertTrue(canSkip());
        db.execute(
                "CREATE FUNCTION my_f() RETURNS trigger LANGUAGE plpgsql AS"
                        + " $$ BEGIN RETURN NEW; END $$",
                "CREATE TRIGGER my_t BEFORE INSERT ON up_b_1 FOR EACH ROW EXECUTE FUNCTION my_f()");
        assertFalse(canSkip());
    }

    @Test
    public void aRuleKeepsTheTableFromCopy() throws Exception {
        PlanTable t = new PlanTable();
        assertTrue(t.copies("up_a"));
        db.execute(
                "CREATE TABLE my_log (id bigint)",
                "CREATE RULE my_r AS ON INSERT TO up_a DO ALSO INSERT INTO my_log VALUES (NEW.id)");
        assertFalse(t.copies("up_a"));
        assertFalse(canSkip());
    }

    private final class PlanTable {
        boolean copies(String table) throws Exception {
            MigrationPlan p = plan();
            return PostgresCopyWriter.supports(
                    p.table(table.toUpperCase(java.util.Locale.ROOT)), p.target().dialect(), jdbc);
        }
    }

    /** Loads rows without the checks, then expects one violated key. */
    private void violates(String key, String... statements) throws Exception {
        tx.executeWithoutResult(
                status -> {
                    PostgresForeignKeys.skip(jdbc);
                    for (String s : statements) {
                        jdbc.execute(s);
                    }
                });
        assertEquals("up_b: 1 rows violate the foreign key " + key, violations());
    }

    @Test
    public void aCompositeKeyIsCheckedAsAWhole() throws Exception {
        db.execute(
                "CREATE TABLE up_b (id bigint PRIMARY KEY, x integer, y integer,"
                        + " CONSTRAINT fk_b FOREIGN KEY (x, y) REFERENCES up_a (x, y))");
        // Both numbers exist in up_a, though not together. A part that is NULL passes
        violates("fk_b", "INSERT INTO up_b VALUES (1, 1, 1), (2, 1, 2), (3, 9, NULL)");
    }

    @Test
    public void aKeyWithMatchFullIsNotNullInPart() throws Exception {
        db.execute(
                "CREATE TABLE up_b (id bigint PRIMARY KEY, x integer, y integer,"
                        + " CONSTRAINT fk_b FOREIGN KEY (x, y) REFERENCES up_a (x, y) MATCH FULL)");
        violates("fk_b", "INSERT INTO up_b VALUES (1, 1, 1), (2, 1, NULL), (3, NULL, NULL)");
    }

    @Test
    public void aSelfReferenceIsChecked() throws Exception {
        db.execute(
                "CREATE TABLE up_b (id bigint PRIMARY KEY, \"Parent\" bigint,"
                        + " CONSTRAINT fk_b FOREIGN KEY (\"Parent\") REFERENCES up_b)");
        violates("fk_b", "INSERT INTO up_b VALUES (1, 2), (2, NULL), (3, 4)");
    }

    @Test
    public void aKeyIntoAnotherSchemaIsCheckedThere() throws Exception {
        db.execute(
                "CREATE SCHEMA other",
                "CREATE TABLE other.up_a (id bigint PRIMARY KEY)",
                "INSERT INTO other.up_a VALUES (7)",
                "CREATE TABLE up_b (id bigint PRIMARY KEY, a_id bigint,"
                        + " CONSTRAINT fk_b FOREIGN KEY (a_id) REFERENCES other.up_a)");
        // 7 is only in other.up_a, and 1 only in public.up_a
        tx.executeWithoutResult(
                status -> {
                    PostgresForeignKeys.skip(jdbc);
                    jdbc.update("INSERT INTO up_b VALUES (1, 7)");
                });
        assertEquals("", violations());
        violates("fk_b", "INSERT INTO up_b VALUES (2, 1)");
    }

    @Test
    public void yearsOutsideFourDigitsArriveToo() throws Exception {
        db.execute(
                "CREATE TABLE up_b (id bigint PRIMARY KEY, d date, t timestamp)",
                "INSERT INTO up_b VALUES (1, '0044-03-15 BC', '0001-01-01 00:00:00'),"
                        + " (2, '12026-12-26', '12026-12-26 01:02:03.000004'), (3, '2026-12-26',"
                        + " NULL)");
        try (TestDatabase t = DbServer.shared(Kind.POSTGRES).create("pload")) {
            t.execute(
                    "CREATE TABLE up_a (id bigint PRIMARY KEY, x integer, y integer)",
                    "CREATE TABLE up_b (id bigint PRIMARY KEY, d date, t timestamp)");
            for (String batch : new String[] {"1", "3"}) {
                ToolRun run =
                        ToolRun.run(
                                db,
                                t,
                                null,
                                "--target-profile",
                                "5.17",
                                "--batch-size",
                                batch,
                                "--clear-target",
                                "--discard-target-changes");
                assertEquals(DbMigrate.OK, run.status, run.toString());
                String rows =
                        "SELECT id || ' ' || d || ' ' || COALESCE(CAST(t AS text), '-')"
                                + " FROM up_b ORDER BY id";
                assertEquals(db.strings(rows), t.strings(rows));
            }
        }
    }
}
