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

import com.github.benmanes.caffeine.cache.Policy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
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

    /**
     * The portlet output caches: an entry with its own time to live keeps to it, read or not, and
     * the others keep to the region's time to idle, but never beyond its time to live.
     */
    @Test
    public void entriesWithoutTheirOwnTimeToLiveKeepToTheRegionsTimes() {
        final AtomicLong nanos = new AtomicLong();
        final InvalidatingCache cache =
                new InvalidatingCacheManager(
                                Collections.singletonList(
                                        CacheRegion.named("output")
                                                .timeToLive(Duration.ofSeconds(100))
                                                .timeToIdle(Duration.ofSeconds(60))
                                                .perEntryExpiry()
                                                .build()),
                                null,
                                Collections.emptySet(),
                                Runnable::run,
                                nanos::get)
                        .getCache("output");
        cache.put("own", "value", Duration.ofSeconds(80));
        cache.put("read", "value");
        cache.put("idle", "value");
        cache.putIfAbsent("absent", "value");
        cache.get("loaded", () -> "value");

        nanos.set(Duration.ofSeconds(50).toNanos());
        assertNotNull(cache.get("own"));
        assertNotNull(cache.get("read"));
        nanos.set(Duration.ofSeconds(70).toNanos());
        assertNotNull(cache.get("own"), "within its own time to live");
        assertNotNull(cache.get("read"), "read 20 seconds ago");
        for (String idle : Arrays.asList("idle", "absent", "loaded")) {
            assertNull(cache.get(idle), idle);
        }
        nanos.set(Duration.ofSeconds(81).toNanos());
        assertNull(cache.get("own"), "a read does not extend its own time to live");
        nanos.set(Duration.ofSeconds(99).toNanos());
        assertNotNull(cache.get("read"));
        nanos.set(Duration.ofSeconds(101).toNanos());
        assertNull(cache.get("read"), "a read does not extend the time to live");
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

        assertEquals(3, evicted.size(), evicted.toString());
        assertTrue(evicted.stream().allMatch(e -> e.startsWith("small k")), evicted.toString());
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
    public void aNullKeyIsNeverCached() {
        final InvalidatingCache cache =
                manager(CacheRegion.named("n").perEntryExpiry().build()).getCache("n");
        cache.put(null, "value");
        cache.put(null, "value", Duration.ofSeconds(1));
        assertNull(cache.putIfAbsent(null, "value"));
        assertNull(cache.get(null));
        assertNull(cache.get(null, String.class));
        assertEquals("loaded", cache.get(null, () -> "loaded"));
        cache.evict(null);
        assertFalse(cache.evictIfPresent(null));
        assertEquals(0, cache.getNativeCache().estimatedSize());
    }

    @Test
    public void aRegionCanBeAddedLater() {
        final InvalidatingCacheManager manager = manager(CacheRegion.named("listed").build());
        final InvalidatingCache listed = manager.getCache("listed");
        assertSame(listed, manager.addIfAbsent(CacheRegion.named("listed").build()));
        final InvalidatingCache added =
                manager.addIfAbsent(CacheRegion.named("added").maximumSize(7).build());
        assertSame(added, manager.getCache("added"));
        assertEquals(7, added.getRegion().getMaximumSize());
        assertEquals(Arrays.asList("added", "listed"), new ArrayList<>(manager.getCacheNames()));
    }

    @Test
    public void cleanUpDropsTheExpiredEntriesOfACacheNobodyUses() {
        final AtomicLong nanos = new AtomicLong();
        final InvalidatingCacheManager manager =
                new InvalidatingCacheManager(
                        Collections.singletonList(
                                CacheRegion.named("unused")
                                        .timeToLive(Duration.ofSeconds(10))
                                        .build()),
                        null,
                        Collections.emptySet(),
                        Runnable::run,
                        nanos::get);
        manager.getCache("unused").put("k", "v");
        nanos.set(Duration.ofMinutes(1).toNanos());
        assertEquals(1, manager.getStatistics("unused").getSize());
        manager.cleanUp();
        assertEquals(0, manager.getStatistics("unused").getSize());
    }

    @Test
    public void theEntriesOfAForwardOnlyRegionCanNotExpire() {
        try {
            CacheRegion.named("times").forwardOnly().timeToLive(Duration.ofSeconds(1)).build();
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("times"));
        }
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
