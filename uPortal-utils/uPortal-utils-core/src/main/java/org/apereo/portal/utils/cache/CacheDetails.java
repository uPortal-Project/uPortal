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

/**
 * The counts of one cache that the Cache Manager portlet shows on its statistics page.
 *
 * @since 6.0
 */
public final class CacheDetails {
    private final long objectCount;
    private final long cacheHits;
    private final long cacheMisses;
    private final long memoryStoreObjectCount;
    private final long inMemoryHits;
    private final long diskStoreObjectCount;
    private final long onDiskHits;
    private final long evictionCount;
    private final String statisticsAccuracyDescription;

    public CacheDetails(
            long objectCount,
            long cacheHits,
            long cacheMisses,
            long memoryStoreObjectCount,
            long inMemoryHits,
            long diskStoreObjectCount,
            long onDiskHits,
            long evictionCount,
            String statisticsAccuracyDescription) {
        this.objectCount = objectCount;
        this.cacheHits = cacheHits;
        this.cacheMisses = cacheMisses;
        this.memoryStoreObjectCount = memoryStoreObjectCount;
        this.inMemoryHits = inMemoryHits;
        this.diskStoreObjectCount = diskStoreObjectCount;
        this.onDiskHits = onDiskHits;
        this.evictionCount = evictionCount;
        this.statisticsAccuracyDescription = statisticsAccuracyDescription;
    }

    public long getObjectCount() {
        return objectCount;
    }

    public long getCacheHits() {
        return cacheHits;
    }

    public long getCacheMisses() {
        return cacheMisses;
    }

    public long getMemoryStoreObjectCount() {
        return memoryStoreObjectCount;
    }

    public long getInMemoryHits() {
        return inMemoryHits;
    }

    public long getDiskStoreObjectCount() {
        return diskStoreObjectCount;
    }

    public long getOnDiskHits() {
        return onDiskHits;
    }

    public long getEvictionCount() {
        return evictionCount;
    }

    public String getStatisticsAccuracyDescription() {
        return statisticsAccuracyDescription;
    }
}
