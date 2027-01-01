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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.support.AbstractValueAdaptingCache;
import org.springframework.cache.support.NullValue;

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
 * <p>A null key is never cached: a get misses, and a put or removal does nothing.
 *
 * <p>The local change is made before the call returns. The other nodes apply it later, in the order
 * this node made its changes, and the caller never waits for them.
 */
public final class InvalidatingCache extends AbstractValueAdaptingCache {

    private final CacheRegion region;
    private final Cache<Object, Object> store;
    private final @Nullable TagIndex tags;
    private final @Nullable InvalidationChannel channel;

    /** Gives the time that a copied time is stored as, or null. */
    private volatile @Nullable LongSupplier clock;

    /**
     * @param tags the keys of each tag, for a region with a tagger. The store's eviction listener
     *     must update it.
     */
    InvalidatingCache(
            CacheRegion region,
            Cache<Object, Object> store,
            @Nullable TagIndex tags,
            @Nullable InvalidationChannel channel) {
        super(true);
        this.region = region;
        this.store = store;
        this.tags = tags;
        this.channel = region.getReplication() == ReplicationMode.LOCAL ? null : channel;
    }

    @Override
    public String getName() {
        return region.getName();
    }

    public CacheRegion getRegion() {
        return region;
    }

    /** The Caffeine cache, to read. Changes go through this class, which tells the other nodes. */
    @Override
    public Cache<Object, Object> getNativeCache() {
        return store;
    }

    @Override
    protected @Nullable Object lookup(@Nullable Object key) {
        return key == null ? null : unwrap(store.getIfPresent(key));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> @Nullable T get(@Nullable Object key, Callable<T> valueLoader) {
        if (key == null) {
            try {
                return valueLoader.call();
            } catch (Exception e) {
                throw new ValueRetrievalException(null, valueLoader, e);
            }
        }
        final Object[] loaded = new Object[1];
        final Object stored =
                store.get(
                        key,
                        k -> {
                            try {
                                loaded[0] = toEntry(valueLoader.call(), null);
                            } catch (Exception e) {
                                throw new ValueRetrievalException(k, valueLoader, e);
                            }
                            if (tags != null) {
                                tags.add(k, unwrap(loaded[0]));
                            }
                            return loaded[0];
                        });
        if (loaded[0] != null) {
            // A load is a put of a new key: only a COPY region sends it
            replaced(key, null, loaded[0]);
        }
        return (T) fromStoreValue(unwrap(stored));
    }

    @Override
    public void put(@Nullable Object key, @Nullable Object value) {
        if (key != null) {
            final Object stored = toEntry(value, null);
            replaced(key, storePut(key, stored), stored);
        }
    }

    /**
     * Makes the region hold times of this node's clock alone, which only move forward. A time that
     * another node sends is stored as the time at which it arrives, so the nodes' clocks don't have
     * to agree.
     *
     * @param clock gives a larger number at each call
     */
    public void useClock(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Stores the clock's time now for the key, and sends it to the other nodes. The clock is read
     * within the change of the entry, so the time is later than any that arrived before.
     */
    public void putNow(Object key) {
        final LongSupplier now = clock;
        if (now == null) {
            throw new IllegalStateException(region.getName() + " has no clock");
        }
        final Object stored = store.asMap().compute(key, (k, present) -> (Object) now.getAsLong());
        replaced(key, null, stored);
    }

    /** Puts an entry that concerns this node only, and sends nothing. */
    public void putHere(Object key, Object value) {
        storePut(key, toEntry(value, null));
    }

    /**
     * Puts an entry and sends a removal of its key, also when it replaced nothing here. For a mark
     * that only this node may see, such as Hibernate's lock on an entry that is being changed.
     */
    public void putAndRemoveElsewhere(Object key, Object value) {
        storePut(key, toEntry(value, null));
        if (channel != null) {
            channel.publishRemove(region.getName(), key);
        }
    }

    /**
     * Puts an entry that expires after {@code timeToLive}, in place of the region's time to live
     * and time to idle. The region must allow it ({@link CacheRegion.Builder#perEntryExpiry()}).
     */
    public void put(@Nullable Object key, @Nullable Object value, Duration timeToLive) {
        if (!region.hasPerEntryExpiry()) {
            throw new IllegalStateException(region.getName() + " has no per-entry expiry");
        }
        if (key == null) {
            return;
        }
        if (timeToLive.isNegative() || timeToLive.isZero()) {
            // Already expired: as Ehcache did, don't keep it
            evict(key);
            return;
        }
        final Object stored = toEntry(value, timeToLive);
        replaced(key, storePut(key, stored), stored);
    }

    @Override
    public @Nullable ValueWrapper putIfAbsent(@Nullable Object key, @Nullable Object value) {
        if (key == null) {
            return null;
        }
        final Object stored = toEntry(value, null);
        final Object present = storePutIfAbsent(key, stored);
        if (present == null) {
            replaced(key, null, stored);
        }
        return toValueWrapper(unwrap(present));
    }

    @Override
    public void evict(@Nullable Object key) {
        evictIfPresent(key);
    }

    @Override
    public boolean evictIfPresent(@Nullable Object key) {
        if (key == null) {
            return false;
        }
        final boolean present = storeRemove(key);
        if (channel != null) {
            channel.publishRemove(region.getName(), key);
        }
        return present;
    }

    @Override
    public void clear() {
        clearLocally();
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
     *
     * @return how many entries this node removed from its own cache
     */
    public int evictTagged(Object tag) {
        final int removed = removeTaggedLocally(tag);
        if (channel != null) {
            channel.publishRemoveTagged(region.getName(), tag);
        }
        return removed;
    }

    /** How many tags this node's entries have. */
    int countTags() {
        return tags == null ? 0 : tags.size();
    }

    /** As {@link #evictTagged}, on this node alone: also applies another node's removal by tag. */
    public int removeTaggedLocally(Object tag) {
        if (tags == null) {
            throw new IllegalStateException(region.getName() + " has no tagger");
        }
        int removed = 0;
        for (Object key : tags.keysOf(tag)) {
            if (storeRemove(key)) {
                removed++;
            }
        }
        return removed;
    }

    /** Applies another node's removal. */
    void removeLocally(Object key) {
        storeRemove(key);
    }

    /** Applies another node's clear. */
    void clearLocally() {
        if (tags == null) {
            store.invalidateAll();
        } else {
            // One by one, so that each entry leaves the index together with the store
            for (Object key : store.asMap().keySet()) {
                storeRemove(key);
            }
        }
    }

    // The changes of the store. In a tagged region each one updates the index within Caffeine's
    // atomic operation on the key, so the index has every entry the store has, whatever other
    // threads do to the key.

    private @Nullable Object storePut(Object key, Object stored) {
        if (tags == null) {
            return store.asMap().put(key, stored);
        }
        final Object[] previous = new Object[1];
        store.asMap()
                .compute(
                        key,
                        (k, present) -> {
                            previous[0] = present;
                            if (present != null) {
                                tags.remove(k, unwrap(present));
                            }
                            tags.add(k, unwrap(stored));
                            return stored;
                        });
        return previous[0];
    }

    private @Nullable Object storePutIfAbsent(Object key, Object stored) {
        if (tags == null) {
            return store.asMap().putIfAbsent(key, stored);
        }
        final boolean[] added = new boolean[1];
        final Object present =
                store.asMap()
                        .computeIfAbsent(
                                key,
                                k -> {
                                    added[0] = true;
                                    tags.add(k, unwrap(stored));
                                    return stored;
                                });
        return added[0] ? null : present;
    }

    private boolean storeRemove(Object key) {
        if (tags == null) {
            return store.asMap().remove(key) != null;
        }
        final boolean[] removed = new boolean[1];
        store.asMap()
                .computeIfPresent(
                        key,
                        (k, present) -> {
                            removed[0] = true;
                            tags.remove(k, unwrap(present));
                            return null;
                        });
        return removed[0];
    }

    /** What the store keeps for a value: a region with per-entry expiry wraps it. */
    private Object toEntry(@Nullable Object value, @Nullable Duration timeToLive) {
        final Object stored = toStoreValue(value);
        return region.hasPerEntryExpiry() ? new Expiring(stored, timeToLive) : stored;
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
     * Applies another node's put, of a value in its stored form. In a forward-only region a {@code
     * Long}, such as a Hibernate update timestamp, replaces a {@code Long} only when it is larger,
     * so a copy that arrives late can't move a table's timestamp back. A later write on this node
     * still replaces it. With a {@linkplain #useClock clock}, the time of arrival counts and not
     * the time that was sent.
     */
    void putLocally(Object key, Object value) {
        final LongSupplier now = clock;
        if ((region.isForwardOnly() || now != null) && value instanceof Long) {
            store.asMap()
                    .merge(
                            key,
                            now == null ? value : (Object) now.getAsLong(),
                            (present, copied) ->
                                    present instanceof Long && (Long) present > (Long) copied
                                            ? present
                                            : copied);
        } else {
            storePut(key, value);
        }
    }

    static @Nullable Object unwrap(@Nullable Object stored) {
        return stored instanceof Expiring ? ((Expiring) stored).value : stored;
    }

    /** A value of a region with per-entry expiry, with its own time to live if it has one. */
    static final class Expiring {
        final Object value;
        final @Nullable Duration timeToLive;

        /** Caffeine's clock when the entry was written, for a region's time to live. */
        volatile long writtenAt;

        Expiring(Object value, @Nullable Duration timeToLive) {
            this.value = value;
            this.timeToLive = timeToLive;
        }
    }

    /** The keys of each tag of a region. */
    static final class TagIndex {
        private final EntryTagger tagger;
        private final ConcurrentMap<Object, Set<Object>> keys = new ConcurrentHashMap<>();

        TagIndex(EntryTagger tagger) {
            this.tagger = tagger;
        }

        void add(Object key, @Nullable Object stored) {
            for (Object tag : tagsOf(key, stored)) {
                keys.compute(
                        tag,
                        (t, tagged) -> {
                            final Set<Object> set =
                                    tagged == null ? ConcurrentHashMap.newKeySet() : tagged;
                            set.add(key);
                            return set;
                        });
            }
        }

        void remove(Object key, @Nullable Object stored) {
            for (Object tag : tagsOf(key, stored)) {
                keys.computeIfPresent(
                        tag,
                        (t, tagged) -> {
                            tagged.remove(key);
                            return tagged.isEmpty() ? null : tagged;
                        });
            }
        }

        /** A copy of the tag's keys. */
        List<Object> keysOf(Object tag) {
            final Set<Object> tagged = keys.get(tag);
            return tagged == null ? Collections.emptyList() : new ArrayList<>(tagged);
        }

        /** How many tags have keys. */
        int size() {
            return keys.size();
        }

        private Collection<?> tagsOf(Object key, @Nullable Object stored) {
            return tagger.tagsOf(key, stored == NullValue.INSTANCE ? null : stored);
        }
    }
}
