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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.jgroups.JChannel;
import org.jgroups.View;
import org.jgroups.protocols.DISCARD;
import org.jgroups.protocols.FRAG2;
import org.jgroups.protocols.MERGE3;
import org.jgroups.protocols.MFC;
import org.jgroups.protocols.RSVP;
import org.jgroups.protocols.SHARED_LOOPBACK;
import org.jgroups.protocols.SHARED_LOOPBACK_PING;
import org.jgroups.protocols.UNICAST3;
import org.jgroups.protocols.pbcast.GMS;
import org.jgroups.protocols.pbcast.NAKACK2;
import org.jgroups.protocols.pbcast.STABLE;
import org.jspecify.annotations.Nullable;

/**
 * One node of a cluster in this JVM: a JGroups channel over the shared loopback transport, an
 * {@link InvalidationChannel} and an {@link InvalidatingCacheManager}. Its transport records every
 * batch it receives and can hold one, as a slow node would.
 */
final class TestNode implements AutoCloseable {

    static final long WAIT_SECONDS = 30;

    /** Flow control credits: small, so a held receiver stops the sender quickly. */
    static final long MAX_CREDITS = 20_000;

    final String name;
    final JChannel jchannel;
    final InvalidationChannel channel;
    final InvalidatingCacheManager caches;
    final Wire wire;

    TestNode(String name, String cluster, Collection<CacheRegion> regions, int queueCapacity)
            throws Exception {
        this.name = name;
        jchannel =
                new JChannel(
                        new SHARED_LOOPBACK(),
                        new DISCARD(),
                        new SHARED_LOOPBACK_PING(),
                        new MERGE3()
                                .setValue("min_interval", 500L)
                                .setValue("max_interval", 1000L)
                                .setValue("check_interval", 1500L),
                        new NAKACK2().setValue("use_mcast_xmit", false),
                        new UNICAST3(),
                        new STABLE(),
                        new GMS()
                                .setValue("join_timeout", 1000L)
                                .setValue("print_local_addr", false),
                        new MFC()
                                .setValue("max_credits", MAX_CREDITS)
                                .setValue("min_threshold", 0.4),
                        new FRAG2().setValue("frag_size", 8000),
                        new RSVP().setTimeout(5_000).setResendInterval(500));
        jchannel.setName(name);
        wire = new Wire(new JGroupsInvalidationTransport(jchannel, cluster));
        channel =
                new InvalidationChannel(
                        wire, queueCapacity, InvalidationChannel.DEFAULT_KEY_FILTER);
        caches =
                new InvalidatingCacheManager(
                        regions, channel, Collections.emptySet(), Runnable::run);
    }

    InvalidatingCache cache(String region) {
        final InvalidatingCache cache = caches.getCache(region);
        if (cache == null) {
            throw new AssertionError(name + " has no region " + region);
        }
        return cache;
    }

    boolean holds(String region, Object key) {
        return cache(region).getNativeCache().getIfPresent(key) != null;
    }

    View view() {
        return jchannel.getView();
    }

    DISCARD discard() {
        return (DISCARD) jchannel.getProtocolStack().findProtocol(DISCARD.class);
    }

    GMS gms() {
        return (GMS) jchannel.getProtocolStack().findProtocol(GMS.class);
    }

    @Override
    public void close() {
        wire.release();
        caches.close();
    }

    /** Waits until each node sees all of them in its view. */
    static void awaitView(TestNode... nodes) {
        await(
                "a view of " + nodes.length + " members",
                () -> {
                    for (TestNode node : nodes) {
                        final View view = node.view();
                        if (view == null || view.size() != nodes.length) {
                            return false;
                        }
                    }
                    return true;
                });
    }

    static void await(String what, BooleanSupplier condition) {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("Timed out waiting for " + what);
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    /** A received entry, with its key read back. */
    static final class Received {
        final Invalidation.Kind kind;
        final String region;
        final @Nullable Object key;

        Received(Invalidation.Kind kind, String region, @Nullable Object key) {
            this.kind = kind;
            this.region = region;
            this.key = key;
        }

        @Override
        public String toString() {
            return kind + " " + region + (key == null ? "" : " " + key);
        }
    }

    /**
     * The node's transport: records each batch it receives, after the node applied it, and can hold
     * a batch before the node applies it.
     */
    static final class Wire implements InvalidationTransport {
        private final JGroupsInvalidationTransport transport;
        final List<List<Received>> received = new CopyOnWriteArrayList<>();
        final List<String> checkFailures = new CopyOnWriteArrayList<>();
        private volatile int holdBatch = -1;
        private final CountDownLatch held = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile @Nullable Runnable afterEachBatch;
        private volatile int holdSend = -1;
        private final AtomicInteger sent = new AtomicInteger();
        private final CountDownLatch sendHeld = new CountDownLatch(1);
        private final CountDownLatch sendRelease = new CountDownLatch(1);
        final AtomicInteger merges = new AtomicInteger();
        final AtomicInteger missed = new AtomicInteger();

        Wire(JGroupsInvalidationTransport transport) {
            this.transport = transport;
        }

        JGroupsInvalidationTransport transport() {
            return transport;
        }

        /** Holds the batch with this index (0 for the first) until {@link #release()}. */
        void holdBatch(int index) {
            holdBatch = index;
        }

        boolean awaitHeld() throws InterruptedException {
            return held.await(WAIT_SECONDS, TimeUnit.SECONDS);
        }

        void release() {
            release.countDown();
            sendRelease.countDown();
        }

        /** Holds this node's send of the batch with this index until {@link #release()}. */
        void holdSend(int index) {
            holdSend = index;
        }

        boolean awaitSendHeld() throws InterruptedException {
            return sendHeld.await(WAIT_SECONDS, TimeUnit.SECONDS);
        }

        /** Runs after the node applied each batch, on the receiving thread. */
        void afterEachBatch(Runnable check) {
            afterEachBatch = check;
        }

        List<Received> entries() {
            final List<Received> all = new ArrayList<>();
            for (List<Received> batch : received) {
                all.addAll(batch);
            }
            return all;
        }

        @Override
        public void start(Receiver receiver) throws Exception {
            transport.start(
                    new Receiver() {
                        @Override
                        public void receive(byte[] batch) {
                            if (received.size() == holdBatch) {
                                held.countDown();
                                try {
                                    release.await();
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                }
                            }
                            receiver.receive(batch);
                            received.add(read(batch));
                            final Runnable check = afterEachBatch;
                            if (check != null) {
                                try {
                                    check.run();
                                } catch (AssertionError e) {
                                    checkFailures.add(e.getMessage());
                                }
                            }
                        }

                        @Override
                        public void batchesMissed() {
                            missed.incrementAndGet();
                            receiver.batchesMissed();
                        }

                        @Override
                        public void membersMerged() {
                            merges.incrementAndGet();
                            receiver.membersMerged();
                        }
                    });
        }

        @Override
        public void send(byte[] batch) throws Exception {
            if (sent.getAndIncrement() == holdSend) {
                sendHeld.countDown();
                sendRelease.await();
            }
            transport.send(batch);
        }

        @Override
        public void close() {
            transport.close();
        }

        private static List<Received> read(byte[] bytes) {
            try {
                final List<Received> entries = new ArrayList<>();
                for (Invalidation entry : InvalidationBatch.decode(bytes).getEntries()) {
                    Object key = null;
                    if (entry.getKind() == Invalidation.Kind.REMOVE) {
                        try (ObjectInputStream in =
                                new ObjectInputStream(new ByteArrayInputStream(entry.getKey()))) {
                            key = in.readObject();
                        }
                    }
                    entries.add(new Received(entry.getKind(), entry.getRegion(), key));
                }
                return entries;
            } catch (IOException | ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        }
    }

    static Set<String> none() {
        return Collections.emptySet();
    }
}
