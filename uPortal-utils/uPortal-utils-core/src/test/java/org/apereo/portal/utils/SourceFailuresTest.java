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
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import org.junit.jupiter.api.Test;

public class SourceFailuresTest {

    @Test
    public void aNoteGoesToEveryOpenRecorder() {
        try (SourceFailures.Recorder outer = SourceFailures.record()) {
            SourceFailures.add("ldap", new IllegalStateException("refused"));
            try (SourceFailures.Recorder inner = SourceFailures.record()) {
                assertTrue(inner.isEmpty());
                SourceFailures.repeat(Collections.singleton("Grouper"));
                assertEquals(Collections.singleton("Grouper"), inner.getSources());
            }
            assertEquals(new LinkedHashSet<>(Arrays.asList("ldap", "Grouper")), outer.getSources());
        }
    }

    /** The server uses its threads again for other requests. */
    @Test
    public void aNoteDoesNotStayOnTheThread() {
        assertThrows(
                IllegalArgumentException.class,
                () -> {
                    try (SourceFailures.Recorder failures = SourceFailures.record()) {
                        SourceFailures.add("ldap", new IllegalStateException("refused"));
                        throw new IllegalArgumentException("The request fails");
                    }
                });
        SourceFailures.add("ldap", new IllegalStateException("Nobody asks for this one"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertTrue(failures.isEmpty());
        }
    }

    @Test
    public void warnsOnceAMinuteForEachSource() {
        assertTrue(SourceFailures.mayWarn("a", 1_000));
        assertFalse(SourceFailures.mayWarn("a", 60_999));
        assertTrue(SourceFailures.mayWarn("b", 2_000));
        assertTrue(SourceFailures.mayWarn("a", 61_000));
        assertFalse(SourceFailures.mayWarn("a", 61_001));
    }
}
