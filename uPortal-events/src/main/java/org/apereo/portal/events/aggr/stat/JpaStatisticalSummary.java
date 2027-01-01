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

import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import org.apereo.portal.events.aggr.TimedAggregationStatistics;

/** Semi-Clone of SummaryStatistics of Commons Math 3 that can be persisted in a database */
@Embeddable
public class JpaStatisticalSummary implements TimedAggregationStatistics {

    /** SecondMoment is used to compute the mean and variance */
    @Embedded private SecondMoment secondMoment;

    @Embedded private Sum sum;

    @Embedded private SumOfSquares sumsq;

    @Embedded private Min min;

    @Embedded private Max max;

    @Embedded private SumOfLogs sumLog;

    // ***** ALL FIELDS ARE LAZILY INITIALIZED HERE *****//

    private SecondMoment _getSecondMoment() {
        if (this.secondMoment == null) {
            this.secondMoment = new SecondMoment();
        }
        return this.secondMoment;
    }

    private Sum _getSum() {
        if (this.sum == null) {
            this.sum = new Sum();
        }
        return this.sum;
    }

    private SumOfSquares _getSumsq() {
        if (this.sumsq == null) {
            this.sumsq = new SumOfSquares();
        }
        return this.sumsq;
    }

    private Min _getMin() {
        if (this.min == null) {
            this.min = new Min();
        }
        return this.min;
    }

    private Max _getMax() {
        if (this.max == null) {
            this.max = new Max();
        }
        return this.max;
    }

    private SumOfLogs _getSumLog() {
        if (this.sumLog == null) {
            this.sumLog = new SumOfLogs();
        }
        return this.sumLog;
    }

    public void addValue(double value) {
        _getSum().add(value);
        _getSumsq().add(value);
        _getMin().add(value);
        _getMax().add(value);
        _getSumLog().add(value);
        _getSecondMoment().add(value);
    }

    /**
     * Returns the number of available values
     *
     * @return The number of available values
     */
    @Override
    public long getN() {
        return _getSum().getN();
    }

    /**
     * Returns the sum of the values that have been added
     *
     * @return The sum or <code>Double.NaN</code> if no values have been added
     */
    @Override
    public double getSum() {
        return _getSum().getValue();
    }

    /**
     * Returns the sum of the squares of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return The sum of squares
     */
    @Override
    public double getSumsq() {
        return _getSumsq().getValue();
    }

    /**
     * Returns the mean of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the mean
     */
    @Override
    public double getMean() {
        return _getSecondMoment().getMean();
    }

    /**
     * Returns the standard deviation of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the standard deviation
     */
    @Override
    public double getStandardDeviation() {
        double stdDev = Double.NaN;
        if (getN() > 0) {
            if (getN() > 1) {
                stdDev = Math.sqrt(getVariance());
            } else {
                stdDev = 0.0;
            }
        }
        return stdDev;
    }

    /**
     * Returns the (sample) variance of the available values.
     *
     * <p>This method returns the bias-corrected sample variance (using {@code n - 1} in the
     * denominator). Use {@link #getPopulationVariance()} for the non-bias-corrected population
     * variance.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the variance
     */
    @Override
    public double getVariance() {
        return _getSecondMoment().getVariance(true);
    }

    /**
     * Returns the <a href="http://en.wikibooks.org/wiki/Statistics/Summary/Variance">population
     * variance</a> of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the population variance
     */
    @Override
    public double getPopulationVariance() {
        return _getSecondMoment().getVariance(false);
    }

    /**
     * Returns the maximum of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the maximum
     */
    @Override
    public double getMax() {
        return _getMax().getValue();
    }

    /**
     * Returns the minimum of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the minimum
     */
    @Override
    public double getMin() {
        return _getMin().getValue();
    }

    /**
     * Returns the geometric mean of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the geometric mean
     */
    @Override
    public double getGeometricMean() {
        final int n = _getSumLog().getN();
        return n > 0 ? Math.exp(_getSumLog().getValue() / n) : Double.NaN;
    }

    /**
     * Returns the sum of the logs of the values that have been added.
     *
     * <p>Double.NaN is returned if no values have been added.
     *
     * @return the sum of logs
     * @since 1.2
     */
    @Override
    public double getSumOfLogs() {
        return _getSumLog().getValue();
    }

    /**
     * Returns a statistic related to the Second Central Moment. Specifically, what is returned is
     * the sum of squared deviations from the sample mean among the values that have been added.
     *
     * <p>Returns <code>Double.NaN</code> if no data values have been added and returns <code>0
     * </code> if there is just one value in the data set.
     *
     * <p>
     *
     * @return second central moment statistic
     * @since 2.0
     */
    @Override
    public double getSecondMoment() {
        return _getSecondMoment().getSumOfSquaredDistances();
    }

    /**
     * Generates a text report displaying summary statistics from values that have been added.
     *
     * @return String with line feeds displaying statistics
     * @since 1.2
     */
    @Override
    public String toString() {
        StringBuilder outBuffer = new StringBuilder();
        outBuffer.append("SummaryStatistics:").append("\n");
        outBuffer.append("n: ").append(getN()).append("\n");
        outBuffer.append("min: ").append(getMin()).append("\n");
        outBuffer.append("max: ").append(getMax()).append("\n");
        outBuffer.append("mean: ").append(getMean()).append("\n");
        outBuffer.append("geometric mean: ").append(getGeometricMean()).append("\n");
        outBuffer.append("variance: ").append(getVariance()).append("\n");
        outBuffer.append("sum of squares: ").append(getSumsq()).append("\n");
        outBuffer.append("standard deviation: ").append(getStandardDeviation()).append("\n");
        outBuffer.append("sum of logs: ").append(getSumOfLogs()).append("\n");
        return outBuffer.toString();
    }
}
