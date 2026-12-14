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
import java.time.Duration;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.support.AbstractValueAdaptingCache;

/**
 * A Spring cache over one Caffeine cache, which tells the other nodes of a cluster about its
 * removals and clears, as its region's {@link ReplicationMode} says.
 *
 * <ul>
 *   <li>A put of a new key stays on this node.
 *   <li>{@link #evict} and {@link #evictIfPresent} send a removal, also when this node didn't hold
 *       the key: another node may.
 *   <li>{@link #clear} and {@link #invalidate} empty the region on every node.
 *   <li>A put that replaced an entry sends a removal in an {@link ReplicationMode#INVALIDATE}
 *       region.
 * </ul>
 *
 * The local change is made before the call returns. The other nodes apply it later, in the order
 * this node made its changes, and the caller never waits for them.
 */
public final class InvalidatingCache extends AbstractValueAdaptingCache {

    private final CacheRegion region;
    private final Cache<Object, Object> store;
    private final @Nullable InvalidationChannel channel;

    InvalidatingCache(
            CacheRegion region,
            Cache<Object, Object> store,
            @Nullable InvalidationChannel channel) {
        super(true);
        this.region = region;
        this.store = store;
        this.channel = region.getReplication() == ReplicationMode.LOCAL ? null : channel;
    }

    @Override
    public String getName() {
        return region.getName();
    }

    public CacheRegion getRegion() {
        return region;
    }

    @Override
    public Cache<Object, Object> getNativeCache() {
        return store;
    }

    @Override
    protected @Nullable Object lookup(Object key) {
        return unwrap(store.getIfPresent(key));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> @Nullable T get(Object key, Callable<T> valueLoader) {
        final Object[] loaded = new Object[1];
        final Object stored =
                store.get(
                        key,
                        k -> {
                            try {
                                loaded[0] = toStoreValue(valueLoader.call());
                                return loaded[0];
                            } catch (Exception e) {
                                throw new ValueRetrievalException(k, valueLoader, e);
                            }
                        });
        if (loaded[0] != null) {
            // A load is a put of a new key: only a COPY region sends it
            replaced(key, null, loaded[0]);
        }
        return (T) fromStoreValue(unwrap(stored));
    }

    @Override
    public void put(Object key, @Nullable Object value) {
        final Object stored = toStoreValue(value);
        replaced(key, store.asMap().put(key, stored), stored);
    }

    /**
     * Puts an entry that expires after {@code timeToLive}, in place of the region's time to live.
     * The region must allow it ({@link CacheRegion.Builder#perEntryExpiry()}).
     */
    public void put(Object key, @Nullable Object value, Duration timeToLive) {
        if (!region.hasPerEntryExpiry()) {
            throw new IllegalStateException(region.getName() + " has no per-entry expiry");
        }
        if (timeToLive.isNegative() || timeToLive.isZero()) {
            // Already expired: as Ehcache did, don't keep it
            evict(key);
            return;
        }
        final Object stored = new Expiring(toStoreValue(value), timeToLive);
        replaced(key, store.asMap().put(key, stored), stored);
    }

    @Override
    public @Nullable ValueWrapper putIfAbsent(Object key, @Nullable Object value) {
        final Object stored = toStoreValue(value);
        final Object present = store.asMap().putIfAbsent(key, stored);
        if (present == null) {
            replaced(key, null, stored);
        }
        return toValueWrapper(unwrap(present));
    }

    @Override
    public void evict(Object key) {
        store.invalidate(key);
        if (channel != null) {
            channel.publishRemove(region.getName(), key);
        }
    }

    @Override
    public boolean evictIfPresent(Object key) {
        final boolean present = store.asMap().remove(key) != null;
        if (channel != null) {
            channel.publishRemove(region.getName(), key);
        }
        return present;
    }

    @Override
    public void clear() {
        store.invalidateAll();
        if (channel != null) {
            channel.publishClear(region.getName());
        }
    }

    @Override
    public boolean invalidate() {
        final boolean notEmpty = store.estimatedSize() > 0;
        clear();
        return notEmpty;
    }

    /**
     * Removes every entry whose tag ({@link CacheRegion.Builder#taggedBy}) equals {@code tag}, on
     * this node and, unless the region is local, on the others. Each node removes the entries it
     * holds, whether or not this node held any.
     */
    public void evictTagged(Object tag) {
        removeTaggedLocally(tag);
        if (channel != null) {
            channel.publishRemoveTagged(region.getName(), tag);
        }
    }

    /** Applies another node's removal by tag. */
    void removeTaggedLocally(Object tag) {
        final EntryTagger tagger = region.getTagger();
        if (tagger == null) {
            throw new IllegalStateException(region.getName() + " has no tagger");
        }
        store.asMap()
                .entrySet()
                .removeIf(
                        entry ->
                                tag.equals(
                                        tagger.tagOf(
                                                entry.getKey(),
                                                fromStoreValue(unwrap(entry.getValue())))));
    }

    /** Applies another node's removal. */
    void removeLocally(Object key) {
        store.invalidate(key);
    }

    /** Applies another node's clear. */
    void clearLocally() {
        store.invalidateAll();
    }

    private void replaced(Object key, @Nullable Object previous, Object stored) {
        if (channel == null) {
            return;
        }
        if (region.getReplication() == ReplicationMode.COPY) {
            channel.publishCopy(region.getName(), key, stored);
        } else if (previous != null && region.getReplication() == ReplicationMode.INVALIDATE) {
            channel.publishRemove(region.getName(), key);
        }
    }

    /**
     * Applies another node's put, of a value in its stored form. A {@code Long}, such as a
     * Hibernate update timestamp, replaces a {@code Long} only when it is larger, so a copy that
     * arrives late can't move a table's timestamp back. A later write on this node still replaces
     * it.
     */
    void putLocally(Object key, Object value) {
        if (value instanceof Long) {
            store.asMap()
                    .merge(
                            key,
                            value,
                            (present, copied) ->
                                    present instanceof Long && (Long) present > (Long) copied
                                            ? present
                                            : copied);
        } else {
            store.put(key, value);
        }
    }

    static @Nullable Object unwrap(@Nullable Object stored) {
        return stored instanceof Expiring ? ((Expiring) stored).value : stored;
    }

    /** A value with its own time to live. */
    static final class Expiring {
        final Object value;
        final Duration timeToLive;

        Expiring(Object value, Duration timeToLive) {
            this.value = value;
            this.timeToLive = timeToLive;
        }
    }
}
