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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.ehcache.EhCacheCacheManager;

/**
 * Looks up a cache and, on Ehcache 2, creates it from {@code defaultCache} when the configuration
 * has no entry for it, as uPortal 5 did for a few callers. Spring's {@link CacheManager} can't
 * create caches. It goes when the cache provider changes.
 *
 * @since 6.0
 */
public final class EhcacheDefaultCaches {

    private static final Logger LOGGER = LoggerFactory.getLogger(EhcacheDefaultCaches.class);

    private EhcacheDefaultCaches() {}

    /**
     * @return the cache with the given name, created from Ehcache's defaultCache if it isn't
     *     configured
     * @throws IllegalStateException if the cache is missing and the provider isn't Ehcache 2
     */
    public static Cache getOrCreate(CacheManager cacheManager, String cacheName) {
        final Cache cache = cacheManager.getCache(cacheName);
        if (cache != null) {
            return cache;
        }
        final net.sf.ehcache.CacheManager ehcacheManager =
                cacheManager instanceof EhCacheCacheManager
                        ? ((EhCacheCacheManager) cacheManager).getCacheManager()
                        : null;
        if (ehcacheManager != null) {
            ehcacheManager.addCacheIfAbsent(cacheName);
            LOGGER.warn(
                    "No cache named '{}' is configured, so it was created with the defaultCache "
                            + "settings. Add it to ehcache.xml.",
                    cacheName);
        }
        final Cache created = cacheManager.getCache(cacheName);
        if (created == null) {
            throw new IllegalStateException(
                    "No cache named '"
                            + cacheName
                            + "' is configured in "
                            + cacheManager
                            + "; add it to the cache configuration (ehcache.xml)");
        }
        return created;
    }
}
