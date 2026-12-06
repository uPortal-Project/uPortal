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
package org.apereo.portal.portlet.container.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import javax.portlet.CacheControl;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.utils.cache.CacheEntryExpiry;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

/**
 * When the portlet output caches give an entry its own time to live: only for the expiration
 * method, and only when the portlet's expiration is shorter than the cache's time to live.
 */
public class PortletCacheControlServiceExpiryTest {

    private final Cache cache = new ConcurrentMapCache("output");
    private final Map<Object, Integer> perEntryTtl = new HashMap<>();
    private final PortletCacheControlServiceImpl service = new PortletCacheControlServiceImpl();
    private long cacheTtl;

    @Before
    public void setUp() {
        service.setCacheEntryExpiry(
                new CacheEntryExpiry() {
                    @Override
                    public long getTimeToLiveSeconds(Cache c) {
                        return cacheTtl;
                    }

                    @Override
                    public void putWithTimeToLive(Cache c, Object key, Object value, int ttl) {
                        perEntryTtl.put(key, ttl);
                        c.put(key, value);
                    }
                });
    }

    @Test
    public void shorterExpirationSetsTheEntrysTimeToLive() {
        cacheTtl = 600;
        service.cacheElement(cache, "key", holder(), expiration(30, null));
        assertEquals(Integer.valueOf(30), perEntryTtl.get("key"));
        assertNotNull(cache.get("key"));
    }

    @Test
    public void longerExpirationKeepsTheCachesSettings() {
        cacheTtl = 600;
        service.cacheElement(cache, "key", holder(), expiration(900, null));
        assertNull(perEntryTtl.get("key"));
        assertNotNull(cache.get("key"));
    }

    @Test
    public void cacheWithoutTimeToLiveKeepsItsSettings() {
        // The shipped output caches set a time to idle and no time to live
        cacheTtl = 0;
        service.cacheElement(cache, "key", holder(), expiration(30, null));
        assertNull(perEntryTtl.get("key"));
        assertNotNull(cache.get("key"));
    }

    @Test
    public void validationAndForeverKeepTheCachesSettings() {
        cacheTtl = 600;
        service.cacheElement(cache, "etag", holder(), expiration(30, "\"v1\""));
        service.cacheElement(cache, "forever", holder(), expiration(-1, null));
        assertNull(perEntryTtl.get("etag"));
        assertNull(perEntryTtl.get("forever"));
        assertNotNull(cache.get("etag"));
        assertNotNull(cache.get("forever"));
    }

    @Test
    public void cachedDataIsReadBackAndAMissIsNull() {
        final CachedPortletResultHolder<?> data = holder();
        cache.put("key", data);
        final IPortletWindow window = mock(IPortletWindow.class);

        assertSame(data, service.getCachedPortletData("key", cache, window));
        assertNull(service.getCachedPortletData("other", cache, window));
    }

    private static CachedPortletResultHolder<?> holder() {
        return mock(CachedPortletResultHolder.class);
    }

    private static CacheControl expiration(int seconds, String etag) {
        final CacheControl cacheControl = mock(CacheControl.class);
        when(cacheControl.getExpirationTime()).thenReturn(seconds);
        when(cacheControl.getETag()).thenReturn(etag);
        return cacheControl;
    }
}
