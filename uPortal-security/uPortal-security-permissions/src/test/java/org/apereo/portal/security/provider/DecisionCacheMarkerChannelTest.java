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

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;

/**
 * {@link DecisionCacheMarker} over the cache invalidation channel. Two nodes talk over a real
 * JGroups stack. The caches send removals and clears only, as in {@code cache-regions.properties}.
 * Node A changes a permission, and node B must not use an answer from before the change. Node A
 * never puts a marker of its own, so it removes a key it doesn't hold.
 */
public class DecisionCacheMarkerChannelTest {

    private static final long WAIT_SECONDS = 30;
    private static final String DECISION = "student may subscribe";
    private static final String SENTINEL = "sentinel";

    private final String cluster = "decision-marker-" + UUID.randomUUID();
    private final List<InvalidatingCacheManager> managers = new ArrayList<>();
    private Node a;
    private Node b;

    @BeforeEach
    public void startNodes() throws Exception {
        a = new Node("A");
        b = new Node("B");
        await(
                "a view of two members",
                () -> a.jchannel.getView().size() == 2 && b.jchannel.getView().size() == 2);
    }

    @AfterEach
    public void stopNodes() {
        for (InvalidatingCacheManager manager : managers) {
            manager.close();
        }
    }

    /**
     * Removes the marker on A, as a change does, and waits until B applied it. B may hold no marker
     * then, so a missing marker doesn't show that the removal arrived. The channel applies A's
     * removals in order, so B has applied it when the sentinel that A removes next is gone.
     */
    private void changeOnAAndAwaitItOnB() {
        b.sentinels.put(SENTINEL, true);
        a.marker.remove();
        a.sentinels.evict(SENTINEL);
        await("B applied the change", () -> b.sentinels.get(SENTINEL) == null);
    }

    private Optional<Boolean> cachedOnB() {
        return DecisionCacheMarker.get(b.decisions, DECISION, b.marker.current());
    }

    @Test
    public void bUsesItsAnswerUntilAChanges() {
        DecisionCacheMarker.put(b.decisions, DECISION, b.marker.current(), false);
        assertEquals(Optional.of(false), cachedOnB());
        assertNull(a.markers.get(DecisionCacheMarker.KEY), "A holds no marker");

        changeOnAAndAwaitItOnB();

        assertEquals(Optional.empty(), cachedOnB(), "B uses no old decision");
        assertNotNull(b.decisions.get(DECISION), "nothing but the marker was removed");
    }

    @Test
    public void anAnswerOnBWithInputsFromBeforeTheChangeIsNotUsed() {
        final String marker = b.marker.current();

        changeOnAAndAwaitItOnB();
        DecisionCacheMarker.put(b.decisions, DECISION, marker, false);

        assertEquals(Optional.empty(), cachedOnB(), "B uses no old decision");
    }

    @Test
    public void anAnswerOnBFromAfterTheChangeIsUsed() {
        changeOnAAndAwaitItOnB();

        DecisionCacheMarker.put(b.decisions, DECISION, b.marker.current(), true);

        assertEquals(Optional.of(true), cachedOnB());
    }

    @Test
    public void aMarkerPutOnBLeavesTheMarkerOfA() {
        final String marker = a.marker.current();
        a.sentinels.put(SENTINEL, true);

        assertNotEquals(marker, b.marker.current());
        b.sentinels.evict(SENTINEL);
        await("A applied what B sent", () -> a.sentinels.get(SENTINEL) == null);

        assertEquals(marker, a.marker.current());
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
        final Cache markers;
        final Cache decisions;
        final Cache sentinels;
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
                                    CacheRegion.named(DecisionCacheMarker.CACHE_NAME)
                                            .replication(ReplicationMode.REMOVALS)
                                            .build(),
                                    CacheRegion.named(
                                                    AuthorizationImpl
                                                            .PRINCIPAL_HAS_PERMISSION_CACHE_NAME)
                                            .replication(ReplicationMode.REMOVALS)
                                            .build(),
                                    CacheRegion.named(SENTINEL)
                                            .replication(ReplicationMode.REMOVALS)
                                            .build()),
                            new InvalidationChannel(
                                    new JGroupsInvalidationTransport(jchannel, cluster)),
                            Collections.emptySet());
            managers.add(manager);
            markers = manager.getCache(DecisionCacheMarker.CACHE_NAME);
            decisions = manager.getCache(AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME);
            sentinels = manager.getCache(SENTINEL);
            marker = new DecisionCacheMarker(markers);
        }
    }
}
