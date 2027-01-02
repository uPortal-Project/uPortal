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
import java.util.Arrays;
import java.util.Random;
import java.util.stream.DoubleStream;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;

/**
 * The statistics of uPortal 5 came from Commons Math 3, and rows in the database go on from them.
 * So each number has to be the one that Commons Math 3 gives. The expected values are recorded from
 * its SummaryStatistics, version 3.6.1, after each value or after the number of values that a row
 * starts with.
 */
public class JpaStatisticalSummaryTest {

    private final JpaStatisticalSummary summary = new JpaStatisticalSummary();

    @Test
    public void withoutValues() {
        assertRow("0 0.0 NaN NaN NaN NaN NaN NaN NaN 0.0 0.0 NaN");
    }

    @Test
    public void oneValue() {
        assertRows(
                """
                1 42.0 42.0 42.0 42.0 0.0 \
                    0.0 0.0 42.00000000000001 3.7376696182833684 1764.0 0.0
                """,
                42);
    }

    @Test
    public void renderTimes() {
        // StrictMath, because Math.exp may differ in its last digit between processors
        final Random random = new Random(7);
        assertRows(
                """
                1 1.3096126251061933E8 1.3096126251061933E8 1.3096126251061933E8 1.3096126251061933E8 0.0 \
                    0.0 0.0 1.3096126251061933E8 18.69041213140997 1.7150852278375348E16 0.0
                2 2.809022499388964E8 1.3096126251061933E8 1.499409874282771E8 1.404511249694482E8 1.8011497897497978E14 \
                    1.3420692194331102E7 9.005748948748989E13 1.401301574098029E8 37.51616448891686 3.96331519893421E16 1.8011497897497978E14
                3 2.945058187253332E8 1.3603568786436826E7 1.499409874282771E8 9.816860624177775E7 5.4534916593549E15 \
                    7.384776001582512E7 3.6356611062366E15 6.4402890395747E7 53.94200721596687 3.9818209073069416E16 1.09069833187098E16
                10 4.568222687670384E9 3612975.1258126637 3.458216390820138E9 4.568222687670385E8 1.1249514624203103E18 \
                    1.0606372906985264E9 1.0124563161782792E18 8.247514555644615E7 182.28007539932725 1.221142901419743E19 1.0124563161782792E19
                100 1.4890500530991226E10 157015.41488032526 3.458216390820138E9 1.4890500530991217E8 1.964653706573475E17 \
                    4.43244143398813E8 1.94500716950774E17 2.341346288199546E7 1696.8821751722558 2.16673417557119E19 1.94500716950774E19
                1000 1.580752194942288E11 49748.35735447793 2.2491013041855957E10 1.5807521949422905E8 6.569198112089623E17 \
                    8.105058983184283E8 6.562628913977533E17 2.5611113639036063E7 17058.53694176898 6.812506664159019E20 6.562628913977533E20
                2000 3.280773304852756E11 17023.398692490577 2.2491013041855957E10 1.640386652426381E8 5.976643836850886E17 \
                    7.730875653411382E8 5.973655514932461E17 2.6504537821583908E7 34185.65302969428 1.2485484703756633E21 1.1947311029864922E21
                """,
                DoubleStream.generate(() -> StrictMath.exp(random.nextGaussian() * 2 + 17))
                        .limit(2_000)
                        .toArray());
    }

    @Test
    public void equalValues() {
        final double[] values = new double[10];
        Arrays.fill(values, 3_000_000);
        assertRows(
                """
                1 3000000.0 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 14.914122846632385 9.0E12 0.0
                2 6000000.0 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 29.82824569326477 1.8E13 0.0
                3 9000000.0 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000075 44.74236853989716 2.7E13 0.0
                4 1.2E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 59.65649138652954 3.6E13 0.0
                5 1.5E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 74.57061423316192 4.5E13 0.0
                6 1.8E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 2999999.9999999967 89.4847370797943 5.4E13 0.0
                7 2.1E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 2999999.9999999967 104.39885992642668 6.3E13 0.0
                8 2.4E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 2999999.9999999967 119.31298277305906 7.2E13 0.0
                9 2.7E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 134.22710561969146 8.1E13 0.0
                10 3.0E7 3000000.0 3000000.0 3000000.0 0.0 \
                    0.0 0.0 3000000.0000000023 149.14122846632384 9.0E13 0.0
                """,
                values);
    }

    @Test
    public void zeroAndNegativeValues() {
        assertRows(
                """
                1 5.0 5.0 5.0 5.0 0.0 \
                    0.0 0.0 4.999999999999999 1.6094379124341003 25.0 0.0
                2 5.0 0.0 5.0 2.5 12.5 \
                    3.5355339059327378 6.25 0.0 -Infinity 25.0 12.5
                3 2.0 -3.0 5.0 0.6666666666666667 16.333333333333332 \
                    4.041451884327381 10.888888888888888 NaN NaN 34.0 32.666666666666664
                4 9.0 -3.0 7.0 2.25 20.916666666666668 \
                    4.573474244670748 15.6875 NaN NaN 83.0 62.75
                """,
                5,
                0,
                -3,
                7);
    }

    @Test
    public void valuesThatAreNoNumbers() {
        assertRows(
                """
                1 NaN NaN NaN NaN 0.0 \
                    0.0 0.0 NaN NaN NaN NaN
                2 NaN 2.0 2.0 NaN NaN \
                    NaN NaN NaN NaN NaN NaN
                3 NaN 1.0 2.0 NaN NaN \
                    NaN NaN NaN NaN NaN NaN
                4 NaN 1.0 Infinity NaN NaN \
                    NaN NaN NaN NaN NaN NaN
                """,
                Double.NaN,
                2,
                1,
                Double.POSITIVE_INFINITY);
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
            final JpaStatisticalSummary stored =
                    sessions.fromSession(session -> session.find(Row.class, 1L).summary);
            stored.addValue(10);

            assertEquals(4, stored.getN());
            assertEquals(4.25, stored.getMean(), 1e-12);
            assertEquals(16.249999999999996, stored.getVariance(), 1e-12);
            assertEquals(17.0, stored.getSum());
            assertEquals(121.0, stored.getSumsq());
            assertEquals(1.0, stored.getMin());
            assertEquals(10.0, stored.getMax());
            assertEquals(2.9906975624424406, stored.getGeometricMean(), 1e-12);
        }
    }

    @Entity(name = "StatsRow")
    @Table(name = "STATS_ROW")
    static class Row {
        @Id private long id;
        @Embedded private JpaStatisticalSummary summary;
    }

    /** Adds the values. Each row has the number of values after which it is checked. */
    private void assertRows(String rows, double... values) {
        int added = 0;
        for (final String row : rows.lines().toList()) {
            final int count = Integer.parseInt(row.substring(0, row.indexOf(' ')));
            while (added < count) {
                summary.addValue(values[added++]);
            }
            assertRow(row);
        }
        assertEquals(values.length, added, "The last row is for all values");
    }

    private void assertRow(String row) {
        final double[] expected =
                Arrays.stream(row.split(" +")).mapToDouble(Double::parseDouble).toArray();
        assertEquals(12, expected.length, row);
        assertEquals((long) expected[0], summary.getN());
        assertClose("sum", expected[1], summary.getSum());
        assertClose("min", expected[2], summary.getMin());
        assertClose("max", expected[3], summary.getMax());
        assertClose("mean", expected[4], summary.getMean());
        assertClose("variance", expected[5], summary.getVariance());
        assertClose("deviation", expected[6], summary.getStandardDeviation());
        assertClose("population", expected[7], summary.getPopulationVariance());
        assertClose("geometric mean", expected[8], summary.getGeometricMean());
        assertClose("logs", expected[9], summary.getSumOfLogs());
        assertClose("squares", expected[10], summary.getSumsq());
        assertClose("second moment", expected[11], summary.getSecondMoment());
    }

    /** Only the logarithms may differ, by the rounding of their last digits. */
    private void assertClose(String name, double expected, double actual) {
        final boolean logarithm = name.equals("logs") || name.equals("geometric mean");
        final String message = name + " of " + summary;
        if (logarithm && Double.isFinite(expected) && expected != 0) {
            assertEquals(expected, actual, Math.abs(expected) * 1e-12, message);
        } else {
            assertEquals(expected, actual, message);
        }
    }
}
