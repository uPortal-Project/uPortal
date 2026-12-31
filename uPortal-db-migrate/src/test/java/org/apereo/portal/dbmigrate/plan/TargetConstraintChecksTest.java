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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.SQLSyntaxErrorException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.apereo.portal.dbmigrate.Fixture;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.rules.RuleSet;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.apereo.portal.dbmigrate.schema.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * The plan's length check on an Oracle LONG source column. Oracle refuses SQL functions on LONG
 * (ORA-00932), so the check measures those values row by row. The source here is HSQLDB described
 * as Oracle, with TITLE and CODE declared as LONG, as Oracle sites have more than one LONG column
 * (TOPIC.DESCRP, NEWS_PARAMETER.NEWS_PARAMETER_VALUE). Its JdbcTemplate refuses a function on them
 * the way Oracle does.
 */
public class TargetConstraintChecksTest {

    private static final AtomicInteger RUN = new AtomicInteger();

    /** A SQL function applied to TITLE or CODE, the columns this test declares as LONG. */
    private static final Pattern FUNCTION_ON_LONG =
            Pattern.compile("[A-Z_]+\\(\"(TITLE|CODE)\"\\)", Pattern.CASE_INSENSITIVE);

    private SingleConnectionDataSource source;
    private SingleConnectionDataSource target;

    @BeforeEach
    public void setUp() throws Exception {
        int n = RUN.incrementAndGet();
        source =
                new SingleConnectionDataSource(
                        "jdbc:hsqldb:mem:dbmig_tcc_src_" + n, "SA", "", true);
        target =
                new SingleConnectionDataSource(
                        "jdbc:hsqldb:mem:dbmig_tcc_tgt_" + n, "SA", "", true);
        try (Connection s = source.getConnection();
                Connection t = target.getConnection()) {
            Fixture.createSchema(s, Vendor.HSQLDB);
            Fixture.insertRows(s, Vendor.HSQLDB);
            try (Statement st = s.createStatement()) {
                // CODE is CHAR(8) in the fixture; a LONG isn't padded
                st.execute("ALTER TABLE UP_THING ALTER COLUMN CODE SET DATA TYPE VARCHAR(8)");
                st.execute("UPDATE UP_THING SET CODE = RTRIM(CODE)");
            }
            Fixture.createSchema(t, Vendor.HSQLDB);
            try (Statement st = t.createStatement()) {
                // TITLE values are up to 10 characters long
                st.execute("ALTER TABLE UP_THING ALTER COLUMN TITLE SET DATA TYPE VARCHAR(5)");
                // CODE values are C1 to C20, NULL in every third row
                st.execute("ALTER TABLE UP_THING ALTER COLUMN CODE SET DATA TYPE VARCHAR(2)");
            }
        }
    }

    @AfterEach
    public void tearDown() throws Exception {
        for (SingleConnectionDataSource ds : List.of(source, target)) {
            try (Statement st = ds.getConnection().createStatement()) {
                st.execute("SHUTDOWN");
            }
            ds.destroy();
        }
    }

    @Test
    public void oracleLongColumnsAreMeasuredRowByRow() {
        SchemaModel oracle = asOracleWithLongColumns(SchemaReader.read(source, null));
        SchemaProfile profile = SchemaProfile.load("5.17");
        RuleSet rules = RuleSet.parse(Fixture.RULES, "fixture");
        profile.generators().addRules(rules);
        MigrationPlan plan =
                new Planner(profile, profile, rules, Collections.emptyList())
                        .plan(oracle, SchemaReader.read(target, null));

        TargetConstraintChecks.check(plan, new OracleLongRules(source));

        assertEquals(
                List.of(
                        "Target column UP_THING.CODE holds 2 characters, but 8 source rows of"
                                + " UP_THING.CODE are longer",
                        "Target column UP_THING.TITLE holds 5 characters, but 19 source rows of"
                                + " UP_THING.TITLE are longer"),
                plan.errors());
    }

    /**
     * Oracle's 5.17 schema has numbers for the booleans, and a script can store any digit there.
     */
    @Test
    public void aNumberOtherThanZeroAndOneIsNoBoolean() throws Exception {
        try (Statement st = source.getConnection().createStatement()) {
            st.execute("ALTER TABLE UP_THING_TYPE DROP COLUMN ENABLED");
            st.execute("ALTER TABLE UP_THING_TYPE ADD COLUMN ENABLED INTEGER DEFAULT 1 NOT NULL");
        }
        try (Statement st = target.getConnection().createStatement()) {
            st.execute("ALTER TABLE UP_THING ALTER COLUMN TITLE SET DATA TYPE VARCHAR(200)");
            st.execute("ALTER TABLE UP_THING ALTER COLUMN CODE SET DATA TYPE VARCHAR(8)");
        }
        assertEquals(List.of(), check().errors());

        try (Statement st = source.getConnection().createStatement()) {
            st.execute("UPDATE UP_THING_TYPE SET ENABLED = 0");
            st.execute(
                    "UPDATE UP_THING_TYPE SET ENABLED = 2 WHERE TYPE_ID ="
                            + " (SELECT MIN(TYPE_ID) FROM UP_THING_TYPE)");
        }
        assertEquals(
                List.of(
                        "Target column UP_THING_TYPE.ENABLED is a boolean, but 1 source rows of"
                                + " UP_THING_TYPE.ENABLED are neither 0 nor 1"),
                check().errors());
    }

    private MigrationPlan check() {
        SchemaProfile profile = SchemaProfile.load("5.17");
        RuleSet rules = RuleSet.parse(Fixture.RULES, "fixture");
        profile.generators().addRules(rules);
        MigrationPlan plan =
                new Planner(profile, profile, rules, Collections.emptyList())
                        .plan(SchemaReader.read(source, null), SchemaReader.read(target, null));
        TargetConstraintChecks.check(plan, new JdbcTemplate(source));
        return plan;
    }

    /** The same tables under an Oracle dialect, with UP_THING.TITLE and CODE as LONG columns. */
    private static SchemaModel asOracleWithLongColumns(SchemaModel hsqldb) {
        Dialect d = hsqldb.dialect();
        SchemaModel oracle =
                new SchemaModel(
                        Dialect.forVendor(Vendor.ORACLE, d.catalog(), d.schema()),
                        "Oracle",
                        "23",
                        "Oracle JDBC driver");
        for (Table t : hsqldb.tables()) {
            Table copy = new Table(t.catalog(), t.schema(), t.name());
            for (Column c : t.columns()) {
                boolean asLong =
                        "UP_THING".equals(t.name())
                                && ("TITLE".equals(c.name()) || "CODE".equals(c.name()));
                copy.addColumn(
                        asLong
                                ? new Column(
                                        c.name(),
                                        Types.LONGVARCHAR,
                                        "LONG",
                                        Integer.MAX_VALUE,
                                        null,
                                        c.nullable(),
                                        c.hasDefault(),
                                        c.autoIncrement(),
                                        c.position())
                                : c);
            }
            copy.primaryKey(t.primaryKey());
            for (ForeignKey fk : t.foreignKeys()) {
                copy.addForeignKey(fk);
            }
            for (List<String> uk : t.uniqueKeys()) {
                copy.addUniqueKey(uk);
            }
            oracle.addTable(copy);
        }
        for (String s : hsqldb.sequences()) {
            oracle.addSequence(s);
        }
        return oracle;
    }

    /** Refuses a SQL function on the LONG column with Oracle's error. */
    private static final class OracleLongRules extends JdbcTemplate {
        OracleLongRules(SingleConnectionDataSource dataSource) {
            super(dataSource);
        }

        private static void refuseFunctionOnLong(String sql) {
            if (FUNCTION_ON_LONG.matcher(sql).find()) {
                throw new UncategorizedSQLException(
                        "Oracle",
                        sql,
                        new SQLSyntaxErrorException(
                                "ORA-00932: inconsistent datatypes: expected CHAR got LONG"));
            }
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType) {
            refuseFunctionOnLong(sql);
            return super.queryForObject(sql, requiredType);
        }

        @Override
        public void query(String sql, RowCallbackHandler rch) {
            refuseFunctionOnLong(sql);
            super.query(sql, rch);
        }
    }
}
