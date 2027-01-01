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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends this node's cache removals and clears to the other nodes, and applies theirs to this node's
 * caches.
 *
 * <p>A writer removes its own entry, queues the invalidation and returns. It never waits for the
 * network or for another node. One thread sends the queue, in the order the invalidations were
 * made, across every region, so another node applies them in that order. When the queue is full,
 * the pending invalidations are replaced by one that empties every region on the other nodes.
 *
 * <p>Each batch carries this node's origin, a random UUID for each start, and a sequence number. A
 * receiver that sees a number skipped empties its caches, as it does when the transport reports
 * that a split cluster merged. Received invalidations are applied to the local caches only and are
 * never sent on.
 */
public final class InvalidationChannel implements AutoCloseable {

    /**
     * The classes a received key, tag or value may contain: {@link ObjectInputFilter} patterns,
     * ending with {@code !*}. They are the JDK's value types, the keys and tags of the portal's
     * replicated caches, and what Hibernate builds its keys from. A key of another class empties
     * its region.
     *
     * <p>A {@link Class} in a key, such as the type of an {@code EntityIdentifier}, needs no
     * pattern when it is an interface or isn't serializable: no stream can create an instance of
     * those.
     */
    public static final String DEFAULT_KEY_FILTER =
            "maxdepth=20;maxbytes=1048576;maxarray=10000;maxrefs=10000;"
                    + "java.lang.*;java.util.*;java.time.*;java.math.*;"
                    + "java.io.Serializable;"
                    + "org.apereo.portal.EntityIdentifier;"
                    + "org.apereo.portal.groups.CompositeEntityIdentifier;"
                    + "org.apereo.portal.groups.CompositeEntityIdentifier$NameImpl;"
                    + "org.apereo.portal.events.aggr.IEventAggregatorStatus$ProcessingType;"
                    + "org.apereo.portal.layout.dlm.FragmentActivator$UserViewKey;"
                    + "org.apereo.portal.utils.cache.CacheKey;"
                    + "org.apereo.portal.utils.cache.CacheKey$*;"
                    + "org.apereo.portal.utils.cache.SimpleCacheEntryTag;"
                    + "org.hibernate.cache.internal.*;org.hibernate.cache.spi.*;"
                    + "org.hibernate.engine.spi.*;org.hibernate.type.**;"
                    + "org.hibernate.engine.jdbc.Size;"
                    + "org.hibernate.engine.jdbc.Size$LobMultiplier;"
                    + "org.hibernate.internal.util.compare.ComparableComparator;"
                    + "org.springframework.cache.interceptor.SimpleKey;"
                    + "org.springframework.cache.support.NullValue;!*";

    public static final int DEFAULT_QUEUE_CAPACITY = 10_000;

    private static final Logger logger = LoggerFactory.getLogger(InvalidationChannel.class);
    private static final long MAX_BACKOFF_MILLIS = 5_000;

    private final InvalidationTransport transport;
    private final int queueCapacity;
    private final ObjectInputFilter keyFilter;
    private final boolean clearOnMerge;
    private final UUID origin = UUID.randomUUID();
    private final Map<UUID, Long> lastSequences = new ConcurrentHashMap<>();

    /** The origins heard from since a merge that emptied nothing, or null if there was none. */
    private volatile @Nullable Set<UUID> heardSinceMerge;

    private final AtomicLong overflows = new AtomicLong();
    private final AtomicLong gaps = new AtomicLong();
    private final ExecutorService mergeClearer =
            Executors.newSingleThreadExecutor(
                    runnable -> {
                        final Thread thread = new Thread(runnable, "uP-CacheMergeClear");
                        thread.setDaemon(true);
                        return thread;
                    });

    private final Object lock = new Object();
    // Guarded by lock
    private final ArrayDeque<Invalidation> pending = new ArrayDeque<>();
    private boolean running;

    /** Whether close() has waited for the sender. A send that fails after that is the last one. */
    private volatile boolean closed;

    // Guarded by lock
    private @Nullable Thread sender;

    private volatile @Nullable InvalidationTarget target;
    // Only the sender thread reads and writes it
    private long sequence;

    public InvalidationChannel(InvalidationTransport transport) {
        this(transport, true);
    }

    /**
     * @param clearOnMerge whether this node empties its caches when a split cluster merges. If not,
     *     it also keeps them when the first invalidations it then gets from a node show that it
     *     missed some: those were sent during the split.
     */
    public InvalidationChannel(InvalidationTransport transport, boolean clearOnMerge) {
        this(transport, DEFAULT_QUEUE_CAPACITY, DEFAULT_KEY_FILTER, clearOnMerge);
    }

    /**
     * @param queueCapacity how many invalidations may wait to be sent before they are replaced by
     *     one that empties every region
     * @param keyFilter the {@link ObjectInputFilter} patterns for received keys, ending with {@code
     *     !*} so that a class the patterns don't name is refused
     */
    public InvalidationChannel(
            InvalidationTransport transport, int queueCapacity, String keyFilter) {
        this(transport, queueCapacity, keyFilter, true);
    }

    private InvalidationChannel(
            InvalidationTransport transport,
            int queueCapacity,
            String keyFilter,
            boolean clearOnMerge) {
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("Queue capacity " + queueCapacity);
        }
        if (!keyFilter.trim().endsWith("!*")) {
            throw new IllegalArgumentException("The key filter must end with !*: " + keyFilter);
        }
        for (String pattern : keyFilter.split(";")) {
            if (allowsEveryClass(pattern.trim())) {
                throw new IllegalArgumentException(
                        "The key filter allows every class (" + pattern + "): " + keyFilter);
            }
        }
        this.transport = transport;
        this.queueCapacity = queueCapacity;
        this.keyFilter = allowingClassValues(keyFilter);
        this.clearOnMerge = clearOnMerge;
    }

    /** Joins the cluster and applies the other nodes' invalidations to {@code target}. */
    void start(InvalidationTarget target) throws Exception {
        synchronized (lock) {
            if (this.target != null) {
                throw new IllegalStateException("Already started");
            }
            this.target = target;
            running = true;
            final Thread thread = new Thread(this::sendLoop, "uP-CacheInvalidationSender");
            thread.setDaemon(true);
            sender = thread;
            thread.start();
        }
        transport.start(
                new InvalidationTransport.Receiver() {
                    @Override
                    public void receive(byte[] batch) {
                        InvalidationChannel.this.receive(batch);
                    }

                    @Override
                    public void membersMerged() {
                        InvalidationChannel.this.membersMerged();
                    }

                    @Override
                    public void batchesMissed() {
                        emptyCaches("Cache invalidations of another server may be lost");
                    }
                });
        logger.info("Cache invalidation channel {} started", origin);
    }

    /** Sends a removal of {@code key}, whether or not this node held it. */
    void publishRemove(String region, Object key) {
        final byte[] serialized = serialize(region, key);
        enqueue(
                serialized == null
                        ? Invalidation.clear(region)
                        : Invalidation.remove(region, serialized));
    }

    /** Sends a removal of the region's entries tagged {@code tag}, on each node. */
    void publishRemoveTagged(String region, Object tag) {
        final byte[] serialized = serialize(region, tag);
        enqueue(
                serialized == null
                        ? Invalidation.clear(region)
                        : Invalidation.removeTagged(region, serialized));
    }

    /**
     * Sends a put to the other nodes, for a {@link ReplicationMode#COPY} region. A value that can't
     * be serialized is sent as a removal of its key.
     */
    void publishCopy(String region, Object key, Object value) {
        final byte[] serializedKey = serialize(region, key);
        if (serializedKey == null) {
            enqueue(Invalidation.clear(region));
            return;
        }
        final byte[] serializedValue = serialize(region, value);
        enqueue(
                serializedValue == null
                        ? Invalidation.remove(region, serializedKey)
                        : Invalidation.copy(region, serializedKey, serializedValue));
    }

    void publishClear(String region) {
        enqueue(Invalidation.clear(region));
    }

    /**
     * How often the queue was full and its invalidations were replaced by a clear of every region.
     */
    public long getOverflows() {
        return overflows.get();
    }

    /** How often a batch from another node skipped a sequence number, so this node cleared. */
    public long getGaps() {
        return gaps.get();
    }

    /** Whether this node is in the cluster and gets the invalidations of the others. */
    public boolean isConnected() {
        synchronized (lock) {
            if (!running) {
                return false;
            }
        }
        return transport.isConnected();
    }

    /** Sends what is queued, waiting at most a few seconds, and leaves the cluster. */
    @Override
    public void close() {
        final Thread thread;
        synchronized (lock) {
            running = false;
            lock.notifyAll();
            thread = sender;
        }
        if (thread != null) {
            try {
                thread.join(TimeUnit.SECONDS.toMillis(5));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            closed = true;
            thread.interrupt();
        }
        mergeClearer.shutdownNow();
        transport.close();
    }

    /** Whether a pattern has no name before its stars, with or without a module. */
    private static boolean allowsEveryClass(String pattern) {
        final String name = pattern.substring(pattern.indexOf('/') + 1);
        return !pattern.startsWith("!")
                && !name.isEmpty()
                && name.chars().allMatch(character -> character == '*');
    }

    /**
     * The filter of the patterns, which also accepts a class that a stream can't create an instance
     * of. A stream checks the class that a {@link Class} value stands for as if it were an object's
     * own, and only the first of the two is possible for such a class. The limits still apply.
     */
    private static ObjectInputFilter allowingClassValues(String patterns) {
        final ObjectInputFilter filter = ObjectInputFilter.Config.createFilter(patterns);
        final ObjectInputFilter limits =
                ObjectInputFilter.Config.createFilter(
                        Arrays.stream(patterns.split(";"))
                                .filter(pattern -> pattern.contains("="))
                                .collect(Collectors.joining(";")));
        return info -> {
            final Class<?> read = info.serialClass();
            if (read == null || read.isArray() || !isOnlyAClassValue(read)) {
                return filter.checkInput(info);
            }
            return limits != null && limits.checkInput(info) == ObjectInputFilter.Status.REJECTED
                    ? ObjectInputFilter.Status.REJECTED
                    : ObjectInputFilter.Status.ALLOWED;
        };
    }

    private static boolean isOnlyAClassValue(Class<?> read) {
        return read.isInterface() || !Serializable.class.isAssignableFrom(read);
    }

    private void enqueue(Invalidation invalidation) {
        synchronized (lock) {
            if (!running) {
                return;
            }
            if (pending.size() >= queueCapacity) {
                // Never wait and never drop a removal: one clear of every region replaces them
                pending.clear();
                pending.add(Invalidation.CLEAR_ALL);
                overflows.incrementAndGet();
            }
            pending.add(invalidation);
            lock.notifyAll();
        }
    }

    private void sendLoop() {
        long backoff = 0;
        while (true) {
            final List<Invalidation> entries;
            synchronized (lock) {
                while (pending.isEmpty() && running) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (pending.isEmpty()) {
                    return;
                }
                entries = new ArrayList<>(pending);
                pending.clear();
            }
            final InvalidationBatch batch = new InvalidationBatch(origin, ++sequence, entries);
            try {
                transport.send(batch.encode());
                backoff = 0;
                logger.debug("Sent batch {}: {}", batch.getSequence(), entries);
            } catch (Exception | Error e) {
                // Whatever went wrong, the sender must go on: an Error here would otherwise stop
                // this node's invalidations for good. The others will see this sequence number
                // skipped, and clear. Send a clear of
                // every region as well, in case nothing else is sent for a while.
                logger.warn(
                        "Failed to send {} cache invalidations, will send a clear",
                        entries.size(),
                        e);
                if (closed) {
                    return;
                }
                synchronized (lock) {
                    pending.addFirst(Invalidation.CLEAR_ALL);
                }
                backoff = Math.min(MAX_BACKOFF_MILLIS, Math.max(100, backoff * 2));
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    private void receive(byte[] bytes) {
        final InvalidationTarget local = target;
        if (local == null) {
            return;
        }
        final InvalidationBatch batch;
        try {
            batch = InvalidationBatch.decode(bytes);
        } catch (IOException e) {
            logger.warn("Unreadable cache invalidation batch: emptying the caches", e);
            local.clearAll();
            return;
        }
        if (batch.getOrigin().equals(origin)) {
            return;
        }
        logger.debug(
                "Received batch {} from {}: {}",
                batch.getSequence(),
                batch.getOrigin(),
                batch.getEntries());
        final Set<UUID> heard = heardSinceMerge;
        final boolean keepOnGap = heard != null && heard.add(batch.getOrigin());
        final Long last = lastSequences.get(batch.getOrigin());
        if (last == null && batch.getSequence() != 1) {
            // The first batch this node sees from that origin, after others it missed, as when
            // this node joined late. Its caches may hold entries those batches removed.
            gaps.incrementAndGet();
            logger.info(
                    "First cache invalidations from {} start at {}: {} the caches",
                    batch.getOrigin(),
                    batch.getSequence(),
                    keepOnGap ? "keeping" : "emptying");
            if (!keepOnGap) {
                local.clearAll();
            }
        }
        if (last != null) {
            if (batch.getSequence() <= last) {
                logger.debug(
                        "Dropped repeated batch {} from {}",
                        batch.getSequence(),
                        batch.getOrigin());
                return;
            }
            if (batch.getSequence() != last + 1) {
                gaps.incrementAndGet();
                logger.warn(
                        "Cache invalidations {} to {} from {} were lost: {} the caches",
                        last + 1,
                        batch.getSequence() - 1,
                        batch.getOrigin(),
                        keepOnGap ? "keeping" : "emptying");
                if (!keepOnGap) {
                    local.clearAll();
                }
            }
        }
        lastSequences.put(batch.getOrigin(), batch.getSequence());
        for (Invalidation invalidation : batch.getEntries()) {
            try {
                apply(local, invalidation);
            } catch (RuntimeException | LinkageError e) {
                // The batch's sequence number is recorded, so a lost entry would never be seen
                // as a gap. Empty what the entry was about in its place.
                logger.warn("Failed to apply {}: emptying in its place", invalidation, e);
                fallBack(local, invalidation);
            }
        }
    }

    private static void fallBack(InvalidationTarget local, Invalidation invalidation) {
        try {
            clearInPlaceOf(local, invalidation);
        } catch (RuntimeException | LinkageError e) {
            logger.warn("Failed to empty the region of {}: emptying the caches", invalidation, e);
            local.clearAll();
        }
    }

    private void apply(InvalidationTarget local, Invalidation invalidation) {
        switch (invalidation.getKind()) {
            case REMOVE:
                final Object key = deserialize(invalidation.getRegion(), invalidation.getKey());
                if (key == null) {
                    clearInPlaceOf(local, invalidation);
                } else {
                    local.remove(invalidation.getRegion(), key);
                }
                break;
            case REMOVE_TAGGED:
                final Object tag = deserialize(invalidation.getRegion(), invalidation.getKey());
                if (tag == null) {
                    clearInPlaceOf(local, invalidation);
                } else {
                    local.removeTagged(invalidation.getRegion(), tag);
                }
                break;
            case COPY:
                final Object copiedKey =
                        deserialize(invalidation.getRegion(), invalidation.getKey());
                final Object copiedValue =
                        copiedKey == null
                                ? null
                                : deserialize(invalidation.getRegion(), invalidation.getValue());
                if (copiedKey == null || copiedValue == null) {
                    clearInPlaceOf(local, invalidation);
                } else {
                    local.put(invalidation.getRegion(), copiedKey, copiedValue);
                }
                break;
            case CLEAR:
                local.clear(invalidation.getRegion());
                break;
            default:
                local.clearAll();
                break;
        }
    }

    /**
     * Empties what an entry that can't be applied was about: its region, or every region for a
     * clear of every region or a region that copies. A copy region holds Hibernate's update
     * timestamps, where a missing entry reads as "table unchanged", so emptying it alone would
     * leave the query results it guards looking current.
     */
    private static void clearInPlaceOf(InvalidationTarget local, Invalidation invalidation) {
        if (invalidation.getKind() == Invalidation.Kind.CLEAR_ALL
                || invalidation.getKind() == Invalidation.Kind.COPY
                || local.copies(invalidation.getRegion())) {
            local.clearAll();
        } else {
            local.clear(invalidation.getRegion());
        }
    }

    private void membersMerged() {
        if (!clearOnMerge) {
            logger.info("The cluster merged after a split: keeping the caches, as configured");
            heardSinceMerge = ConcurrentHashMap.newKeySet();
            return;
        }
        emptyCaches("The cluster merged after a split");
    }

    private void emptyCaches(String reason) {
        final InvalidationTarget local = target;
        if (local == null || mergeClearer.isShutdown()) {
            return;
        }
        // Off the transport's thread, which must not wait for the caches
        mergeClearer.execute(
                () -> {
                    logger.info("{}: emptying the caches on this node", reason);
                    local.clearAll();
                });
    }

    /** The key's Java serialized form, or null if it can't be serialized. */
    private static byte @Nullable [] serialize(String region, Object key) {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(key);
        } catch (IOException e) {
            logger.warn(
                    "Can't serialize a key of {} ({}): the other nodes clear the region",
                    region,
                    key.getClass().getName(),
                    e);
            return null;
        }
        return bytes.toByteArray();
    }

    /** A received key, tag or value, or null if this node can't or may not read it. */
    @SuppressFBWarnings(
            value = "OBJECT_DESERIALIZATION",
            justification =
                    "The stream reads keys only through keyFilter: an allow-list of classes that"
                            + " must end in !*, with limits on depth, size, array length and"
                            + " references, checked before any object is created"
                            + " (InvalidationChannelTest). Any failure clears the region")
    private @Nullable Object deserialize(String region, byte[] bytes) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            in.setObjectInputFilter(keyFilter);
            return in.readObject();
        } catch (Exception | LinkageError | OutOfMemoryError | StackOverflowError e) {
            logger.warn(
                    "Can't read a key or value of {}: removing it or clearing the region",
                    region,
                    e);
            return null;
        }
    }
}
