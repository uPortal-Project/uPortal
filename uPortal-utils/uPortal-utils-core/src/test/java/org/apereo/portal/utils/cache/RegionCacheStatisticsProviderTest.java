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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.junit.Test;

/** The statistics behind the Cache Manager portlet. */
public class RegionCacheStatisticsProviderTest {

    private final InvalidatingCacheManager cacheManager =
            new InvalidatingCacheManager(
                    Collections.singletonList(CacheRegion.named("counted").maximumSize(10).build()),
                    null,
                    Collections.singleton("counted"));
    private final RegionCacheStatisticsProvider provider = new RegionCacheStatisticsProvider();

    @Test
    public void countsHitsMissesAndSize() {
        provider.setCacheManager(cacheManager);
        final InvalidatingCache cache = cacheManager.getCache("counted");
        cache.put("a", "1");
        cache.get("a");
        cache.get("b");

        assertTrue(provider.getCacheNames().contains("counted"));
        final CacheManagementHelper.CacheStatistics statistics = provider.getStatistics("counted");
        assertEquals(1, statistics.getHits());
        assertEquals(1, statistics.getMisses());
        assertEquals(1, statistics.getSize());
        assertEquals(10, statistics.getMaxSize());

        final CacheDetails details = provider.getDetails("counted");
        assertEquals(1, details.getObjectCount());
        assertEquals(1, details.getCacheHits());
        assertEquals(1, details.getCacheMisses());
    }

    @Test
    public void saysWhichCachesAClearOfAllKeeps() {
        provider.setCacheManager(cacheManager);
        assertTrue(provider.isKeptOnClearAll("counted"));
        assertFalse(provider.isKeptOnClearAll("unknown"));
    }

    @Test
    public void unknownCacheHasNoStatistics() {
        provider.setCacheManager(cacheManager);
        assertNull(provider.getStatistics("unknown"));
        assertNull(provider.getDetails("unknown"));
    }
}
