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

import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

/**
 * Lists, describes and clears the portal's caches for the Cache Manager portlet. Clearing goes
 * through Spring's {@link CacheManager}, and the counts come from the {@link
 * CacheStatisticsProvider} of the cache provider.
 */
@Service
public class CacheManagementHelper {
    private static final class CaseInsensitiveStringComparator implements Comparator<String> {
        public static final CaseInsensitiveStringComparator INSTANCE =
                new CaseInsensitiveStringComparator();

        @Override
        public int compare(String o1, String o2) {
            return o1.compareToIgnoreCase(o2);
        }
    }

    protected final Log logger = LogFactory.getLog(this.getClass());

    private CacheManager cacheManager;
    private CacheStatisticsProvider statisticsProvider;

    @Autowired
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Autowired
    public void setStatisticsProvider(CacheStatisticsProvider statisticsProvider) {
        this.statisticsProvider = statisticsProvider;
    }

    public Map<String, CacheStatistics> getAllCacheStatistics() {
        final Map<String, CacheStatistics> allCacheStatistics =
                new TreeMap<>(CaseInsensitiveStringComparator.INSTANCE);

        for (final String cacheName : this.statisticsProvider.getCacheNames()) {
            final CacheStatistics cacheStatistics =
                    this.statisticsProvider.getStatistics(cacheName);
            if (cacheStatistics != null) {
                allCacheStatistics.put(cacheName, cacheStatistics);
            }
        }

        return allCacheStatistics;
    }

    /**
     * @param cacheName
     * @return the details of the specified cache; returns null if the cache is not running or
     *     doesn't exist
     */
    public CacheDetails getCacheStatistics(String cacheName) {
        return this.statisticsProvider.getDetails(cacheName);
    }

    /**
     * Clears the specified cache, if it exists.
     *
     * @param cacheName
     */
    public void clearCache(String cacheName) {
        final Cache cache = this.cacheManager.getCache(cacheName);
        if (null != cache) {
            cache.clear();
            logger.warn("finished removeAll for cache: " + cacheName);
        }
    }

    /**
     * Call {@link #clearCache(String)} on all caches, except for those that {@link
     * CacheStatisticsProvider#isKeptOnClearAll(String)} names.
     */
    public void clearAllCaches() {
        logger.warn("beginning request to clear all caches");
        for (final String cacheName : this.statisticsProvider.getCacheNames()) {
            if (!this.statisticsProvider.isKeptOnClearAll(cacheName)) {
                clearCache(cacheName);
            }
        }
        logger.warn("completed request to clear all caches");
    }

    public static class CacheStatistics {
        public long hits;
        public long misses;
        public long size;
        public long maxSize;

        public long getHits() {
            return hits;
        }

        public long getMisses() {
            return misses;
        }

        public long getSize() {
            return size;
        }

        public long getMaxSize() {
            return maxSize;
        }

        public double getUsage() {
            if (this.maxSize == 0) {
                return 0;
            }

            return (double) this.size / (double) this.maxSize;
        }

        public double getEffectiveness() {
            final double requests = this.hits + this.misses;

            if (requests == 0) {
                return 0;
            }

            return (double) this.hits / requests;
        }
    }
}
