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
package org.apereo.portal.events.aggr.stat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Random;
import java.util.function.DoubleSupplier;
import org.apache.commons.math3.stat.descriptive.SummaryStatistics;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;

/**
 * The statistics of uPortal 5 came from Commons Math 3, and rows in the database go on from them.
 * So each number has to be the one that Commons Math 3 gives.
 */
public class JpaStatisticalSummaryTest {

    private final JpaStatisticalSummary summary = new JpaStatisticalSummary();
    private final SummaryStatistics expected = new SummaryStatistics();

    @Test
    public void withoutValues() {
        assertSame();
    }

    @Test
    public void oneValue() {
        add(42);
    }

    @Test
    public void renderTimes() {
        final Random random = new Random(7);
        for (int i = 0; i < 2_000; i++) {
            add(Math.exp(random.nextGaussian() * 2 + 17));
        }
    }

    @Test
    public void equalValues() {
        for (int i = 0; i < 10; i++) {
            add(3_000_000);
        }
    }

    @Test
    public void zeroAndNegativeValues() {
        add(5);
        add(0);
        add(-3);
        add(7);
    }

    @Test
    public void valuesThatAreNoNumbers() {
        add(Double.NaN);
        add(2);
        add(1);
        add(Double.POSITIVE_INFINITY);
    }

    /** The columns have the values that uPortal 5 stores for 1, 2 and 4. */
    @Test
    public void aStoredRowGoesOnFromItsValues() {
        final Configuration configuration = new Configuration().addAnnotatedClass(Row.class);
        configuration.setProperty("hibernate.connection.url", "jdbc:hsqldb:mem:stats");
        configuration.setProperty("hibernate.connection.username", "sa");
        configuration.setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (SessionFactory sessions = configuration.buildSessionFactory()) {
            sessions.inTransaction(
                    session ->
                            session.createNativeMutationQuery(
                                            "INSERT INTO STATS_ROW (ID, CM_1MMNT_N, CM_1MMNT_M1,"
                                                    + " CM_1MMNT_DEV, CM_1MMNT_NDEV, CM_2MMNT_M2,"
                                                    + " CM_SUM_N, CM_SUM_VALUE, CM_SUMOSQRS_N,"
                                                    + " CM_SUMOSQRS_VALUE, CM_MIN_N, CM_MIN_VALUE,"
                                                    + " CM_MAX_N, CM_MAX_VALUE, CM_SUMOLOGS_N,"
                                                    + " CM_SUMOLOGS_VALUE) VALUES (1, 3, 7E0 / 3,"
                                                    + " 2.5, 2.5E0 / 3, 14E0 / 3, 3, 7, 3, 21, 3, 1,"
                                                    + " 3, 4, 3, LN(8E0))")
                                    .executeUpdate());
            final SummaryStatistics all = new SummaryStatistics();
            for (final double value : new double[] {1, 2, 4, 10}) {
                all.addValue(value);
            }

            final JpaStatisticalSummary stored =
                    sessions.fromSession(session -> session.find(Row.class, 1L).summary);
            stored.addValue(10);

            assertEquals(4, stored.getN());
            assertEquals(all.getMean(), stored.getMean(), 1e-12);
            assertEquals(all.getVariance(), stored.getVariance(), 1e-12);
            assertEquals(all.getSum(), stored.getSum());
            assertEquals(all.getSumsq(), stored.getSumsq());
            assertEquals(all.getMin(), stored.getMin());
            assertEquals(all.getMax(), stored.getMax());
            assertEquals(all.getGeometricMean(), stored.getGeometricMean(), 1e-12);
        }
    }

    @Entity(name = "StatsRow")
    @Table(name = "STATS_ROW")
    static class Row {
        @Id private long id;
        @Embedded private JpaStatisticalSummary summary;
    }

    private void add(double value) {
        summary.addValue(value);
        expected.addValue(value);
        assertSame();
    }

    private void assertSame() {
        assertEquals(expected.getN(), summary.getN());
        assertClose("sum", expected::getSum, summary::getSum);
        assertClose("min", expected::getMin, summary::getMin);
        assertClose("max", expected::getMax, summary::getMax);
        assertClose("mean", expected::getMean, summary::getMean);
        assertClose("variance", expected::getVariance, summary::getVariance);
        assertClose("deviation", expected::getStandardDeviation, summary::getStandardDeviation);
        assertClose("population", expected::getPopulationVariance, summary::getPopulationVariance);
        assertClose("geometric mean", expected::getGeometricMean, summary::getGeometricMean);
        assertClose("logs", expected::getSumOfLogs, summary::getSumOfLogs);
        assertClose("squares", expected::getSumsq, summary::getSumsq);
        assertClose("second moment", expected::getSecondMoment, summary::getSecondMoment);
    }

    /** Only the logarithms may differ, by the rounding of their last digits. */
    private void assertClose(String name, DoubleSupplier expected, DoubleSupplier actual) {
        final double value = expected.getAsDouble();
        final boolean logarithm = name.equals("logs") || name.equals("geometric mean");
        final String message = name + " of " + summary;
        if (logarithm && Double.isFinite(value) && value != 0) {
            assertEquals(value, actual.getAsDouble(), Math.abs(value) * 1e-12, message);
        } else {
            assertEquals(value, actual.getAsDouble(), message);
        }
    }
}
