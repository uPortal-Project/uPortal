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
import jakarta.persistence.Embeddable;

/**
 * The running sum of the squared distances from the mean. It is updated with Welford's method,
 * which needs no earlier value.
 */
@Embeddable
class SecondMoment extends FirstMoment {
    @Column(name = "CM_2MMNT_M2")
    private double m2 = Double.NaN;

    @Override
    void add(double d) {
        if (getN() == 0) {
            m2 = 0;
        }
        super.add(d);
        m2 += (getN() - 1.0) * getDev() * getNDev();
    }

    double getSumOfSquaredDistances() {
        return m2;
    }

    /** NaN without values, and 0 with one. */
    double getVariance(boolean ofSample) {
        if (getN() == 0) {
            return Double.NaN;
        }
        if (getN() == 1) {
            return 0;
        }
        return m2 / (ofSample ? getN() - 1.0 : getN());
    }
}
