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

import java.time.Duration;
import java.util.Collections;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCache;

/** Per-entry expiry in the portal's own caches, through Spring's cache API. */
public class RegionCacheEntryExpiryTest {

    private final InvalidatingCacheManager cacheManager =
            new InvalidatingCacheManager(Collections.emptyList(), null);
    private final RegionCacheEntryExpiry expiry = new RegionCacheEntryExpiry();

    private InvalidatingCache expiring() {
        return cacheManager.addIfAbsent(
                CacheRegion.named("expiring")
                        .maximumSize(10)
                        .timeToLive(Duration.ofSeconds(600))
                        .perEntryExpiry()
                        .build());
    }

    @Test
    public void readsTheCachesTimeToLive() {
        assertEquals(600, expiry.getTimeToLiveSeconds(expiring()));
    }

    @Test
    public void aCacheWithoutATimeToLiveHasZero() {
        assertEquals(
                0,
                expiry.getTimeToLiveSeconds(
                        cacheManager.addIfAbsent(
                                CacheRegion.named("lasting")
                                        .maximumSize(10)
                                        .perEntryExpiry()
                                        .build())));
    }

    @Test
    public void entryExpiresAfterItsOwnTimeToLive() throws Exception {
        final InvalidatingCache cache = expiring();
        expiry.putWithTimeToLive(cache, "short", "value", 1);
        cache.put("long", "value");
        assertEquals("value", cache.get("short", String.class));

        Thread.sleep(1100);
        assertNull(cache.get("short"));
        assertEquals("value", cache.get("long", String.class));
    }

    @Test
    public void otherProvidersAreRefused() {
        assertThrows(
                IllegalArgumentException.class,
                () -> expiry.getTimeToLiveSeconds(new ConcurrentMapCache("map")));
    }
}
