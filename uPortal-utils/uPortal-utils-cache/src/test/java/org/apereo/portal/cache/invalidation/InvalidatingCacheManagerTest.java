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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.github.benmanes.caffeine.cache.Policy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import org.springframework.cache.Cache;

/** How a region's settings map onto its Caffeine cache, on a single server. */
public class InvalidatingCacheManagerTest {

    private static InvalidatingCacheManager manager(CacheRegion... regions) {
        return new InvalidatingCacheManager(
                Arrays.asList(regions), null, Collections.emptySet(), Runnable::run);
    }

    @Test
    public void aRegionKeepsBothItsTimeToLiveAndItsTimeToIdle() {
        final InvalidatingCacheManager manager =
                manager(
                        CacheRegion.named("both")
                                .timeToLive(Duration.ofMinutes(10))
                                .timeToIdle(Duration.ofMinutes(2))
                                .build());
        final Policy<Object, Object> policy = manager.getCache("both").getNativeCache().policy();
        assertEquals(Duration.ofMinutes(10), policy.expireAfterWrite().get().getExpiresAfter());
        assertEquals(Duration.ofMinutes(2), policy.expireAfterAccess().get().getExpiresAfter());
    }

    @Test
    public void anEntryCanCarryItsOwnTimeToLive() {
        final InvalidatingCacheManager manager =
                manager(
                        CacheRegion.named("output")
                                .timeToLive(Duration.ofMinutes(5))
                                .perEntryExpiry()
                                .build());
        final InvalidatingCache cache = manager.getCache("output");
        cache.put("own", "value", Duration.ofSeconds(30));
        cache.put("region", "value");

        final Policy.VarExpiration<Object, Object> expiry =
                cache.getNativeCache().policy().expireVariably().get();
        assertTrue(expiry.getExpiresAfter("own").get().compareTo(Duration.ofSeconds(30)) <= 0);
        assertTrue(expiry.getExpiresAfter("own").get().compareTo(Duration.ofSeconds(29)) > 0);
        assertTrue(expiry.getExpiresAfter("region").get().compareTo(Duration.ofMinutes(4)) > 0);
        assertEquals("value", cache.get("own").get());
    }

    @Test
    public void aPerEntryTimeToLiveNeedsARegionThatAllowsIt() {
        final InvalidatingCache cache =
                manager(CacheRegion.named("plain").build()).getCache("plain");
        try {
            cache.put("k", "v", Duration.ofSeconds(1));
            fail();
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("plain"));
        }
    }

    @Test
    public void anEvictionForSizeIsReported() {
        final List<String> evicted = new ArrayList<>();
        final InvalidatingCacheManager manager =
                manager(
                        CacheRegion.named("small")
                                .maximumSize(2)
                                .onEviction((region, key, value) -> evicted.add(region + " " + key))
                                .build());
        final InvalidatingCache cache = manager.getCache("small");
        for (int i = 0; i < 5; i++) {
            cache.put("k" + i, i);
        }
        cache.evict("k4");
        cache.getNativeCache().cleanUp();

        assertEquals(evicted.toString(), 3, evicted.size());
        assertTrue(evicted.toString(), evicted.stream().allMatch(e -> e.startsWith("small k")));
    }

    @Test
    public void statisticsCountHitsMissesAndEvictions() {
        final InvalidatingCacheManager manager =
                manager(CacheRegion.named("s").maximumSize(1).build());
        final InvalidatingCache cache = manager.getCache("s");
        cache.put("a", 1);
        cache.get("a");
        cache.get("b");
        cache.put("b", 2);
        cache.getNativeCache().cleanUp();

        final CacheStatistics statistics = manager.getStatistics("s");
        assertEquals(1, statistics.getHits());
        assertEquals(1, statistics.getMisses());
        assertEquals(1, statistics.getEvictions());
        assertEquals(1, statistics.getSize());
        assertNull(manager.getStatistics("unknown"));
    }

    @Test
    public void putIfAbsentWorksOnAReplicatedRegion() {
        final InvalidatingCache cache =
                manager(CacheRegion.named("r").replication(ReplicationMode.REMOVALS).build())
                        .getCache("r");
        assertNull(cache.putIfAbsent("k", "first"));
        final Cache.ValueWrapper present = cache.putIfAbsent("k", "second");
        assertEquals("first", present.get());
    }

    @Test
    public void nullValuesAreCached() {
        final InvalidatingCache cache = manager(CacheRegion.named("n").build()).getCache("n");
        cache.put("k", null);
        final Cache.ValueWrapper value = cache.get("k");
        assertTrue(value != null);
        assertNull(value.get());
        assertNull(cache.get("other", () -> null));
        assertTrue(cache.get("other") != null);
    }

    @Test
    public void anUnknownCacheIsNull() {
        final InvalidatingCacheManager manager = manager(CacheRegion.named("known").build());
        assertNull(manager.getCache("unknown"));
        assertEquals(Collections.singletonList("known"), new ArrayList<>(manager.getCacheNames()));
    }

    @Test
    public void aSizeOfZeroIsRefusedAndUnboundedHasNoLimit() {
        try {
            CacheRegion.named("zero").maximumSize(0);
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("unbounded()"));
        }
        final InvalidatingCache cache =
                manager(CacheRegion.named("all").unbounded().build()).getCache("all");
        for (int i = 0; i < 5000; i++) {
            cache.put(i, i);
        }
        cache.getNativeCache().cleanUp();
        assertEquals(5000, cache.getNativeCache().estimatedSize());
        assertFalse(cache.getNativeCache().policy().eviction().isPresent());
    }

    @Test
    public void aRegionListedTwiceIsRefused() {
        try {
            manager(CacheRegion.named("twice").build(), CacheRegion.named("twice").build());
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("twice"));
        }
    }

    @Test
    public void invalidateSaysWhetherTheRegionHadEntries() {
        final InvalidatingCache cache = manager(CacheRegion.named("i").build()).getCache("i");
        assertFalse(cache.invalidate());
        cache.put("k", "v");
        assertTrue(cache.invalidate());
        assertNull(cache.get("k"));
    }
}
