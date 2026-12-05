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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.RemovalCause;
import com.github.benmanes.caffeine.cache.stats.CacheStats;
import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.CacheManager;

/**
 * A Spring {@link CacheManager} with one Caffeine cache for each {@link CacheRegion} of a fixed
 * list. With an {@link InvalidationChannel}, the regions that replicate send their removals and
 * clears to the other nodes and apply theirs. Without one, every region is local.
 *
 * <p>An unknown cache name gives null, as Spring's contract says. Hibernate's region factory
 * ({@code org.apereo.portal.cache.hibernate.InvalidatingRegionFactory}) uses the same regions.
 */
public final class InvalidatingCacheManager implements CacheManager, AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(InvalidatingCacheManager.class);

    private final Map<String, InvalidatingCache> caches;
    private final Set<String> excludedFromClearAll;
    private final @Nullable InvalidationChannel channel;

    /**
     * @param channel sends and receives the invalidations, or null for a single server
     * @param excludedFromClearAll the regions a clear of every region leaves as they are, as after
     *     a merge
     */
    public InvalidatingCacheManager(
            Collection<CacheRegion> regions,
            @Nullable InvalidationChannel channel,
            Set<String> excludedFromClearAll) {
        this(regions, channel, excludedFromClearAll, ForkJoinPool.commonPool());
    }

    /** As above, with the executor Caffeine runs its maintenance and listeners on. */
    InvalidatingCacheManager(
            Collection<CacheRegion> regions,
            @Nullable InvalidationChannel channel,
            Set<String> excludedFromClearAll,
            Executor executor) {
        final Map<String, InvalidatingCache> built = new LinkedHashMap<>();
        for (CacheRegion region : regions) {
            final InvalidatingCache cache =
                    new InvalidatingCache(region, build(region, executor), channel);
            if (built.put(region.getName(), cache) != null) {
                throw new IllegalArgumentException("Region listed twice: " + region.getName());
            }
        }
        this.caches = Collections.unmodifiableMap(built);
        this.excludedFromClearAll =
                Collections.unmodifiableSet(new HashSet<>(excludedFromClearAll));
        this.channel = channel;
        if (channel != null) {
            try {
                channel.start(new Target());
            } catch (Exception e) {
                channel.close();
                throw new IllegalStateException(
                        "Failed to start the cache invalidation channel", e);
            }
        }
    }

    @Override
    public @Nullable InvalidatingCache getCache(String name) {
        return caches.get(name);
    }

    @Override
    public Collection<String> getCacheNames() {
        return caches.keySet();
    }

    /** The region's counters, or null for an unknown region. */
    public @Nullable CacheStatistics getStatistics(String name) {
        final InvalidatingCache cache = caches.get(name);
        if (cache == null) {
            return null;
        }
        final Cache<Object, Object> store = cache.getNativeCache();
        final CacheStats stats = store.stats();
        return new CacheStatistics(
                stats.hitCount(), stats.missCount(), stats.evictionCount(), store.estimatedSize());
    }

    /** Stops the channel. The caches keep their entries. */
    @Override
    public void close() {
        if (channel != null) {
            channel.close();
        }
    }

    private static Cache<Object, Object> build(CacheRegion region, Executor executor) {
        final Caffeine<Object, Object> builder =
                Caffeine.newBuilder().recordStats().executor(executor);
        if (region.getMaximumSize() != CacheRegion.UNBOUNDED) {
            builder.maximumSize(region.getMaximumSize());
        }
        final Duration timeToLive = region.getTimeToLive();
        final Duration timeToIdle = region.getTimeToIdle();
        if (region.hasPerEntryExpiry()) {
            builder.expireAfter(new PerEntryExpiry(timeToLive));
        } else {
            if (timeToLive != null) {
                builder.expireAfterWrite(timeToLive);
            }
            if (timeToIdle != null) {
                builder.expireAfterAccess(timeToIdle);
            }
        }
        final EvictionListener listener = region.getEvictionListener();
        if (listener != null) {
            builder.evictionListener(
                    (@Nullable Object key, @Nullable Object value, RemovalCause cause) -> {
                        if (cause == RemovalCause.SIZE && key != null) {
                            listener.evicted(
                                    region.getName(), key, InvalidatingCache.unwrap(value));
                        }
                    });
        }
        return builder.build();
    }

    /** Applies the other nodes' invalidations to this node's caches. */
    private final class Target implements InvalidationTarget {

        @Override
        public void remove(String region, Object key) {
            final InvalidatingCache cache = caches.get(region);
            if (cache == null) {
                logger.debug("Removal for unknown region {}", region);
            } else {
                cache.removeLocally(key);
            }
        }

        @Override
        public boolean copies(String region) {
            final InvalidatingCache cache = caches.get(region);
            return cache != null && cache.getRegion().getReplication() == ReplicationMode.COPY;
        }

        @Override
        public void put(String region, Object key, Object value) {
            final InvalidatingCache cache = caches.get(region);
            if (cache == null) {
                logger.debug("Copy for unknown region {}", region);
            } else {
                cache.putLocally(key, value);
            }
        }

        @Override
        public void removeTagged(String region, Object tag) {
            final InvalidatingCache cache = caches.get(region);
            if (cache == null) {
                logger.debug("Tag removal for unknown region {}", region);
            } else {
                cache.removeTaggedLocally(tag);
            }
        }

        @Override
        public void clear(String region) {
            final InvalidatingCache cache = caches.get(region);
            if (cache == null) {
                logger.debug("Clear for unknown region {}", region);
            } else {
                cache.clearLocally();
            }
        }

        @Override
        public void clearAll() {
            int cleared = 0;
            for (InvalidatingCache cache : caches.values()) {
                if (!excludedFromClearAll.contains(cache.getName())) {
                    cache.clearLocally();
                    cleared++;
                }
            }
            logger.info("Emptied {} caches on this node", cleared);
        }
    }

    /** The entry's own time to live, else the region's, else none. */
    private static final class PerEntryExpiry implements Expiry<Object, Object> {
        private final long defaultNanos;

        PerEntryExpiry(@Nullable Duration timeToLive) {
            this.defaultNanos = timeToLive == null ? Long.MAX_VALUE : timeToLive.toNanos();
        }

        private long nanos(Object value) {
            return value instanceof InvalidatingCache.Expiring
                    ? ((InvalidatingCache.Expiring) value).timeToLive.toNanos()
                    : defaultNanos;
        }

        @Override
        public long expireAfterCreate(Object key, Object value, long currentTime) {
            return nanos(value);
        }

        @Override
        public long expireAfterUpdate(
                Object key, Object value, long currentTime, long currentDuration) {
            return nanos(value);
        }

        @Override
        public long expireAfterRead(
                Object key, Object value, long currentTime, long currentDuration) {
            return currentDuration;
        }
    }
}
