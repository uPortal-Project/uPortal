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

import java.util.ArrayList;
import java.util.Collection;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The statistics of the portal's caches. They are kept in memory only, so the disk counts are 0.
 *
 * @since 6.0
 */
@Service
public class RegionCacheStatisticsProvider implements CacheStatisticsProvider {

    /** The counts are read while the cache is in use, without locking it. */
    private static final String ACCURACY = "Best Effort";

    private InvalidatingCacheManager cacheManager;

    @Autowired
    public void setCacheManager(InvalidatingCacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Override
    public Collection<String> getCacheNames() {
        return new ArrayList<>(this.cacheManager.getCacheNames());
    }

    @Override
    public CacheManagementHelper.CacheStatistics getStatistics(String cacheName) {
        final InvalidatingCache cache = this.cacheManager.getCache(cacheName);
        final org.apereo.portal.cache.invalidation.CacheStatistics statistics =
                this.cacheManager.getStatistics(cacheName);
        if (cache == null || statistics == null) {
            return null;
        }
        final long maximumSize = cache.getRegion().getMaximumSize();
        final CacheManagementHelper.CacheStatistics result =
                new CacheManagementHelper.CacheStatistics();
        result.hits = statistics.getHits();
        result.misses = statistics.getMisses();
        result.size = statistics.getSize();
        result.maxSize = maximumSize == CacheRegion.UNBOUNDED ? 0 : maximumSize;
        return result;
    }

    @Override
    public boolean isKeptOnClearAll(String cacheName) {
        return this.cacheManager.isKeptOnClearAll(cacheName);
    }

    @Override
    public CacheDetails getDetails(String cacheName) {
        final org.apereo.portal.cache.invalidation.CacheStatistics statistics =
                this.cacheManager.getStatistics(cacheName);
        if (statistics == null) {
            return null;
        }
        return new CacheDetails(
                statistics.getSize(),
                statistics.getHits(),
                statistics.getMisses(),
                statistics.getSize(),
                statistics.getHits(),
                0,
                0,
                statistics.getEvictions(),
                ACCURACY);
    }
}
