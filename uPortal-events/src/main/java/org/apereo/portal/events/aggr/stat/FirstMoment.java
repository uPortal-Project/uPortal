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

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** The running mean of the values. */
@MappedSuperclass
abstract class FirstMoment {
    @Column(name = "CM_1MMNT_N")
    private long n;

    /** The mean */
    @Column(name = "CM_1MMNT_M1")
    private double m1 = Double.NaN;

    /** How far the last value was from the mean before it */
    @Column(name = "CM_1MMNT_DEV")
    private double dev = Double.NaN;

    /** {@link #dev} divided by the count */
    @Column(name = "CM_1MMNT_NDEV")
    private double nDev = Double.NaN;

    void add(double d) {
        if (n == 0) {
            m1 = 0;
        }
        n++;
        dev = d - m1;
        nDev = dev / n;
        m1 += nDev;
    }

    long getN() {
        return n;
    }

    double getMean() {
        return m1;
    }

    double getDev() {
        return dev;
    }

    double getNDev() {
        return nDev;
    }
}
