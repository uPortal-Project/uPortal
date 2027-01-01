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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jgroups.JChannel;
import org.jgroups.MergeView;
import org.jgroups.protocols.FD_SOCK;
import org.jgroups.protocols.TP;
import org.jgroups.stack.IpAddress;
import org.jgroups.stack.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The JGroups stack that the portal uses, properties/jgroups.xml, on real sockets and with the
 * table for the discovery in an HSQLDB database: which address and ports a server listens on, and
 * that the servers find each other.
 */
public class JGroupsStackTest {

    private final Map<String, String> propertiesBefore = new HashMap<>();
    private final List<JChannel> channels = new ArrayList<>();
    private Connection keepsDatabase;

    @BeforeEach
    public void createDiscoveryTable() throws Exception {
        final String url = "jdbc:hsqldb:mem:jgroups-" + UUID.randomUUID();
        keepsDatabase = DriverManager.getConnection(url, "sa", "");
        try (Statement statement = keepsDatabase.createStatement()) {
            // As in properties/db/tables.xml
            statement.execute(
                    "CREATE TABLE JGROUPSPING (own_addr VARCHAR(200) NOT NULL, cluster_name"
                            + " VARCHAR(200) NOT NULL, ping_data VARBINARY(5000), PRIMARY KEY"
                            + " (own_addr, cluster_name))");
        }
        set("jgroups.connection.url", url);
        set("jgroups.connection.username", "sa");
        set("jgroups.connection.password", "");
        set("jgroups.connection.driver_class", "org.hsqldb.jdbc.JDBCDriver");
        set("org.apereo.portal.jgroups.auth.token", UUID.randomUUID().toString());
        set("uPortal.cacheManager.jgroups.bind_addr", "127.0.0.1");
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
        final int failureDetectionPort = freePort();
        set("uPortal.cacheManager.jgroups.tcp.bind_port", String.valueOf(port));
        set(
                "uPortal.cacheManager.jgroups.fd_sock.start_port",
                String.valueOf(failureDetectionPort));

        final JChannel channel = channel();
        channel.connect("test");

        final TP transport = channel.getProtocolStack().getTransport();
        assertEquals(InetAddress.getByName("127.0.0.1"), transport.getBindAddress());
        assertEquals("127.0.0.1:" + port, transport.getLocalPhysicalAddress());
        assertEquals(failureDetectionPort, failureDetectionPort(channel));
    }

    @Test
    public void withoutPropertiesTheTwoPortsAreKnown() throws Exception {
        final JChannel channel = channel();

        assertEquals(7800, channel.getProtocolStack().getTransport().getBindPort());
        channel.connect("test");
        final int port = failureDetectionPort(channel);
        assertTrue(port >= 7900 && port <= 7950, "FD_SOCK listens on " + port);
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

    @Test
    public void theTransportIsConnectedWhileItIsInTheCluster() throws Exception {
        final JGroupsInvalidationTransport transport =
                new JGroupsInvalidationTransport(channel(), "test");
        assertFalse(transport.isConnected());
        transport.start(
                new InvalidationTransport.Receiver() {
                    @Override
                    public void receive(byte[] batch) {}

                    @Override
                    public void batchesMissed() {}

                    @Override
                    public void membersMerged() {}
                });
        assertTrue(transport.isConnected());
        transport.close();
        assertFalse(transport.isConnected());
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

    /** All channels have the same view, without a merge: that would take MERGE3 5 s or more. */
    private void assertOneCluster(int size) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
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

    private static int failureDetectionPort(JChannel channel) {
        final Protocol protocol = channel.getProtocolStack().findProtocol(FD_SOCK.class);
        return ((IpAddress) protocol.getValue("srv_sock_addr")).getPort();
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
}
