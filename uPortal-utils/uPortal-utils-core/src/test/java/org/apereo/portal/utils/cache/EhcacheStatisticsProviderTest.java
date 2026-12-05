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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Element;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The Ehcache 2 statistics behind the Cache Manager portlet. */
public class EhcacheStatisticsProviderTest {

    private CacheManager cacheManager;
    private final EhcacheStatisticsProvider provider = new EhcacheStatisticsProvider();

    @Before
    public void setUp() {
        cacheManager =
                new CacheManager(
                        new Configuration()
                                .name("EhcacheStatisticsProviderTest")
                                .defaultCache(new CacheConfiguration("default", 10)));
        cacheManager.addCache(new Cache(new CacheConfiguration("counted", 10).statistics(true)));
        provider.setCacheManager(cacheManager);
    }

    @After
    public void tearDown() {
        cacheManager.shutdown();
    }

    @Test
    public void countsHitsMissesAndSize() {
        final Cache cache = cacheManager.getCache("counted");
        cache.put(new Element("a", "1"));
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
    public void unknownCacheHasNoStatistics() {
        assertNull(provider.getStatistics("unknown"));
        assertNull(provider.getDetails("unknown"));
    }
}
