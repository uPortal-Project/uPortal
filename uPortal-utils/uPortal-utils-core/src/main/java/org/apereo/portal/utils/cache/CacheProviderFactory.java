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

import java.io.Serializable;
import java.time.Duration;
import java.util.Map;
import org.apache.commons.collections.map.ReferenceMap;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.utils.threading.MapCachingDoubleCheckedCreator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * CacheFactory impl that provides Map instances that wrap the portal's caches. A name that no cache
 * has gets a cache on this server alone, with {@link #DEFAULT_SIZE} entries that live {@link
 * #DEFAULT_TIME_TO_LIVE}. This uses the {@link MapCacheProvider} to perform the wrapping. Refer to
 * that class for which operations on the {@link Map} interface are supported.
 */
@Service("cacheFactory")
public class CacheProviderFactory implements CacheFactory {
    private static final long DEFAULT_SIZE = 1000;
    private static final Duration DEFAULT_TIME_TO_LIVE = Duration.ofMinutes(10);

    protected final Log logger = LogFactory.getLog(this.getClass());

    // Stores caches that are created with a soft reference to the cache Map to avoid re-creating
    // wrapper objects without need
    private final MapCacheCreator mapCacheCreator = new MapCacheCreator();

    private InvalidatingCacheManager cacheManager;

    /**
     * @param cacheManager the cacheManager to set
     */
    @Autowired
    public void setCacheManager(InvalidatingCacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.utils.cache.CacheFactory#getCache()
     */
    @Override
    public <K extends Serializable, V> Map<K, V> getCache() {
        return this.getCache(DEFAULT);
    }

    /* (non-Javadoc)
     * @see org.apereo.portal.utils.cache.CacheFactory#getCache(java.lang.String)
     */
    @Override
    @SuppressWarnings("unchecked")
    public <K extends Serializable, V> Map<K, V> getCache(String cacheName)
            throws IllegalArgumentException {
        return (Map<K, V>) this.mapCacheCreator.get(cacheName);
    }

    private class MapCacheCreator extends MapCachingDoubleCheckedCreator<String, Map<?, ?>> {
        @SuppressWarnings("unchecked")
        public MapCacheCreator() {
            super(new ReferenceMap(ReferenceMap.HARD, ReferenceMap.SOFT));
        }

        /* (non-Javadoc)
         * @see org.apereo.portal.utils.threading.MapCachingDoubleCheckedCreator#getKey(java.lang.Object[])
         */
        @Override
        protected String getKey(Object... args) {
            return (String) args[0];
        }

        /* (non-Javadoc)
         * @see org.apereo.portal.utils.threading.MapCachingDoubleCheckedCreator#createInternal(java.lang.Object, java.lang.Object[])
         */
        @SuppressWarnings("unchecked")
        @Override
        protected Map<?, ?> createInternal(String cacheName, Object... args) {
            InvalidatingCache cache = cacheManager.getCache(cacheName);
            if (cache == null) {
                logger.warn(
                        "No cache '"
                                + cacheName
                                + "' is configured, so it is created with "
                                + DEFAULT_SIZE
                                + " entries that live "
                                + DEFAULT_TIME_TO_LIVE.getSeconds()
                                + " s. Set org.apereo.portal.cache.region."
                                + cacheName
                                + " to choose its settings.");
                cache =
                        cacheManager.addIfAbsent(
                                CacheRegion.named(cacheName)
                                        .maximumSize(DEFAULT_SIZE)
                                        .timeToLive(DEFAULT_TIME_TO_LIVE)
                                        .build());
            }

            return new MapCacheProvider(cache);
        }
    }
}
