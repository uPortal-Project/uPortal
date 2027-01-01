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
package org.apereo.portal.utils.cache;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.InvalidationChannel;
import org.apereo.portal.cache.invalidation.InvalidationTransport;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.junit.jupiter.api.Test;

/** The logout purge: a person's entries go from every tagged cache, by their key or value. */
public class RegionTaggedCacheEntryPurgerTest {

    private static final CacheEntryTag STUDENT = new SimpleCacheEntryTag<>("username", "student");
    private static final CacheEntryTag STAFF = new SimpleCacheEntryTag<>("username", "staff");

    private static CacheRegion tagged(String name) {
        return CacheRegion.named(name)
                .maximumSize(10)
                .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                .build();
    }

    @Test
    public void removesTheEntriesWithTheTagFromEveryTaggedCache() {
        final InvalidatingCacheManager cacheManager =
                new InvalidatingCacheManager(
                        Arrays.asList(
                                tagged("byKey"),
                                tagged("byValue"),
                                CacheRegion.named("untagged").maximumSize(10).build()),
                        null);
        final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
        purger.setCacheManager(cacheManager);
        final InvalidatingCache byKey = cacheManager.getCache("byKey");
        final InvalidatingCache byValue = cacheManager.getCache("byValue");
        final InvalidatingCache untagged = cacheManager.getCache("untagged");
        final Tagged student = new Tagged(STUDENT);
        final Tagged staff = new Tagged(STAFF);
        byKey.put(student, "layout");
        byKey.put(staff, "layout");
        byValue.put("student-1", student);
        byValue.put("staff-1", staff);
        untagged.put("student-1", student);

        assertEquals(2, purger.purgeCacheEntries(STUDENT));

        assertNull(byKey.get(student));
        assertNotNull(byKey.get(staff));
        assertNull(byValue.get("student-1"));
        assertNotNull(byValue.get("staff-1"));
        assertNotNull(untagged.get("student-1"));
        assertEquals(0, purger.purgeCacheEntries(STUDENT));
    }

    /** Only another server may hold the person's entries, so what this one holds doesn't count. */
    @Test
    public void tellsTheOtherServersOnlyOfTagsThatTheCacheUses() {
        final RecordingTransport sent = new RecordingTransport();
        try (InvalidatingCacheManager cacheManager =
                new InvalidatingCacheManager(
                        Arrays.asList(
                                CacheRegion.named("layouts")
                                        .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                                        .tagTypes(Collections.singleton("username"))
                                        .replication(ReplicationMode.INVALIDATE)
                                        .build()),
                        new InvalidationChannel(sent))) {
            final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
            purger.setCacheManager(cacheManager);

            purger.purgeCacheEntries(new SimpleCacheEntryTag<>("entityManagerId", "uPortalDb.6"));
            purger.purgeCacheEntries(STUDENT);
        }

        // Closing the channel sends what is still queued
        assertEquals(1, count(sent.text.toString(), "layouts"), sent.text.toString());
        assertTrue(sent.text.toString().contains("student"));
        assertFalse(sent.text.toString().contains("entityManagerId"));
    }

    private static int count(String text, String part) {
        return text.split(part, -1).length - 1;
    }

    /** Keeps the bytes of each batch as text, with the names and tags readable in it. */
    private static final class RecordingTransport implements InvalidationTransport {
        final StringBuffer text = new StringBuffer();

        @Override
        public void start(Receiver receiver) {}

        @Override
        public void send(byte[] batch) {
            text.append(new String(batch, StandardCharsets.ISO_8859_1));
        }

        @Override
        public void close() {}
    }

    private static final class Tagged implements TaggedCacheEntry {
        private final CacheEntryTag tag;

        Tagged(CacheEntryTag tag) {
            this.tag = tag;
        }

        @Override
        public Set<CacheEntryTag> getTags() {
            return Collections.singleton(tag);
        }
    }
}
