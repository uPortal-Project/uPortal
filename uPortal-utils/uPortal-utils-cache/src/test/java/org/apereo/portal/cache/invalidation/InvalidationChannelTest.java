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

import static org.apereo.portal.cache.invalidation.TestNode.await;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamConstants;
import java.io.Serializable;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the channel does with batches that don't arrive as they should, and with bad keys. */
public class InvalidationChannelTest {

    private final Recorder target = new Recorder();
    private final FakeTransport transport = new FakeTransport();
    private final UUID other = UUID.randomUUID();
    private InvalidationChannel channel;

    @BeforeEach
    public void start() throws Exception {
        channel =
                new InvalidationChannel(
                        transport,
                        InvalidationChannel.DEFAULT_QUEUE_CAPACITY,
                        InvalidationChannel.DEFAULT_KEY_FILTER.replace(
                                ";!*", ";" + FailsWhenRead.class.getName() + ";!*"));
        channel.start(target);
    }

    @AfterEach
    public void close() {
        channel.close();
    }

    private void receive(long sequence, Invalidation... entries) {
        transport
                .receiver()
                .receive(new InvalidationBatch(other, sequence, Arrays.asList(entries)).encode());
    }

    private static Invalidation remove(String region, Object key) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(key);
        }
        return Invalidation.remove(region, bytes.toByteArray());
    }

    private static Invalidation removeTagged(String region, Object tag) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(tag);
        }
        return Invalidation.removeTagged(region, bytes.toByteArray());
    }

    private static Invalidation copy(String region, Object key, Object value) throws IOException {
        return Invalidation.copy(region, bytes(key), bytes(value));
    }

    private static byte[] bytes(Object object) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(object);
        }
        return bytes.toByteArray();
    }

    @Test
    public void entriesAreAppliedInOrder() throws Exception {
        receive(
                1,
                remove("r", "a"),
                Invalidation.clear("s"),
                removeTagged("r", "t"),
                copy("r", "c", 7L),
                remove("r", "b"),
                Invalidation.CLEAR_ALL);
        assertEquals(
                Arrays.asList(
                        "remove r a",
                        "clear s",
                        "removeTagged r t",
                        "put r c=7",
                        "remove r b",
                        "clearAll"),
                target.calls);
    }

    @Test
    public void aGapInTheSequenceEmptiesTheCaches() throws Exception {
        receive(1, remove("r", "a"));
        receive(2, remove("r", "b"));
        receive(4, remove("r", "d"));

        assertEquals(
                Arrays.asList("remove r a", "remove r b", "clearAll", "remove r d"), target.calls);
        assertEquals(1, channel.getGaps());
    }

    @Test
    public void aRepeatedBatchIsDropped() throws Exception {
        receive(1, remove("r", "a"));
        receive(1, remove("r", "a"));
        receive(2, remove("r", "b"));

        assertEquals(Arrays.asList("remove r a", "remove r b"), target.calls);
        assertEquals(0, channel.getGaps());
    }

    @Test
    public void anUnreadableBatchEmptiesTheCaches() {
        transport.receiver().receive(new byte[] {9, 1, 2});
        assertEquals(Collections.singletonList("clearAll"), target.calls);
    }

    @Test
    public void aKeyOfAClassTheFilterRefusesClearsItsRegion() throws Exception {
        receive(1, remove("r", URI.create("urn:refused")), remove("r", "allowed"));
        assertEquals(Arrays.asList("clear r", "remove r allowed"), target.calls);
    }

    @Test
    public void aKeyThatCannotBeSerializedIsSentAsAClearOfItsRegion() throws Exception {
        channel.publishRemove("r", new Object());
        await("a batch was sent", () -> !transport.sent.isEmpty());
        assertEquals(
                Collections.singletonList(Invalidation.clear("r")),
                InvalidationBatch.decode(transport.sent.get(0)).getEntries());
    }

    @Test
    public void aFailedSendIsFollowedByAClearOfEveryRegion() throws Exception {
        transport.failures.set(1);
        channel.publishRemove("r", "a");
        await("the second attempt was sent", () -> !transport.sent.isEmpty());

        final InvalidationBatch batch = InvalidationBatch.decode(transport.sent.get(0));
        assertEquals(2, batch.getSequence(), "the failed batch used number 1");
        assertEquals(Collections.singletonList(Invalidation.CLEAR_ALL), batch.getEntries());
    }

    @Test
    public void aBatchFromItselfIsIgnored() throws Exception {
        channel.publishRemove("r", "a");
        await("a batch was sent", () -> !transport.sent.isEmpty());
        transport.receiver().receive(transport.sent.get(0));
        assertTrue(target.calls.isEmpty());
    }

    @Test
    public void aMergeEmptiesTheCaches() {
        transport.receiver().membersMerged();
        await(
                "the caches were emptied",
                () -> target.calls.equals(Collections.singletonList("clearAll")));
    }

    @Test
    public void aBatchRoundTrips() throws Exception {
        final InvalidationBatch batch =
                new InvalidationBatch(
                        other,
                        42,
                        Arrays.asList(
                                remove("r", "a"),
                                Invalidation.clear("s"),
                                removeTagged("r", "t"),
                                copy("r", "c", 7L),
                                Invalidation.CLEAR_ALL));
        final InvalidationBatch read = InvalidationBatch.decode(batch.encode());
        assertEquals(other, read.getOrigin());
        assertEquals(42, read.getSequence());
        assertEquals(batch.getEntries(), read.getEntries());
    }

    @Test
    public void aRestartedNodeIsCountedFromOneWithoutAGap() throws Exception {
        receive(1, remove("r", "a"));
        receive(2, remove("r", "b"));
        final UUID restarted = UUID.randomUUID();
        transport
                .receiver()
                .receive(
                        new InvalidationBatch(restarted, 1, Arrays.asList(remove("r", "c")))
                                .encode());
        transport
                .receiver()
                .receive(
                        new InvalidationBatch(restarted, 2, Arrays.asList(remove("r", "d")))
                                .encode());

        assertEquals(
                Arrays.asList("remove r a", "remove r b", "remove r c", "remove r d"),
                target.calls);
        assertEquals(0, channel.getGaps());
    }

    @Test
    public void aKeyOfAClassOutsideTheFilterIsNeverInstantiated() throws Exception {
        channel.close();
        channel = new InvalidationChannel(transport, 10, "java.lang.*;!*");
        channel.start(target);
        Tripwire.reads.set(0);

        receive(1, remove("r", new Tripwire()), remove("r", "allowed"));

        assertEquals(0, Tripwire.reads.get());
        assertEquals(Arrays.asList("clear r", "remove r allowed"), target.calls);
    }

    @Test
    public void aClassInAKeyIsReadWhenNoStreamCanCreateOne() throws Exception {
        receive(1, remove("r", new Object[] {Comparator.class, Thread.class, "k"}));
        receive(2, remove("r", new Object[] {Tripwire.class, "k"}));

        assertEquals(2, target.calls.size());
        assertTrue(target.calls.get(0).startsWith("remove r "), target.calls.get(0));
        assertEquals("clear r", target.calls.get(1), "a serializable class needs a pattern");
    }

    @Test
    public void aClassInAKeyDoesNotLiftTheLimits() throws Exception {
        receive(1, remove("r", nested(20, "k")));
        receive(2, remove("r", nested(20, Comparator.class)));

        assertEquals(2, target.calls.size());
        assertTrue(target.calls.get(0).startsWith("remove r "), target.calls.get(0));
        assertEquals("clear r", target.calls.get(1), "the class is at depth 21");
    }

    private static Object nested(int arrays, Object value) {
        Object key = value;
        for (int i = 0; i < arrays; i++) {
            key = new Object[] {key};
        }
        return key;
    }

    /** Written by hand, without the superclass that the filter would refuse. */
    @Test
    public void aProxyInAKeyIsRefused() throws Exception {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(ObjectStreamConstants.STREAM_MAGIC);
        out.writeShort(ObjectStreamConstants.STREAM_VERSION);
        out.writeByte(ObjectStreamConstants.TC_OBJECT);
        out.writeByte(ObjectStreamConstants.TC_PROXYCLASSDESC);
        out.writeInt(1);
        out.writeUTF(Comparator.class.getName());
        out.writeByte(ObjectStreamConstants.TC_ENDBLOCKDATA);
        out.writeByte(ObjectStreamConstants.TC_NULL);

        receive(1, Invalidation.remove("r", bytes.toByteArray()));

        assertEquals(Arrays.asList("clear r"), target.calls);
    }

    /** Counts how often a stream reads one. */
    static final class Tripwire implements Serializable {
        private static final long serialVersionUID = 1L;
        static final AtomicInteger reads = new AtomicInteger();

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            reads.incrementAndGet();
        }
    }

    @Test
    public void anEntryThatFailsIsReplacedByAClearAndTheRestOfTheBatchIsApplied() throws Exception {
        receive(1, removeTagged("r", "fails"), remove("r", "k"));
        receive(2, remove("s", new FailsWhenRead()), remove("s", "k"));

        assertEquals(Arrays.asList("clear r", "remove r k", "clear s", "remove s k"), target.calls);
        assertEquals(0, channel.getGaps());
    }

    /**
     * In a copy region, which holds Hibernate's update timestamps, a missing entry reads as "table
     * unchanged". An entry for it that can't be applied empties every region, so the query results
     * the timestamps guard go too.
     */
    @Test
    public void anEntryOfACopyRegionThatFailsEmptiesEveryRegion() throws Exception {
        receive(1, copy("timestamps", "table", new FailsWhenRead()), remove("r", "k"));
        receive(2, copy("timestamps", new FailsWhenRead(), 1L));
        receive(3, remove("timestamps", new FailsWhenRead()));
        receive(4, removeTagged("timestamps", "fails"));

        assertEquals(
                Arrays.asList("clearAll", "remove r k", "clearAll", "clearAll", "clearAll"),
                target.calls);
    }

    @Test
    public void aFirstBatchThatDoesNotStartAtOneEmptiesTheCaches() throws Exception {
        receive(5, remove("r", "e"));

        assertEquals(Arrays.asList("clearAll", "remove r e"), target.calls);
        assertEquals(1, channel.getGaps());
    }

    @Test
    public void aKeyOverTheFilterLimitsClearsItsRegion() throws Exception {
        receive(1, remove("r", new long[20_000]), remove("r", "k"));
        assertEquals(Arrays.asList("clear r", "remove r k"), target.calls);
    }

    /** With the clear on a merge turned off, what was sent during the split is let go as well. */
    @Test
    public void aMergeThatKeepsTheCachesAlsoAcceptsTheGapItLeft() throws Exception {
        channel.close();
        channel = new InvalidationChannel(transport, false);
        channel.start(target);
        receive(1, remove("r", "a"));

        transport.receiver().membersMerged();
        receive(5, remove("r", "b"));
        assertEquals(Arrays.asList("remove r a", "remove r b"), target.calls);

        receive(7, remove("r", "c"));
        assertEquals(
                Arrays.asList("remove r a", "remove r b", "clearAll", "remove r c"),
                target.calls,
                "a later gap is a loss of its own");
    }

    /** In a portal that is undeployed, a sender that went on would open the closed pool again. */
    @Test
    public void theSenderEndsAfterACloseAlsoWhenItsSendsFail() throws Exception {
        channel.close();
        final AtomicInteger sendsAfterTheClose = new AtomicInteger();
        final AtomicBoolean closed = new AtomicBoolean();
        final AtomicBoolean first = new AtomicBoolean(true);
        final InvalidationTransport failing =
                new InvalidationTransport() {
                    @Override
                    public void start(Receiver receiver) {}

                    @Override
                    public void send(byte[] batch) throws IOException {
                        if (closed.get()) {
                            sendsAfterTheClose.incrementAndGet();
                        }
                        try {
                            // The first one hangs until the channel interrupts it. As some
                            // connection pools do, this takes the interrupt away.
                            Thread.sleep(first.getAndSet(false) ? 20_000 : 0);
                        } catch (InterruptedException e) {
                            // Taken away
                        }
                        throw new IOException("The test lets every send fail");
                    }

                    @Override
                    public void close() {
                        closed.set(true);
                    }
                };
        channel = new InvalidationChannel(failing);
        channel.start(target);
        channel.publishClear("r");
        channel.close();
        Thread.sleep(2_000);
        assertTrue(sendsAfterTheClose.get() <= 1, "Sends: " + sendsAfterTheClose);
    }

    /** Another server can go while this one ends. */
    @Test
    public void aReportAfterTheCloseIsIgnored() {
        channel.close();
        transport.receiver().batchesMissed();
        assertEquals(Collections.emptyList(), target.calls);
    }

    /** The site's option is for a split that healed. */
    @Test
    public void missedBatchesEmptyTheCachesAlsoWhenAMergeKeepsThem() throws Exception {
        channel.close();
        channel = new InvalidationChannel(transport, false);
        channel.start(target);
        transport.receiver().batchesMissed();
        await(
                "the caches were emptied",
                () -> target.calls.equals(Collections.singletonList("clearAll")));
    }

    @Test
    public void aKeyFilterMustNotAllowEveryClass() {
        for (String pattern : Arrays.asList("*", "**", "java.base/*", " * ")) {
            try {
                new InvalidationChannel(transport, 10, "java.lang.*;" + pattern + ";!*");
                fail(pattern);
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("every class"));
            }
        }
    }

    @Test
    public void aKeyFilterMustRefuseWhatItDoesNotName() {
        try {
            new InvalidationChannel(transport, 10, "java.lang.*");
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("!*"));
        }
    }

    /** A key class the filter allows, whose reading fails with an unchecked exception. */
    static final class FailsWhenRead implements Serializable {
        private static final long serialVersionUID = 1L;

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            throw new IllegalStateException("seeded failure while reading");
        }
    }

    private static final class Recorder implements InvalidationTarget {
        final List<String> calls = new CopyOnWriteArrayList<>();

        @Override
        public void remove(String region, Object key) {
            calls.add("remove " + region + " " + key);
        }

        @Override
        public boolean copies(String region) {
            return "timestamps".equals(region);
        }

        @Override
        public void put(String region, Object key, Object value) {
            calls.add("put " + region + " " + key + "=" + value);
        }

        @Override
        public void removeTagged(String region, Object tag) {
            if ("fails".equals(tag)) {
                throw new IllegalStateException("seeded failure in the target");
            }
            calls.add("removeTagged " + region + " " + tag);
        }

        @Override
        public void clear(String region) {
            calls.add("clear " + region);
        }

        @Override
        public void clearAll() {
            calls.add("clearAll");
        }
    }

    private static final class FakeTransport implements InvalidationTransport {
        final List<byte[]> sent = new CopyOnWriteArrayList<>();
        final AtomicInteger failures = new AtomicInteger();
        private @Nullable Receiver receiver;

        Receiver receiver() {
            if (receiver == null) {
                throw new AssertionError("not started");
            }
            return receiver;
        }

        @Override
        public void start(Receiver receiver) {
            this.receiver = receiver;
        }

        @Override
        public void send(byte[] batch) throws IOException {
            if (failures.getAndDecrement() > 0) {
                throw new IOException("seeded send failure");
            }
            sent.add(batch);
        }

        @Override
        public void close() {}
    }
}
