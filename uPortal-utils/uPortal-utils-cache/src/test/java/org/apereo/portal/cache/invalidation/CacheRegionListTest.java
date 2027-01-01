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
package org.apereo.portal.cache.invalidation;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

public class CacheRegionListTest {

    private static CacheRegionList list(String... lines) throws IOException {
        return CacheRegionList.read(
                new ByteArrayInputStream(
                        String.join("\n", lines).getBytes(StandardCharsets.ISO_8859_1)));
    }

    private static Map<String, CacheRegion> regions(CacheRegionList list) {
        return list
                .toRegions((region, key, value) -> {}, (key, value) -> Collections.emptySet())
                .stream()
                .collect(Collectors.toMap(CacheRegion::getName, Function.identity()));
    }

    @Test
    public void readsEachSetting() throws Exception {
        final CacheRegionList list =
                list(
                        "# comment",
                        "plain = size=10",
                        "full=size=20, ttl=30,tti=40 , cluster=invalidate, tagged=person  portlet,"
                                + " report-when-full, entry-ttl",
                        "times = size=unlimited, cluster=copy, forward-only, keep-on-clear-all");
        final Map<String, CacheRegion> regions = regions(list);

        final CacheRegion plain = regions.get("plain");
        assertEquals(10, plain.getMaximumSize());
        assertNull(plain.getTimeToLive());
        assertNull(plain.getTimeToIdle());
        assertEquals(ReplicationMode.LOCAL, plain.getReplication());
        assertNull(plain.getTagger());
        assertNull(plain.getEvictionListener());
        assertFalse(plain.hasPerEntryExpiry());

        final CacheRegion full = regions.get("full");
        assertEquals(Duration.ofSeconds(30), full.getTimeToLive());
        assertEquals(Duration.ofSeconds(40), full.getTimeToIdle());
        assertEquals(ReplicationMode.INVALIDATE, full.getReplication());
        assertNotNull(full.getTagger());
        assertEquals(new HashSet<>(Arrays.asList("person", "portlet")), full.getTagTypes());
        assertNotNull(full.getEvictionListener());
        assertTrue(full.hasPerEntryExpiry());

        final CacheRegion times = regions.get("times");
        assertEquals(CacheRegion.UNBOUNDED, times.getMaximumSize());
        assertEquals(ReplicationMode.COPY, times.getReplication());
        assertTrue(times.isForwardOnly());
        assertEquals(Collections.singleton("times"), list.getKeptOnClearAll());
        assertEquals(new HashSet<>(Arrays.asList("plain", "full", "times")), list.getNames());
    }

    @Test
    public void aSiteChangesOneSettingAndKeepsTheOthers() throws Exception {
        final CacheRegionList list =
                list("groups = size=10, ttl=30, cluster=invalidate, tagged=person");
        final CacheRegion groups =
                regions(list.with(Collections.singletonMap("groups", "size=5000"))).get("groups");
        assertEquals(5000, groups.getMaximumSize());
        assertEquals(Duration.ofSeconds(30), groups.getTimeToLive());
        assertEquals(ReplicationMode.INVALIDATE, groups.getReplication());
        assertEquals(Collections.singleton("person"), groups.getTagTypes());

        assertNull(
                regions(list.with(Collections.singletonMap("groups", "ttl=none")))
                        .get("groups")
                        .getTimeToLive());
        assertEquals(
                10, regions(list).get("groups").getMaximumSize(), "the list itself is unchanged");
    }

    @Test
    public void aSiteAddsACache() throws Exception {
        final CacheRegionList list =
                list("groups = size=10").with(Collections.singletonMap("own", "size=7, ttl=60"));
        assertEquals(7, regions(list).get("own").getMaximumSize());
    }

    @Test
    public void aMistakeIsAnErrorThatNamesTheCache() throws Exception {
        final CacheRegionList list = list("groups = size=10");
        for (String[] mistake :
                new String[][] {
                    {"maxElements=5", "maxElements=5"},
                    {"tag", "'tag'"},
                    {"cluster=removals, tagged", "tagged=username"},
                    {"report-when-full=true", "report-when-full=true"},
                    {"size", "'size'"},
                    {"", "''"},
                    {"size=5,", "''"},
                    {"size=0", "unlimited"},
                    {"size=-1", "size=-1"},
                    {"size=many", "size=many"},
                    {"ttl=0", "none"},
                    {"ttl=5m", "ttl=5m"},
                    {"size=5, size=6", "twice"},
                    {"cluster=INVALIDATE", "invalidate"},
                    {"cluster=copy, entry-ttl", "copy"},
                    {"forward-only, ttl=5", "forward-only"}
                }) {
            try {
                list.with(Collections.singletonMap("groups", mistake[0]));
                fail(mistake[0]);
            } catch (IllegalArgumentException expected) {
                final String message = expected.getMessage();
                assertTrue(message.contains("groups"), message);
                assertTrue(message.contains(mistake[1]), message);
            }
        }
    }

    @Test
    public void aCacheWithoutASizeIsAnError() throws Exception {
        try {
            list("groups = size=10").with(Collections.singletonMap("own", "ttl=60"));
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("own has no size"));
        }
    }

    @Test
    public void aCacheListedTwiceIsAnError() throws Exception {
        try {
            list("groups = size=10", "groups = size=20");
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("groups"));
        }
    }
}
