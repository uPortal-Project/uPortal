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
package org.apereo.portal.cache.invalidation;

/** The counters of one region since it was created, for the Cache Manager portlet. */
public final class CacheStatistics {

    private final long hits;
    private final long misses;
    private final long evictions;
    private final long size;

    CacheStatistics(long hits, long misses, long evictions, long size) {
        this.hits = hits;
        this.misses = misses;
        this.evictions = evictions;
        this.size = size;
    }

    public long getHits() {
        return hits;
    }

    public long getMisses() {
        return misses;
    }

    /** Entries dropped because the region was full or they expired. */
    public long getEvictions() {
        return evictions;
    }

    /** The number of entries, as Caffeine estimates it. */
    public long getSize() {
        return size;
    }

    @Override
    public String toString() {
        return "hits="
                + hits
                + ", misses="
                + misses
                + ", evictions="
                + evictions
                + ", size="
                + size;
    }
}
