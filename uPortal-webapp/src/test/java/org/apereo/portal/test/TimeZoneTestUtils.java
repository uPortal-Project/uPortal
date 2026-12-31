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
package org.apereo.portal.test;

import java.util.TimeZone;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;

/**
 * Utility for setting the TZ during a unit test. {@link #beforeTest()} should be called in a {@link
 * BeforeAll} method and {@link #afterTest()} should be called in a {@link AfterAll} block
 */
public final class TimeZoneTestUtils {
    private final TimeZone testTimeZone;

    private TimeZone defaultTimeZone;
    private String defaultUserTimezone;

    public TimeZoneTestUtils() {
        this(TimeZone.getTimeZone("UTC"));
    }

    public TimeZoneTestUtils(TimeZone testTimeZone) {
        this.testTimeZone = testTimeZone;
    }

    public void beforeTest() {
        defaultTimeZone = TimeZone.getDefault();
        defaultUserTimezone = System.getProperty("user.timezone");

        TimeZone.setDefault(testTimeZone);
        System.setProperty("user.timezone", testTimeZone.getID());
    }

    public void afterTest() {
        if (defaultTimeZone != null) {
            TimeZone.setDefault(defaultTimeZone);
        }
        if (defaultUserTimezone != null) {
            System.setProperty("user.timezone", defaultUserTimezone);
        }
    }
}
