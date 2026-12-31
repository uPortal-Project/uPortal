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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** A tagged region knows the keys of each tag, whatever way its entries come and go. */
public class TaggedRegionTest {

    private final AtomicLong nanos = new AtomicLong();

    /** The keys are "person/portlet/n", tagged with the person and with the portlet. */
    private static Set<String> tags(Object key) {
        final String[] parts = ((String) key).split("/");
        return new HashSet<>(Arrays.asList(parts[0], parts[1]));
    }

    private InvalidatingCache cache(CacheRegion.Builder region) {
        return new InvalidatingCacheManager(
                        Collections.singletonList(region.build()),
                        null,
                        Collections.emptySet(),
                        Runnable::run,
                        nanos::get)
                .getCache("tagged");
    }

    private static CacheRegion.Builder region() {
        return CacheRegion.named("tagged").taggedBy((key, value) -> tags(key));
    }

    @Test
    public void anEntryIsRemovedByEachOfItsTags() {
        final InvalidatingCache cache = cache(region());
        cache.put("ann/news/1", "v");
        cache.put("ann/mail/2", "v");
        cache.putIfAbsent("bob/news/3", "v");
        cache.get("bob/mail/4", () -> "v");
        cache.put("bob/maps/5", null);

        assertEquals(2, cache.evictTagged("ann"), "ann's two");
        assertEquals(1, cache.evictTagged("news"), "the other one went with ann");
        assertNull(cache.get("bob/news/3"));
        assertNotNull(cache.get("bob/mail/4"));
        assertEquals(2, cache.evictTagged("bob"));
        assertEquals(0, cache.evictTagged("bob"));
        assertEquals(0, cache.countTags());
    }

    @Test
    public void anEntryTaggedByItsValueFollowsItsValue() {
        final InvalidatingCache cache =
                cache(
                        CacheRegion.named("tagged")
                                .taggedBy((key, value) -> Collections.singleton(value)));
        cache.put("k", "old");
        cache.put("k", "new");
        assertEquals(0, cache.evictTagged("old"));
        assertEquals("new", cache.get("k").get());
        assertEquals(1, cache.evictTagged("new"));
    }

    @Test
    public void noTagIsKeptForAnEntryThatIsGone() {
        final InvalidatingCache cache = cache(region().maximumSize(10));
        for (int i = 0; i < 100; i++) {
            cache.put("person" + i + "/news/" + i, i);
        }
        cache.getNativeCache().cleanUp();
        assertEquals(11, cache.countTags(), "ten people and one portlet");
        cache.evict(cache.getNativeCache().asMap().keySet().iterator().next());
        assertEquals(10, cache.countTags(), "nine people and one portlet");
        cache.clear();
        assertEquals(0, cache.countTags());
    }

    /** The put of a key whose old entry has expired must not lose the new entry's tags. */
    @Test
    public void anEntryPutInPlaceOfAnExpiredOneKeepsItsTags() {
        final InvalidatingCache cache = cache(region().timeToLive(Duration.ofSeconds(10)));
        cache.put("ann/news/1", "old");
        cache.putIfAbsent("ann/news/2", "old");
        cache.get("ann/news/3", () -> "old");
        nanos.set(Duration.ofSeconds(60).toNanos());
        cache.put("ann/news/1", "new");
        cache.putIfAbsent("ann/news/2", "new");
        cache.get("ann/news/3", () -> "new");

        assertEquals(3, cache.evictTagged("ann"));
        assertEquals(0, cache.countTags());
    }

    /**
     * Threads put, remove, clear and purge the same few keys. Afterwards the index has exactly the
     * entries that are left.
     */
    @Test
    public void theTagsAreRightAfterConcurrentChanges() throws Exception {
        final InvalidatingCache cache = cache(region().maximumSize(20));
        final ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            final List<Future<?>> done = new ArrayList<>();
            for (int thread = 0; thread < 4; thread++) {
                final int seed = thread;
                done.add(
                        pool.submit(
                                () -> {
                                    for (int i = 0; i < 50_000; i++) {
                                        final int n = (i * 31 + seed * 17) % 40;
                                        final String key = "person" + n % 5 + "/news/" + n;
                                        switch ((i + seed) % 7) {
                                            case 0:
                                                cache.evict(key);
                                                break;
                                            case 1:
                                                cache.putIfAbsent(key, i);
                                                break;
                                            case 2:
                                                cache.get(key, () -> "loaded");
                                                break;
                                            case 3:
                                                if (i % 50 == 0) {
                                                    cache.clear();
                                                } else {
                                                    cache.evictTagged("person" + n % 5);
                                                }
                                                break;
                                            default:
                                                cache.put(key, i);
                                                break;
                                        }
                                    }
                                }));
            }
            for (Future<?> future : done) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        cache.put("person0/news/0", "last");
        cache.getNativeCache().cleanUp();
        final int left = cache.getNativeCache().asMap().size();
        assertTrue(left > 0);
        assertEquals(left, cache.evictTagged("news"), "every entry is in the index");
        assertEquals(0, cache.countTags(), "and nothing else is");
    }
}
