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

import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.ehcache.EhCacheCache;

/** Per-entry expiry on Ehcache 2, behind Spring's cache API. */
public class EhcacheEntryExpiryTest {

    private CacheManager cacheManager;
    private Cache cache;
    private final EhcacheEntryExpiry expiry = new EhcacheEntryExpiry();

    @Before
    public void setUp() {
        cacheManager =
                new CacheManager(
                        new Configuration()
                                .name("EhcacheEntryExpiryTest")
                                .defaultCache(new CacheConfiguration("default", 10)));
        cacheManager.addCache(
                new net.sf.ehcache.Cache(
                        new CacheConfiguration("expiring", 10).timeToLiveSeconds(600)));
        cache = new EhCacheCache(cacheManager.getEhcache("expiring"));
    }

    @After
    public void tearDown() {
        cacheManager.shutdown();
    }

    @Test
    public void readsTheCachesTimeToLive() {
        assertEquals(600, expiry.getTimeToLiveSeconds(cache));
    }

    @Test
    public void entryExpiresAfterItsOwnTimeToLive() throws Exception {
        expiry.putWithTimeToLive(cache, "short", "value", 1);
        cache.put("long", "value");

        assertEquals(1, cacheManager.getEhcache("expiring").getQuiet("short").getTimeToLive());
        assertEquals("value", cache.get("short", String.class));

        Thread.sleep(2100);
        assertNull(cache.get("short"));
        assertEquals("value", cache.get("long", String.class));
    }

    @Test(expected = IllegalArgumentException.class)
    public void otherProvidersAreRefused() {
        expiry.getTimeToLiveSeconds(new ConcurrentMapCache("map"));
    }
}
