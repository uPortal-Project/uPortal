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
import java.util.List;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Statistics;
import net.sf.ehcache.Status;
import net.sf.ehcache.config.CacheConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Reads the statistics of the Ehcache 2 caches. It goes when the cache provider changes.
 *
 * @since 6.0
 */
@Service
public class EhcacheStatisticsProvider implements CacheStatisticsProvider {

    private CacheManager cacheManager;

    @Autowired
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Override
    public Collection<String> getCacheNames() {
        final List<String> result = new ArrayList<>();
        for (final String cacheName : this.cacheManager.getCacheNames()) {
            if (getAliveCache(cacheName) != null) {
                result.add(cacheName);
            }
        }
        return result;
    }

    @Override
    public CacheManagementHelper.CacheStatistics getStatistics(String cacheName) {
        final Cache cache = getAliveCache(cacheName);
        if (cache == null) {
            return null;
        }
        final CacheConfiguration cacheConfiguration = cache.getCacheConfiguration();
        final CacheDetails details = details(cache);

        final CacheManagementHelper.CacheStatistics result =
                new CacheManagementHelper.CacheStatistics();
        result.hits = details.getCacheHits();
        result.misses = details.getCacheMisses();
        result.size = details.getObjectCount();
        result.maxSize =
                (long) cacheConfiguration.getMaxElementsInMemory()
                        + (long) cacheConfiguration.getMaxElementsOnDisk();
        return result;
    }

    @Override
    public CacheDetails getDetails(String cacheName) {
        final Cache cache = getAliveCache(cacheName);
        return cache == null ? null : details(cache);
    }

    private static CacheDetails details(Cache cache) {
        final Statistics statistics = cache.getStatistics();
        return new CacheDetails(
                statistics.getObjectCount(),
                statistics.getCacheHits(),
                statistics.getCacheMisses(),
                statistics.getMemoryStoreObjectCount(),
                statistics.getInMemoryHits(),
                statistics.getDiskStoreObjectCount(),
                statistics.getOnDiskHits(),
                statistics.getEvictionCount(),
                statistics.getStatisticsAccuracyDescription());
    }

    private Cache getAliveCache(String cacheName) {
        final Cache cache = this.cacheManager.getCache(cacheName);
        return cache != null && Status.STATUS_ALIVE.equals(cache.getStatus()) ? cache : null;
    }
}
