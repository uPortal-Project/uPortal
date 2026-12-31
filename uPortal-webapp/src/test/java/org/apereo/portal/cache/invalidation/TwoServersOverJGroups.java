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

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.apereo.portal.utils.cache.RegionTaggedCacheEntryPurger;
import org.jgroups.JChannel;
import org.jgroups.protocols.FRAG2;
import org.jgroups.protocols.SHARED_LOOPBACK;
import org.jgroups.protocols.SHARED_LOOPBACK_PING;
import org.jgroups.protocols.UNICAST3;
import org.jgroups.protocols.pbcast.GMS;
import org.jgroups.protocols.pbcast.NAKACK2;
import org.jgroups.protocols.pbcast.STABLE;

/**
 * Two servers of a cluster in one JVM, each with every cache of cache-regions.properties and a
 * JGroups channel. Server B gets what A sends at once, but applies it only in {@link #deliver()},
 * as a slow network would have it. A applies what B sends when it arrives.
 */
public final class TwoServersOverJGroups implements AutoCloseable {

    private static final String FENCE = "fence";

    private final Held toB;
    private final InvalidationChannel channelA;
    private final InvalidatingCacheManager a;
    private final InvalidatingCacheManager b;

    public TwoServersOverJGroups() throws Exception {
        final String cluster = "two-servers-" + UUID.randomUUID();
        final JChannel jgroupsA = channel("A");
        final JChannel jgroupsB = channel("B");
        channelA = new InvalidationChannel(new JGroupsInvalidationTransport(jgroupsA, cluster));
        toB = new Held(new JGroupsInvalidationTransport(jgroupsB, cluster));
        a = cacheManager(channelA);
        b = cacheManager(new InvalidationChannel(toB));
        await(
                "a view of two members",
                () -> jgroupsA.getView().size() == 2 && jgroupsB.getView().size() == 2);
    }

    private static JChannel channel(String name) throws Exception {
        final JChannel channel =
                new JChannel(
                        new SHARED_LOOPBACK(),
                        new SHARED_LOOPBACK_PING(),
                        new NAKACK2().setValue("use_mcast_xmit", false),
                        new UNICAST3(),
                        new STABLE(),
                        new GMS()
                                .setValue("join_timeout", 1000L)
                                .setValue("print_local_addr", false),
                        new FRAG2().setValue("frag_size", 8000));
        channel.setName(name);
        return channel;
    }

    private static InvalidatingCacheManager cacheManager(InvalidationChannel channel) {
        final CacheRegionList list = TwoLinkedServers.regionList();
        return new InvalidatingCacheManager(
                list.toRegions((region, key, value) -> {}, RegionTaggedCacheEntryPurger::tagsOf),
                channel,
                list.getKeptOnClearAll());
    }

    public InvalidatingCacheManager a() {
        return a;
    }

    public InvalidatingCacheManager b() {
        return b;
    }

    /** Waits until all that A sent has arrived at B, and applies it there. */
    public void deliver() {
        // A sends in order: once the fence is there, so is all that came before it
        final int fences = toB.fences();
        channelA.publishClear(FENCE);
        await("A's messages", () -> toB.fences() > fences);
        toB.apply();
    }

    @Override
    public void close() {
        a.close();
        b.close();
    }

    private static void await(String what, BooleanSupplier condition) {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("Timed out waiting for " + what);
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    /** Keeps the batches that arrive until the test applies them. */
    private static final class Held implements InvalidationTransport {
        private final InvalidationTransport transport;
        private final Deque<byte[]> batches = new ArrayDeque<>();
        private Receiver receiver;
        private int fences;

        Held(InvalidationTransport transport) {
            this.transport = transport;
        }

        @Override
        public void start(Receiver receiver) throws Exception {
            this.receiver = receiver;
            transport.start(
                    new Receiver() {
                        @Override
                        public void receive(byte[] batch) {
                            hold(batch);
                        }

                        @Override
                        public void batchesMissed() {
                            receiver.batchesMissed();
                        }

                        @Override
                        public void membersMerged() {
                            receiver.membersMerged();
                        }
                    });
        }

        private synchronized void hold(byte[] batch) {
            batches.add(batch);
            try {
                for (Invalidation entry : InvalidationBatch.decode(batch).getEntries()) {
                    if (FENCE.equals(entry.getRegion())) {
                        fences++;
                    }
                }
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }

        synchronized int fences() {
            return fences;
        }

        synchronized void apply() {
            while (!batches.isEmpty()) {
                receiver.receive(batches.remove());
            }
        }

        @Override
        public void send(byte[] batch) throws Exception {
            transport.send(batch);
        }

        @Override
        public void close() {
            transport.close();
        }
    }
}
