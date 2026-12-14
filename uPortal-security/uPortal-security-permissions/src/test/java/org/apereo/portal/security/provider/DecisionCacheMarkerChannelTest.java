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
package org.apereo.portal.security.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.InvalidationChannel;
import org.apereo.portal.cache.invalidation.JGroupsInvalidationTransport;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.jgroups.JChannel;
import org.jgroups.protocols.SHARED_LOOPBACK;
import org.jgroups.protocols.SHARED_LOOPBACK_PING;
import org.jgroups.protocols.UNICAST3;
import org.jgroups.protocols.pbcast.GMS;
import org.jgroups.protocols.pbcast.NAKACK2;
import org.jgroups.protocols.pbcast.STABLE;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;

/**
 * {@link DecisionCacheMarker} over the cache invalidation channel that replaces Ehcache's JGroups
 * replication (P4-3 step S6). Two nodes talk over a real JGroups stack, with the two decision
 * caches as regions that send removals and clears only, as in uPortal 5's {@code ehcache.xml}. Node
 * A changes a permission. A check on node B that read its inputs before the change must not keep
 * its result. Node A never puts a marker of its own, so its removal is of a key it doesn't hold.
 */
public class DecisionCacheMarkerChannelTest {

    private static final long WAIT_SECONDS = 30;
    private static final String DECISION = "student may subscribe";
    private static final String SENTINEL = "sentinel";

    private final String cluster = "decision-marker-" + UUID.randomUUID();
    private final List<InvalidatingCacheManager> managers = new ArrayList<>();
    private final ExecutorService checks = Executors.newSingleThreadExecutor();
    private Node a;
    private Node b;

    @Before
    public void startNodes() throws Exception {
        a = new Node("A");
        b = new Node("B");
        await(
                "a view of two members",
                () -> a.jchannel.getView().size() == 2 && b.jchannel.getView().size() == 2);
    }

    @After
    public void stopNodes() {
        checks.shutdownNow();
        for (InvalidatingCacheManager manager : managers) {
            manager.close();
        }
    }

    /** The marker removals of one change, in AuthorizationImpl's order. */
    private void changeOnA() {
        a.marker.remove();
        a.unblockedGrants.clear();
        a.marker.remove();
        a.decisions.clear();
    }

    /**
     * Makes the change on A and waits until B applied all of it. B may hold no marker before the
     * change, so a marker missing on B doesn't show that the change arrived. The change ends with a
     * clear of the decisions, and the channel applies A's steps on B in order, so a sentinel
     * decision gone from B shows that every step was applied.
     */
    private void changeOnAAndAwaitItOnB() {
        b.decisions.put(SENTINEL, true);
        changeOnA();
        await("B applied the whole change", () -> b.decisions.get(SENTINEL) == null);
    }

    @Test
    public void aCheckOnBThatReadItsInputsBeforeTheChangeDoesNotStoreItsResult() {
        final String marker = b.marker.current();
        assertNull("A holds no marker", a.unblockedGrants.get(DecisionCacheMarker.KEY));

        changeOnAAndAwaitItOnB();
        // The change landed between the check's read of the marker and its store
        b.marker.store(
                marker, () -> b.decisions.put(DECISION, false), () -> b.decisions.evict(DECISION));

        assertNull("B kept no old decision", b.decisions.get(DECISION));
    }

    @Test
    public void aCheckOnBHeldInItsPutDuringTheChangeTakesItsResultOut() throws Exception {
        final CountDownLatch inPut = new CountDownLatch(1);
        final CountDownLatch changed = new CountDownLatch(1);
        final List<String> seen = new ArrayList<>();
        final Future<?> check =
                checks.submit(
                        () -> {
                            final String marker = b.marker.current();
                            b.marker.store(
                                    marker,
                                    () -> {
                                        inPut.countDown();
                                        await("the change", () -> changed.getCount() == 0);
                                        // The change landed between the marker check and the put
                                        seen.add(
                                                "marker on B: "
                                                        + b.unblockedGrants.get(
                                                                DecisionCacheMarker.KEY));
                                        b.decisions.put(DECISION, false);
                                    },
                                    () -> b.decisions.evict(DECISION));
                            return null;
                        });
        assertTrue("the check reached its put", inPut.await(WAIT_SECONDS, TimeUnit.SECONDS));

        changeOnAAndAwaitItOnB();
        changed.countDown();
        check.get(WAIT_SECONDS, TimeUnit.SECONDS);

        assertEquals(Arrays.asList("marker on B: null"), seen);
        assertNull("B kept no old decision", b.decisions.get(DECISION));
    }

    @Test
    public void aCheckOnBAfterTheChangeStoresItsResult() {
        changeOnAAndAwaitItOnB();

        final String marker = b.marker.current();
        b.marker.store(
                marker, () -> b.decisions.put(DECISION, true), () -> b.decisions.evict(DECISION));

        final Cache.ValueWrapper stored = b.decisions.get(DECISION);
        assertEquals(true, stored == null ? null : stored.get());
    }

    private static void await(String what, BooleanSupplier condition) {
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

    private final class Node {
        final JChannel jchannel;
        final Cache unblockedGrants;
        final Cache decisions;
        final DecisionCacheMarker marker;

        Node(String name) throws Exception {
            jchannel =
                    new JChannel(
                            new SHARED_LOOPBACK(),
                            new SHARED_LOOPBACK_PING(),
                            new NAKACK2().setValue("use_mcast_xmit", false),
                            new UNICAST3(),
                            new STABLE(),
                            new GMS().setValue("print_local_addr", false));
            jchannel.setName(name);
            final InvalidatingCacheManager manager =
                    new InvalidatingCacheManager(
                            Arrays.asList(
                                    CacheRegion.named(
                                                    AnyUnblockedGrantPermissionPolicy
                                                            .HAS_UNBLOCKED_GRANT_CACHE_NAME)
                                            .replication(ReplicationMode.REMOVALS)
                                            .build(),
                                    CacheRegion.named(
                                                    AuthorizationImpl
                                                            .PRINCIPAL_HAS_PERMISSION_CACHE_NAME)
                                            .replication(ReplicationMode.REMOVALS)
                                            .build()),
                            new InvalidationChannel(
                                    new JGroupsInvalidationTransport(jchannel, cluster)),
                            Collections.emptySet());
            managers.add(manager);
            unblockedGrants =
                    manager.getCache(
                            AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME);
            decisions = manager.getCache(AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME);
            marker = new DecisionCacheMarker(unblockedGrants);
        }
    }
}
