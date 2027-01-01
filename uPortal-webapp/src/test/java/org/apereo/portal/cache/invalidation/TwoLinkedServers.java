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
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.utils.cache.RegionTaggedCacheEntryPurger;

/**
 * Two servers of a cluster in one JVM, each with every cache of cache-regions.properties. What
 * server A sends waits until the test delivers it to server B, one removal, clear or copy at a
 * time, in the order A sent them. What B sends goes nowhere.
 *
 * <p>The messages are the ones the portal sends, written and read by its {@link
 * InvalidationChannel}. Only JGroups is replaced. The class is in the package of the channel, which
 * keeps its message format to itself.
 */
public final class TwoLinkedServers implements AutoCloseable {

    private static final long WAIT_SECONDS = 30;
    private static final String FENCE = "fence";

    private final UUID origin = UUID.randomUUID();
    private final Wire fromA = new Wire();
    private final Wire toB = new Wire();
    private final InvalidationChannel channelA = new InvalidationChannel(fromA);
    private final InvalidatingCacheManager a;
    private final InvalidatingCacheManager b;
    private long sequence;

    public TwoLinkedServers() {
        a = cacheManager(channelA);
        b = cacheManager(new InvalidationChannel(toB));
    }

    /** The caches of cache-regions.properties, on a server without a cluster. */
    public static InvalidatingCacheManager singleServer() {
        return cacheManager(null);
    }

    public static CacheRegionList regionList() {
        try (InputStream in =
                TwoLinkedServers.class.getResourceAsStream(
                        "/properties/cache-regions.properties")) {
            return CacheRegionList.read(in);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static InvalidatingCacheManager cacheManager(InvalidationChannel channel) {
        final CacheRegionList list = regionList();
        return new InvalidatingCacheManager(
                list.toRegions((region, key, value) -> {}, RegionTaggedCacheEntryPurger::tagsOf),
                channel,
                list.getKeptOnClearAll(),
                Runnable::run);
    }

    public InvalidatingCacheManager a() {
        return a;
    }

    public InvalidatingCacheManager b() {
        return b;
    }

    /** What A sent since the last call, in order. Nothing of it has reached B. */
    public List<Message> drain() {
        // A's sender thread sends in order: once the fence is out, so is all that came before it
        final String fence = UUID.randomUUID().toString();
        channelA.publishRemove(FENCE, fence);
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        final List<Message> messages = new ArrayList<>();
        while (true) {
            for (Invalidation invalidation : fromA.take()) {
                if (!FENCE.equals(invalidation.getRegion())) {
                    messages.add(new Message(invalidation));
                } else if (fence.equals(read(invalidation.getKey()))) {
                    return messages;
                }
            }
            if (System.nanoTime() > end) {
                throw new AssertionError("Server A sent no fence");
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    /** Applies on B all that A sent. */
    public void deliver() {
        drain().forEach(Message::deliver);
    }

    /** Sends what a clear on A sends, after a test emptied A's cache in steps of its own. */
    public void sendClear(String region) {
        channelA.publishClear(region);
    }

    @Override
    public void close() {
        a.close();
        b.close();
    }

    private static Object read(byte[] bytes) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return in.readObject();
        } catch (IOException | ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    /** One removal, clear or copy on its way to B. */
    public final class Message {
        private final Invalidation invalidation;

        Message(Invalidation invalidation) {
            this.invalidation = invalidation;
        }

        public String getRegion() {
            return invalidation.getRegion();
        }

        public boolean isClear() {
            return invalidation.getKind() == Invalidation.Kind.CLEAR;
        }

        public void deliver() {
            toB.receiver.receive(
                    new InvalidationBatch(
                                    origin, ++sequence, Collections.singletonList(invalidation))
                            .encode());
        }

        @Override
        public String toString() {
            return invalidation.toString();
        }
    }

    private static final class Wire implements InvalidationTransport {
        private volatile Receiver receiver;
        private List<Invalidation> sent = new ArrayList<>();

        @Override
        public void start(Receiver receiver) {
            this.receiver = receiver;
        }

        @Override
        public synchronized void send(byte[] batch) throws IOException {
            sent.addAll(InvalidationBatch.decode(batch).getEntries());
        }

        synchronized List<Invalidation> take() {
            final List<Invalidation> taken = sent;
            sent = new ArrayList<>();
            return taken;
        }

        @Override
        public void close() {}
    }
}
