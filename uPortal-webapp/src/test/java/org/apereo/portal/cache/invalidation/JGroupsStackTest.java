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

import static org.junit.jupiter.api.Assertions.*;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.jgroups.Event;
import org.jgroups.JChannel;
import org.jgroups.MergeView;
import org.jgroups.Message;
import org.jgroups.View;
import org.jgroups.protocols.TP;
import org.jgroups.protocols.VERIFY_SUSPECT2;
import org.jgroups.stack.Protocol;
import org.jgroups.stack.ProtocolStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The JGroups stack that the portal uses, properties/jgroups.xml, on real sockets and with the
 * table for the discovery in HSQLDB or the database of the uportal.test.db.* system properties:
 * which address and port a server listens on, and that the servers find each other.
 */
public class JGroupsStackTest {

    private final Map<String, String> propertiesBefore = new HashMap<>();
    private final List<JChannel> channels = new ArrayList<>();
    private Connection keepsDatabase;

    @TempDir private static Path keys;

    private static String key;

    @BeforeAll
    public static void createKey() throws Exception {
        key = ClusterKey.create(keys, "cluster.p12");
    }

    @BeforeEach
    public void createDiscoveryTable() throws Exception {
        final boolean given = TransportTables.url() != null;
        final String url =
                given ? TransportTables.url() : "jdbc:hsqldb:mem:jgroups-" + UUID.randomUUID();
        final String username = TransportTables.username();
        final String password = TransportTables.password();
        keepsDatabase = DriverManager.getConnection(url, username, password);
        TransportTables.create(keepsDatabase);
        set("jgroups.connection.url", url);
        set("jgroups.connection.username", username);
        set("jgroups.connection.password", password);
        set("jgroups.connection.driver_class", DriverManager.getDriver(url).getClass().getName());
        set("uPortal.cacheManager.jgroups.bind_addr", "127.0.0.1");
        set("uPortal.cacheManager.jgroups.tls.keystore_path", key);
        set("uPortal.cacheManager.jgroups.tls.keystore_password", ClusterKey.PASSWORD);
    }

    @AfterEach
    public void close() throws Exception {
        for (JChannel channel : channels) {
            channel.close();
        }
        keepsDatabase.close();
        for (Map.Entry<String, String> before : propertiesBefore.entrySet()) {
            if (before.getValue() == null) {
                System.clearProperty(before.getKey());
            } else {
                System.setProperty(before.getKey(), before.getValue());
            }
        }
    }

    @Test
    public void aServerListensWhereItsPropertiesSay() throws Exception {
        final int port = freePort();
        set("uPortal.cacheManager.jgroups.tcp.bind_port", String.valueOf(port));

        final JChannel channel = channel();
        channel.connect("test");

        final TP transport = channel.getProtocolStack().getTransport();
        assertEquals(InetAddress.getByName("127.0.0.1"), transport.getBindAddress());
        assertEquals("127.0.0.1:" + port, transport.getLocalPhysicalAddress());
    }

    @Test
    public void withoutPropertiesThePortIsKnown() throws Exception {
        assertEquals(7800, channel().getProtocolStack().getTransport().getBindPort());
    }

    /** The first path is that of a site that hasn't set the property. */
    @ParameterizedTest
    @ValueSource(strings = {"", "/no/such/cluster.p12"})
    public void aMissingKeystoreStopsTheStartAndIsNamed(String path) throws Exception {
        set("uPortal.cacheManager.jgroups.tls.keystore_path", path);
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        final Exception failure =
                assertThrows(IllegalStateException.class, () -> transport.start(new NoReceiver()));
        assertTrue(failure.getMessage().contains("'" + path + "'"), failure.getMessage());
    }

    @Test
    public void aMissingTableStopsTheStartAndIsNamed() throws Exception {
        TransportTables.drop(keepsDatabase);
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        final Exception failure =
                assertThrows(IllegalStateException.class, () -> transport.start(new NoReceiver()));
        assertTrue(failure.getMessage().contains("UP_JGROUPS_SERVER"), failure.getMessage());
    }

    @Test
    public void aMissingPasswordStopsTheStartAndIsNamed() throws Exception {
        set("uPortal.cacheManager.jgroups.tls.keystore_password", "");
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        final Exception failure =
                assertThrows(IllegalStateException.class, () -> transport.start(new NoReceiver()));
        assertTrue(
                failure.getMessage().contains("jgroups.tls.keystore_password"),
                failure.getMessage());
    }

    @Test
    public void aWrongPasswordStopsTheStart() throws Exception {
        set("uPortal.cacheManager.jgroups.tls.keystore_password", "wrong");
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        assertThrows(Exception.class, () -> transport.start(new NoReceiver()));
        assertFalse(transport.isConnected());
    }

    @Test
    public void serversWithDifferentKeysStayApart() throws Exception {
        channel().connect("test");
        set(
                "uPortal.cacheManager.jgroups.tls.keystore_path",
                ClusterKey.create(keys, "another.p12"));
        channel().connect("test");
        assertEquals(1, size(channels.get(0)), channels.get(0).getViewAsString());
        assertEquals(1, size(channels.get(1)), channels.get(1).getViewAsString());
    }

    /** As when a site goes from one server to five at once. */
    @Test
    public void serversThatStartTogetherJoinTheOneThatRuns() throws Exception {
        channel().connect("test");
        startTogether(4);
        assertOneCluster(5);
    }

    /** As in a new site, or after all servers ended. */
    @Test
    public void serversThatStartTogetherFormOneCluster() throws Exception {
        startTogether(5);
        assertOneCluster(5);
    }

    /**
     * A connection that closes makes a server a suspect, and the question whether it is there can
     * be lost with the connection.
     */
    @Test
    public void aServerStaysWhenTheFirstQuestionToItIsLost() throws Exception {
        final JChannel asking = channel();
        final VERIFY_SUSPECT2 verify =
                asking.getProtocolStack().findProtocol(VERIFY_SUSPECT2.class);
        final LosesTheFirstQuestion loses = new LosesTheFirstQuestion(verify.getId());
        asking.getProtocolStack()
                .insertProtocol(loses, ProtocolStack.Position.BELOW, verify.getClass());
        asking.connect("test");
        final JChannel other = channel();
        other.connect("test");
        assertOneCluster(2);
        // The start itself can have made the other server a suspect
        waitUntilNobodyIsSuspected(verify);
        final View before = asking.getView();

        loses.active = true;
        loses.getUpProtocol().up(new Event(Event.SUSPECT, List.of(other.getAddress())));

        waitUntilNobodyIsSuspected(verify);
        // The view without a server that didn't answer follows at once
        Thread.sleep(500);
        assertTrue(loses.lost.get(), "No question was sent");
        assertEquals(before, asking.getView());
    }

    @Test
    public void theTransportIsConnectedWhileItIsInTheCluster() throws Exception {
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        assertFalse(transport.isConnected());
        transport.start(new NoReceiver());
        assertTrue(transport.isConnected());
        transport.close();
        assertFalse(transport.isConnected());
    }

    /** The others see it leave only after they have all of them. */
    @Test
    public void aServerThatEndsHasSentItsLastBatches() throws Exception {
        final int count = 300;
        final AtomicInteger received = new AtomicInteger();
        final AtomicInteger missed = new AtomicInteger();
        final JGroupsInvalidationTransport other =
                new JGroupsInvalidationTransport(channel(), "test");
        other.start(
                new NoReceiver() {
                    @Override
                    public void receive(byte[] batch) {
                        received.incrementAndGet();
                    }

                    @Override
                    public void batchesMissed() {
                        missed.incrementAndGet();
                    }
                });
        final JGroupsInvalidationTransport ending =
                new JGroupsInvalidationTransport(channel(), "test");
        ending.start(new NoReceiver());
        for (int i = 0; i < count; i++) {
            ending.send(new byte[] {1});
        }

        ending.close();

        assertOneServerIsLeft(channels.get(0));
        assertEquals(count, received.get(), "Received batches");
        assertEquals(0, missed.get(), "Reports of missed batches");
    }

    private static void waitUntilNobodyIsSuspected(VERIFY_SUSPECT2 verify) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < end && !verify.getSuspects().equals("[]")) {
            Thread.sleep(10);
        }
        assertEquals("[]", verify.getSuspects(), "Suspects");
    }

    private static void assertOneServerIsLeft(JChannel channel) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < end && size(channel) != 1) {
            Thread.sleep(10);
        }
        assertEquals(1, size(channel), channel.getViewAsString());
    }

    private void startTogether(int count) throws Exception {
        final List<JChannel> starting = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            starting.add(channel());
        }
        final ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            final List<Future<?>> starts = new ArrayList<>();
            for (JChannel channel : starting) {
                starts.add(
                        executor.submit(
                                () -> {
                                    channel.connect("test");
                                    return null;
                                }));
            }
            for (Future<?> start : starts) {
                start.get(60, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    /** All channels have the same view, and no merge was needed for it. */
    private void assertOneCluster(int size) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < end && !channels.stream().allMatch(c -> size(c) == size)) {
            Thread.sleep(10);
        }
        for (JChannel channel : channels) {
            assertEquals(size, size(channel), channel.getViewAsString());
            assertFalse(channel.getView() instanceof MergeView, channel.getViewAsString());
        }
    }

    private static int size(JChannel channel) {
        return channel.getView().size();
    }

    private JChannel channel() throws Exception {
        final JChannel channel = new JChannel("properties/jgroups.xml");
        channels.add(channel);
        return channel;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }

    private void set(String name, String value) {
        final String before = System.setProperty(name, value);
        propertiesBefore.putIfAbsent(name, before);
    }

    private static class LosesTheFirstQuestion extends Protocol {
        private final short verifyId;
        private volatile boolean active;
        private final AtomicBoolean lost = new AtomicBoolean();

        LosesTheFirstQuestion(short verifyId) {
            this.verifyId = verifyId;
        }

        @Override
        public Object down(Message message) {
            if (active && message.getHeader(verifyId) != null && lost.compareAndSet(false, true)) {
                return null;
            }
            return down_prot.down(message);
        }
    }

    private static class NoReceiver implements InvalidationTransport.Receiver {
        @Override
        public void receive(byte[] batch) {}

        @Override
        public void batchesMissed() {}

        @Override
        public void membersMerged() {}
    }
}
