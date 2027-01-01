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
import static org.apereo.portal.cache.invalidation.TestNode.awaitView;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.jgroups.View;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.cache.Cache;

/**
 * The guarantees of the invalidation channel, on two or three nodes in this JVM that talk over a
 * real JGroups stack (the shared loopback transport, {@code NAKACK2}, {@code GMS}, {@code MERGE3}
 * and flow control).
 *
 * <p>Where a test checks that something was not sent, node A first sends a removal of a fence key
 * and the test waits until node B recorded it. A batch sent before the fence has then arrived.
 */
// A writer that waits, or a node that hangs, fails the test in place of hanging the build
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class InvalidationClusterTest {

    private static final String REMOVALS = "removals";
    private static final String INVALIDATE = "invalidate";
    private static final String LOCAL = "local";
    private static final String FENCE = "fence";
    private static final String TAGGED = "tagged";
    private static final String COPY = "copy";

    private final String cluster = "invalidation-test-" + UUID.randomUUID();
    private final List<TestNode> nodes = new ArrayList<>();

    @AfterEach
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void closeNodes() {
        for (TestNode node : nodes) {
            node.close();
        }
    }

    private TestNode node(String name) throws Exception {
        return node(name, InvalidationChannel.DEFAULT_QUEUE_CAPACITY);
    }

    private TestNode node(String name, int queueCapacity) throws Exception {
        final TestNode node =
                new TestNode(
                        name,
                        cluster,
                        Arrays.asList(
                                CacheRegion.named(REMOVALS)
                                        .maximumSize(100_000)
                                        .replication(ReplicationMode.REMOVALS)
                                        .build(),
                                CacheRegion.named(INVALIDATE)
                                        .maximumSize(100_000)
                                        .replication(ReplicationMode.INVALIDATE)
                                        .build(),
                                CacheRegion.named(LOCAL).build(),
                                CacheRegion.named(FENCE)
                                        .replication(ReplicationMode.REMOVALS)
                                        .build(),
                                CacheRegion.named(COPY)
                                        .replication(ReplicationMode.COPY)
                                        .forwardOnly()
                                        .build(),
                                // Keys "person:entry", tagged by person
                                CacheRegion.named(TAGGED)
                                        .replication(ReplicationMode.REMOVALS)
                                        .taggedBy(
                                                (key, value) ->
                                                        Collections.singleton(
                                                                ((String) key).split(":")[0]))
                                        .build()),
                        queueCapacity);
        nodes.add(node);
        return node;
    }

    /** Node A removes a fence key and waits until B recorded it: what A sent before has arrived. */
    private static void fence(TestNode a, TestNode b) {
        final String key = "fence-" + UUID.randomUUID();
        b.cache(FENCE).put(key, "x");
        a.cache(FENCE).evict(key);
        // The wire records a batch after the node applied it
        await(
                b.name + " applied the fence",
                () -> b.wire.entries().stream().anyMatch(received -> key.equals(received.key)));
    }

    @Test
    public void aPutOfANewKeyStaysOnItsNode() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);

        for (String region : Arrays.asList(REMOVALS, INVALIDATE, LOCAL)) {
            a.cache(region).put("new", "a");
        }
        fence(a, b);

        for (String region : Arrays.asList(REMOVALS, INVALIDATE, LOCAL)) {
            assertFalse(b.holds(region, "new"), region + " on B");
            assertTrue(a.holds(region, "new"), region + " on A");
        }
        assertEquals(1, b.wire.entries().size(), "B received only the fence");
    }

    @Test
    public void aPutThatReplacesAnEntryRemovesItOnTheOtherNodes() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        a.cache(INVALIDATE).put("k", "old");
        b.cache(INVALIDATE).put("k", "old");

        a.cache(INVALIDATE).put("k", "new");

        await("B removed the replaced entry", () -> !b.holds(INVALIDATE, "k"));
        assertEquals("new", a.cache(INVALIDATE).get("k").get());
    }

    @Test
    public void aRemovalsOnlyRegionKeepsReplacingPutsLocal() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        a.cache(REMOVALS).put("k", "old");
        b.cache(REMOVALS).put("k", "old");

        a.cache(REMOVALS).put("k", "new");
        fence(a, b);

        assertEquals("old", b.cache(REMOVALS).get("k").get());
    }

    @Test
    public void aLocalRegionSendsNothing() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(LOCAL).put("k", "b");

        a.cache(LOCAL).evict("k");
        a.cache(LOCAL).clear();
        fence(a, b);

        assertTrue(b.holds(LOCAL, "k"));
        assertEquals(1, b.wire.entries().size(), "B received only the fence");
    }

    @Test
    public void aRemovalOfAKeyTheSenderDoesNotHoldStillReachesTheOthers() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(REMOVALS).put("evict", "b");
        b.cache(REMOVALS).put("evictIfPresent", "b");
        assertFalse(a.holds(REMOVALS, "evict"));

        a.cache(REMOVALS).evict("evict");
        assertFalse(a.cache(REMOVALS).evictIfPresent("evictIfPresent"), "A didn't hold it");

        await("B removed both keys", () -> !b.holds(REMOVALS, "evict"));
        await("B removed both keys", () -> !b.holds(REMOVALS, "evictIfPresent"));
    }

    @Test
    public void aClearEmptiesTheRegionOnEveryNode() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        final TestNode c = node("C");
        awaitView(a, b, c);
        for (TestNode node : nodes) {
            for (int i = 0; i < 10; i++) {
                node.cache(REMOVALS).put(node.name + i, i);
            }
            node.cache(INVALIDATE).put("other", node.name);
        }

        a.cache(REMOVALS).clear();

        for (TestNode node : nodes) {
            await(
                    node.name + " emptied the region",
                    () -> node.cache(REMOVALS).getNativeCache().asMap().isEmpty());
            assertTrue(node.holds(INVALIDATE, "other"), "the other region on " + node.name);
        }
    }

    /**
     * Node A removes keys in two regions, alternately. Node B holds all of them. After B applied
     * each batch, every key received so far is gone from B and every later one is still there.
     */
    @Test
    public void removalsArriveInTheOrderTheyWereMade() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        final int count = 2000;
        final List<String> expected = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final String region = i % 2 == 0 ? REMOVALS : INVALIDATE;
            b.cache(region).put("k" + i, i);
            expected.add("REMOVE " + region + " k" + i);
        }
        b.wire.afterEachBatch(
                () -> {
                    final int seen = b.wire.entries().size();
                    for (int i = 0; i < count; i++) {
                        final String region = i % 2 == 0 ? REMOVALS : INVALIDATE;
                        if (b.holds(region, "k" + i) == i < seen) {
                            throw new AssertionError(
                                    "After "
                                            + seen
                                            + " removals, k"
                                            + i
                                            + " on B: "
                                            + b.holds(region, "k" + i));
                        }
                    }
                });

        for (int i = 0; i < count; i++) {
            a.cache(i % 2 == 0 ? REMOVALS : INVALIDATE).evict("k" + i);
        }

        await("B received every removal", () -> b.wire.entries().size() == count);
        final List<String> actual = new ArrayList<>();
        for (TestNode.Received received : b.wire.entries()) {
            actual.add(received.toString());
        }
        assertEquals(expected, actual);
        assertEquals(new ArrayList<String>(), b.wire.checkFailures);
        assertTrue(b.wire.received.size() > 1 || count == 1, "several batches");
    }

    /**
     * Node B holds the old value. Once B applied A's removal, B misses, and its own later put is
     * what B reads: the removal doesn't come after it and the old value isn't read.
     */
    @Test
    public void aRemovalOnAIsAppliedOnBBeforeALaterPutOnB() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(REMOVALS).put("k", "old");

        a.cache(REMOVALS).evict("k");
        await("B applied the removal", () -> b.wire.entries().size() == 1);

        assertNull(b.cache(REMOVALS).get("k"), "B misses after the removal");
        b.cache(REMOVALS).put("k", "new");
        fence(a, b);
        final Cache.ValueWrapper read = b.cache(REMOVALS).get("k");
        assertEquals("new", read == null ? null : read.get());
    }

    /**
     * The cluster splits into {A, B} and {C}. A removes a key while it is split: B applies it and C
     * doesn't. When the two sides merge, C empties its caches, also of keys nobody removed.
     */
    @Test
    public void aMergeAfterASplitEmptiesTheCaches() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        final TestNode c = node("C");
        awaitView(a, b, c);
        for (TestNode node : nodes) {
            node.cache(REMOVALS).put("removed", "old");
            node.cache(INVALIDATE).put("untouched", "old");
        }

        // Split: C and the others drop each other's messages, and each side gets its own view
        for (TestNode node : Arrays.asList(a, b)) {
            node.discard().addIgnoreMember(c.jchannel.getAddress());
            c.discard().addIgnoreMember(node.jchannel.getAddress());
        }
        final long viewId = a.view().getViewId().getId() + 1;
        final View ab =
                View.create(
                        a.jchannel.getAddress(),
                        viewId,
                        a.jchannel.getAddress(),
                        b.jchannel.getAddress());
        a.gms().installView(ab);
        b.gms().installView(ab);
        c.gms().installView(View.create(c.jchannel.getAddress(), viewId, c.jchannel.getAddress()));
        assertEquals(2, a.view().size());
        assertEquals(1, c.view().size());
        // Each side empties its caches, because the other one may have sent more. They fill again.
        await("C emptied its caches", () -> !c.holds(INVALIDATE, "untouched"));
        await("B emptied its caches", () -> !b.holds(INVALIDATE, "untouched"));
        for (TestNode node : nodes) {
            node.cache(REMOVALS).put("removed", "old");
            node.cache(INVALIDATE).put("untouched", "old");
        }

        a.cache(REMOVALS).evict("removed");
        await("B applied the removal", () -> !b.holds(REMOVALS, "removed"));
        fence(a, b);
        // The fault came between the split and the merge: C missed the removal
        assertTrue(c.holds(REMOVALS, "removed"), "C still holds the removed key while split");
        assertTrue(c.wire.entries().isEmpty());

        for (TestNode node : nodes) {
            node.discard().resetIgnoredMembers();
        }
        awaitView(a, b, c);
        await("C saw the merge", () -> c.wire.merges.get() > 0);

        await(
                "C emptied its caches",
                () -> !c.holds(REMOVALS, "removed") && !c.holds(INVALIDATE, "untouched"));
        assertEquals(0, c.channel.getGaps(), "C saw no gap: the merge cleared it");
        assertTrue(c.wire.entries().isEmpty(), "C received nothing from A");
    }

    /** C ends without a word, as in a crash. It may have changed data without sending it. */
    @Test
    public void aNodeThatIsGoneWithoutAnEndEmptiesTheCaches() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        final TestNode c = node("C");
        awaitView(a, b, c);
        a.cache(REMOVALS).put("key", "old");
        b.cache(REMOVALS).put("key", "old");

        c.jchannel.close();

        await("A emptied its caches", () -> !a.holds(REMOVALS, "key"));
        await("B emptied its caches", () -> !b.holds(REMOVALS, "key"));
    }

    @Test
    public void aNodeThatEndsInOrderEmptiesNothing() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        final TestNode c = node("C");
        awaitView(a, b, c);
        a.cache(REMOVALS).put("key", "old");
        b.cache(REMOVALS).put("key", "old");
        for (int i = 0; i < 300; i++) {
            c.cache(REMOVALS).evict("another " + i);
        }

        c.close();

        awaitView(a, b);
        for (TestNode node : Arrays.asList(a, b)) {
            assertTrue(
                    node.wire.entries().stream().anyMatch(e -> "another 299".equals(e.key)),
                    node.name + " has the last batch");
        }
        assertEquals(0, a.wire.missed.get() + b.wire.missed.get());
        assertTrue(a.holds(REMOVALS, "key"));
        assertTrue(b.holds(REMOVALS, "key"));
    }

    /** No later batch of C can show B that one is missing. */
    @Test
    public void aLastBatchThatIsLostEmptiesTheCaches() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        final TestNode c = node("C");
        awaitView(a, b, c);
        fence(c, b);
        b.cache(REMOVALS).put("key", "old");
        b.discard().addIgnoreMember(c.jchannel.getAddress());
        c.cache(REMOVALS).evict("key");
        c.cache(REMOVALS).put("key", "new");
        fence(c, a);

        c.close();

        awaitView(a, b);
        await("B emptied its caches", () -> !b.holds(REMOVALS, "key"));
    }

    /**
     * Node B holds the second batch it receives and doesn't return, as a slow node would. Node A's
     * writers go on meanwhile, and B applies everything once it is released.
     */
    @Test
    public void aWriterIsNotBlockedByASlowReceiver() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(REMOVALS).put("first", "b");
        b.cache(REMOVALS).put("second", "b");
        b.wire.holdBatch(1);

        a.cache(REMOVALS).evict("first");
        await("B applied the first batch", () -> !b.holds(REMOVALS, "first"));
        a.cache(REMOVALS).evict("second");
        assertTrue(b.wire.awaitHeld(), "B holds the second batch");
        // The fault came between B's first and second batch
        assertTrue(b.holds(REMOVALS, "second"));
        assertEquals(1, b.wire.received.size());

        final List<String> keys = writeMany(a);
        assertTrue(b.holds(REMOVALS, "second"), "B is still held");
        for (String key : keys.subList(0, 100)) {
            b.cache(REMOVALS).put(key, "b");
        }

        b.wire.release();
        await("B applied the removal it held", () -> !b.holds(REMOVALS, "second"));
        // A's sender waits for flow control credits while B is held. The removals or, if A's
        // queue filled, a clear of every region reach B after it is released.
        await("B applied the later removals", () -> !b.holds(REMOVALS, keys.get(0)));
    }

    /**
     * Node A's send of its second batch doesn't return, as on a congested network. A's writers go
     * on: the queue fills, and its removals are replaced by one clear of every region, which B
     * applies once the send is released.
     */
    @Test
    public void aWriterIsNotBlockedByASlowNetworkAndAFullQueueBecomesAClear() throws Exception {
        final TestNode a = node("A", 100);
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(REMOVALS).put("first", "b");
        b.cache(REMOVALS).put("second", "b");
        b.cache(INVALIDATE).put("untouched", "b");
        a.wire.holdSend(1);

        a.cache(REMOVALS).evict("first");
        await("B applied the first batch", () -> !b.holds(REMOVALS, "first"));
        a.cache(REMOVALS).evict("second");
        assertTrue(a.wire.awaitSendHeld(), "A's sender is held");
        // The fault came between A's first and second batch
        assertTrue(b.holds(REMOVALS, "second"));

        writeMany(a);
        assertTrue(a.channel.getOverflows() > 0, "A's queue overflowed");
        assertTrue(b.holds(INVALIDATE, "untouched"), "B holds the untouched key");

        a.wire.release();
        await("B applied the clear of every region", () -> !b.holds(INVALIDATE, "untouched"));
        await("B applied the held removal", () -> !b.holds(REMOVALS, "second"));
    }

    /** 20000 removals on node A, each of which must return at once. Returns the keys. */
    private static List<String> writeMany(TestNode a) {
        final int writes = 20_000;
        final String padding = new String(new char[200]).replace('\0', 'x');
        final List<String> keys = new ArrayList<>();
        long slowest = 0;
        final long start = System.nanoTime();
        for (int i = 0; i < writes; i++) {
            final String key = padding + i;
            keys.add(key);
            final long before = System.nanoTime();
            a.cache(REMOVALS).evict(key);
            slowest = Math.max(slowest, System.nanoTime() - before);
        }
        final long totalMillis = (System.nanoTime() - start) / 1_000_000;
        assertTrue(
                slowest < 1_000_000_000L, "the slowest write took " + slowest / 1_000_000 + " ms");
        assertTrue(totalMillis < 10_000, writes + " writes took " + totalMillis + " ms");
        return keys;
    }

    /**
     * A copy region, as for Hibernate's update timestamps: every put reaches the other node with
     * its value, new or replacing, in order with the removals, and so does a null value.
     */
    @Test
    public void aCopyRegionSendsEveryPutWithItsValue() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);

        a.cache(COPY).put("table", 1L);
        await("B has the new key", () -> b.holds(COPY, "table"));
        a.cache(COPY).put("table", 2L);
        a.cache(COPY).evict("removed");
        a.cache(COPY).put("removed", 3L);
        a.cache(COPY).evict("removed");
        a.cache(COPY).put("null", null);
        a.cache(COPY).putIfAbsent("absent", 4L);
        fence(a, b);

        assertEquals(2L, b.cache(COPY).get("table").get());
        assertFalse(b.holds(COPY, "removed"));
        assertNull(b.cache(COPY).get("null").get());
        assertEquals(4L, b.cache(COPY).get("absent").get());
        assertEquals(0, a.wire.entries().size(), "A's own puts aren't sent back");
    }

    /**
     * A copied timestamp never moves back: a copy smaller than the value already there is ignored,
     * and a larger one replaces it.
     */
    @Test
    public void aCopiedTimestampOnlyMovesForward() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(COPY).put("table", 100L);

        a.cache(COPY).put("table", 50L);
        fence(a, b);
        assertEquals(100L, b.cache(COPY).get("table").get());

        a.cache(COPY).put("table", 200L);
        fence(a, b);
        assertEquals(200L, b.cache(COPY).get("table").get());
    }

    /**
     * A purge by person, as at sign-in: node A removes every entry of one person, and node B
     * removes its own entries of that person, which A never held, and keeps the others.
     */
    @Test
    public void aRemovalByTagRemovesTheTaggedEntriesOnEveryNode() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        a.cache(TAGGED).put("student:own", "a");
        for (String key : Arrays.asList("student:groups", "student:attributes", "faculty:groups")) {
            b.cache(TAGGED).put(key, "b");
        }

        assertEquals(1, a.cache(TAGGED).evictTagged("student"), "one of A's own");

        assertFalse(a.holds(TAGGED, "student:own"), "A removed its own");
        // B removes the entries one by one, so one of them gone doesn't mean both are
        fence(a, b);
        assertFalse(b.holds(TAGGED, "student:groups"));
        assertFalse(b.holds(TAGGED, "student:attributes"));
        assertTrue(b.holds(TAGGED, "faculty:groups"), "B kept the other person's entry");
    }

    /**
     * Node C joins after A removed a key. C starts empty, so it can't hold the entry that removal
     * was about. A's next batch doesn't start at 1, so C also empties its caches, and then applies
     * the removal.
     */
    @Test
    public void aLateJoinerStartsEmptyAndAppliesLaterRemovals() throws Exception {
        final TestNode a = node("A");
        final TestNode b = node("B");
        awaitView(a, b);
        b.cache(REMOVALS).put("before", "b");
        a.cache(REMOVALS).evict("before");
        await("B applied the removal", () -> !b.holds(REMOVALS, "before"));

        final TestNode c = node("C");
        awaitView(a, b, c);
        for (String region : c.caches.getCacheNames()) {
            assertTrue(c.cache(region).getNativeCache().asMap().isEmpty(), region + " on C");
        }
        c.cache(REMOVALS).put("after", "c");
        a.cache(REMOVALS).evict("after");

        await("C applied the later removal", () -> !c.holds(REMOVALS, "after"));
        assertEquals(1, c.channel.getGaps(), "C's first batch from A doesn't start at 1");
    }
}
