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
package org.apereo.portal.url;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.Test;

public class ReplacedSessionIdsTest {

    private Instant now = Instant.parse("2026-12-05T12:00:00Z");

    private final ReplacedSessionIds ids =
            new ReplacedSessionIds(
                    ReplacedSessionIds.DEFAULT_WINDOW,
                    new Clock() {
                        @Override
                        public ZoneOffset getZone() {
                            return ZoneOffset.UTC;
                        }

                        @Override
                        public Clock withZone(ZoneId zone) {
                            return this;
                        }

                        @Override
                        public Instant instant() {
                            return now;
                        }
                    });

    @Test
    public void containsAnIdUntilTheWindowIsOver() {
        ids.add("A");
        assertTrue(ids.contains("A"));
        assertFalse(ids.contains("B"));

        now = now.plus(ReplacedSessionIds.DEFAULT_WINDOW);
        assertTrue(ids.contains("A"));

        now = now.plusMillis(1);
        assertFalse(ids.contains("A"));
    }

    @Test
    public void addingForgetsTheIdsWhoseWindowIsOver() {
        ids.add("A");
        now = now.plus(ReplacedSessionIds.DEFAULT_WINDOW).plusMillis(1);
        ids.add("B");

        assertFalse(ids.contains("A"));
        assertTrue(ids.contains("B"));
    }

    @Test
    public void keepsAtMostTheCapWithTheNewestIds() {
        for (int i = 0; i <= ReplacedSessionIds.MAX_IDS; i++) {
            ids.add("ID" + i);
        }

        assertEquals(ReplacedSessionIds.MAX_IDS, ids.size());
        assertFalse(ids.contains("ID0"));
        assertTrue(ids.contains("ID1"));
        assertTrue(ids.contains("ID" + ReplacedSessionIds.MAX_IDS));
    }

    @Test
    public void takesAnotherWindow() {
        final ReplacedSessionIds longer = new ReplacedSessionIds(Duration.ofSeconds(30));
        assertEquals(Duration.ofSeconds(30), longer.getWindow());
        assertEquals(Duration.ofSeconds(10), new ReplacedSessionIds().getWindow());
    }

    @Test(expected = IllegalArgumentException.class)
    public void refusesANegativeWindow() {
        new ReplacedSessionIds(Duration.ofSeconds(-1));
    }

    @Test
    public void keepsNothingWithAWindowOfZero() {
        final ReplacedSessionIds off =
                new ReplacedSessionIds(Duration.ZERO, Clock.fixed(now, ZoneOffset.UTC));
        off.add("A");
        assertFalse(off.contains("A"));
        assertEquals(0, off.size());
    }
}
