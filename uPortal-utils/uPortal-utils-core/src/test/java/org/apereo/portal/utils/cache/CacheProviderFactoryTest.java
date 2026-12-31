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
import java.util.Map;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.junit.jupiter.api.Test;

/** The caches handed out as maps, for the code that asks {@link CacheFactory} for them. */
public class CacheProviderFactoryTest {

    private final InvalidatingCacheManager cacheManager =
            new InvalidatingCacheManager(
                    Collections.singletonList(
                            CacheRegion.named("configured").maximumSize(7).build()),
                    null);
    private final CacheProviderFactory factory = new CacheProviderFactory();

    private Map<String, String> map(String name) {
        factory.setCacheManager(cacheManager);
        return factory.getCache(name);
    }

    @Test
    public void aConfiguredCacheIsUsed() {
        final Map<String, String> map = map("configured");
        assertTrue(map.isEmpty());

        assertNull(map.put("a", "1"));
        assertEquals("1", map.put("a", "2"));

        assertEquals("2", cacheManager.getCache("configured").get("a", String.class));
        assertEquals("2", map.get("a"));
        assertTrue(map.containsKey("a"));
        assertTrue(map.containsValue("2"));
        assertFalse(map.containsValue("1"));
        assertFalse(map.isEmpty());
        assertEquals("2", map.remove("a"));
        assertTrue(map.isEmpty());
        assertEquals(7, cacheManager.getCache("configured").getRegion().getMaximumSize());
    }

    @Test
    public void anUnknownNameGetsABoundedCacheOnThisServer() {
        final Map<String, String> map = map("unknown");

        final CacheRegion region = cacheManager.getCache("unknown").getRegion();
        assertEquals(1000, region.getMaximumSize());
        assertEquals(Duration.ofMinutes(10), region.getTimeToLive());
        assertEquals(ReplicationMode.LOCAL, region.getReplication());
        assertSame(map, map("unknown"));
    }
}
