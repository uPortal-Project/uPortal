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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.ehcache.EhCacheCacheManager;

/** Missing caches are created from Ehcache's defaultCache, as uPortal 5 did for a few callers. */
public class EhcacheDefaultCachesTest {

    private CacheManager ehcacheManager;
    private EhCacheCacheManager springCacheManager;

    @Before
    public void setUp() {
        ehcacheManager =
                new CacheManager(
                        new Configuration()
                                .name("EhcacheDefaultCachesTest")
                                .defaultCache(new CacheConfiguration("default", 42)));
        ehcacheManager.addCache(new net.sf.ehcache.Cache(new CacheConfiguration("configured", 7)));
        springCacheManager = new EhCacheCacheManager(ehcacheManager);
        springCacheManager.afterPropertiesSet();
    }

    @After
    public void tearDown() {
        ehcacheManager.shutdown();
    }

    @Test
    public void configuredCacheIsReturned() {
        assertSame(
                springCacheManager.getCache("configured"),
                EhcacheDefaultCaches.getOrCreate(springCacheManager, "configured"));
        assertEquals(
                7,
                ehcacheManager
                        .getCache("configured")
                        .getCacheConfiguration()
                        .getMaxEntriesLocalHeap());
    }

    @Test
    public void missingCacheIsCreatedWithTheDefaults() {
        final Cache created = EhcacheDefaultCaches.getOrCreate(springCacheManager, "missing");
        assertNotNull(created);
        assertEquals(
                42,
                ehcacheManager
                        .getCache("missing")
                        .getCacheConfiguration()
                        .getMaxEntriesLocalHeap());
        // A second lookup finds the same cache
        assertSame(created, EhcacheDefaultCaches.getOrCreate(springCacheManager, "missing"));
    }

    @Test(expected = IllegalStateException.class)
    public void otherProvidersFailForAMissingCache() {
        EhcacheDefaultCaches.getOrCreate(new ConcurrentMapCacheManager("configured"), "missing");
    }
}
