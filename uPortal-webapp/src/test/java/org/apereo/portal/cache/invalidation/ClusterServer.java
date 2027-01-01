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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import org.hsqldb.jdbc.JDBCPool;

/**
 * A server of {@link ServerCluster} in a JVM of its own, so that a test can pause it. It has one
 * cache, over the table TRUTH, and the transport that the portal would have.
 *
 * <p>One thread reads every key again and again, through the cache. Another thread changes this
 * server's share of the keys in the database and then removes them from the cache, as the portal
 * does after a commit. The server prints what the test needs to compute how long an old value was
 * served:
 *
 * <pre>
 * READY                       it has started its caches and read every key once
 * W key version time          it committed this version
 * S key version time          it served this version for the last time
 * F key version               it served this version when it ended
 * SENT time                   it made the removals of a burst
 * </pre>
 *
 * <p>Times are {@link System#nanoTime()}, which on Linux is one clock for all processes.
 */
public final class ClusterServer {

    static final String REGION = "truth";

    static final int SERVERS = 3;

    /**
     * The keys from here on change once each. When the removal of such a key is lost, the old value
     * stays. The keys before it change again and again, and there the next removal hides the loss.
     * The single keys start to change with the command "single", so a slow start doesn't use them
     * up.
     */
    static final int FIRST_SINGLE = 6 * SERVERS;

    /** Each server changes those that are its number plus a multiple of {@link #SERVERS}. */
    static final int KEYS = FIRST_SINGLE + 1_000 * SERVERS;

    /** The milliseconds after two changes. All servers together make about 120 a second. */
    private static final long WRITE_PAUSE = 50;

    private final PrintStream out = System.out;
    private final String url;
    private final int number;
    private final InvalidatingCacheManager caches;
    private final InvalidatingCache cache;
    private volatile boolean running = true;
    private volatile boolean quiet;
    private volatile boolean single;
    private volatile boolean busy;

    private ClusterServer(String url, int number, String transport) throws Exception {
        this.url = url;
        this.number = number;
        caches =
                new InvalidatingCacheManager(
                        List.of(
                                CacheRegion.named(REGION)
                                        .maximumSize(100_000)
                                        .replication(ReplicationMode.REMOVALS)
                                        .build()),
                        new InvalidationChannel(transport(transport)),
                        Collections.emptySet());
        cache = caches.getCache(REGION);
    }

    public static void main(String[] args) throws Exception {
        final ClusterServer server = new ClusterServer(args[0], Integer.parseInt(args[1]), args[2]);
        final Thread reader = server.thread("reader", server::read);
        final Thread writer = server.thread("writer", server::write);
        try (BufferedReader commands =
                new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            // Without a line the test has ended, and so does this server
            for (String line = commands.readLine();
                    line != null && !"stop".equals(line);
                    line = commands.readLine()) {
                server.command(line.split(" "));
            }
        }
        server.running = false;
        writer.join();
        reader.join();
        server.caches.close();
        System.exit(0);
    }

    private InvalidationTransport transport(String name) throws Exception {
        if ("jgroups".equals(name)) {
            return new JGroupsInvalidationTransport(
                    "properties/jgroups.xml", JGroupsInvalidationTransport.DEFAULT_CLUSTER_NAME);
        }
        final JDBCPool pool = new JDBCPool();
        pool.setUrl(url);
        pool.setUser(System.getProperty("jgroups.connection.username"));
        pool.setPassword(System.getProperty("jgroups.connection.password"));
        return new DatabaseInvalidationTransport(
                pool,
                DatabaseInvalidationTransport.DEFAULT_POLL_INTERVAL,
                DatabaseInvalidationTransport.DEFAULT_KEEP);
    }

    private void command(String[] words) {
        switch (words[0]) {
            case "burst":
                burst(Integer.parseInt(words[1]));
                break;
            case "busy":
                busy();
                break;
            case "calm":
                busy = false;
                break;
            case "single":
                single = true;
                break;
            case "quiet":
                quiet = true;
                break;
            default:
                throw new IllegalArgumentException(words[0]);
        }
    }

    /** Removes many keys at once, as an import does. */
    private void burst(int count) {
        for (int i = 0; i < count; i++) {
            cache.evict("burst-" + number + "-" + i);
        }
        print("SENT " + System.nanoTime());
    }

    /** Keeps every processor busy with two threads each, until the command "calm". */
    private void busy() {
        busy = true;
        for (int i = 0; i < 2 * Runtime.getRuntime().availableProcessors(); i++) {
            thread(
                    "busy-" + i,
                    () -> {
                        double value = 1;
                        while (busy) {
                            value = Math.sin(value) + 1;
                        }
                        if (value < 0) {
                            print("");
                        }
                    });
        }
    }

    private void read() throws Exception {
        final long[] versions = new long[KEYS];
        final long[] served = new long[KEYS];
        boolean ready = false;
        try (Connection connection = connect();
                PreparedStatement select =
                        connection.prepareStatement("SELECT VERSION FROM TRUTH WHERE ID = ?")) {
            while (running) {
                for (int key = 0; key < KEYS; key++) {
                    final long version = get(select, key);
                    if (version != versions[key] && versions[key] != 0) {
                        print("S " + key + " " + versions[key] + " " + served[key]);
                    }
                    versions[key] = version;
                    served[key] = System.nanoTime();
                }
                if (!ready) {
                    ready = true;
                    print("READY");
                }
                Thread.sleep(1);
            }
        }
        for (int key = 0; key < KEYS; key++) {
            print("S " + key + " " + versions[key] + " " + served[key]);
            print("F " + key + " " + versions[key]);
        }
    }

    private long get(PreparedStatement select, int key) throws SQLException {
        final Object cached = cache.getNativeCache().getIfPresent(key);
        if (cached != null) {
            return (Long) cached;
        }
        long version = version(select, key);
        while (true) {
            cache.getNativeCache().put(key, version);
            // A change committed between the read and the put has sent its removal too early to
            // remove this entry. That is a matter of the cache's users, not of the transport.
            final long again = version(select, key);
            if (again == version) {
                return version;
            }
            version = again;
        }
    }

    private static long version(PreparedStatement select, int key) throws SQLException {
        select.setInt(1, key);
        try (ResultSet row = select.executeQuery()) {
            row.next();
            return row.getLong(1);
        }
    }

    private void write() throws Exception {
        try (Connection connection = connect();
                PreparedStatement update =
                        connection.prepareStatement(
                                "UPDATE TRUTH SET VERSION = VERSION + 1 WHERE ID = ?");
                PreparedStatement nextSingle =
                        connection.prepareStatement(
                                "SELECT MIN(ID) FROM TRUTH WHERE ID >= ? AND VERSION = 1"
                                        + " AND MOD(ID, ?) = ?");
                PreparedStatement select =
                        connection.prepareStatement("SELECT VERSION FROM TRUTH WHERE ID = ?")) {
            for (int key = number; running; key += SERVERS) {
                if (quiet) {
                    Thread.sleep(10);
                    continue;
                }
                if (key >= FIRST_SINGLE) {
                    key = number;
                }
                change(update, select, key);
                if (single) {
                    nextSingle.setInt(1, FIRST_SINGLE);
                    nextSingle.setInt(2, SERVERS);
                    nextSingle.setInt(3, number);
                    try (ResultSet row = nextSingle.executeQuery()) {
                        row.next();
                        final int next = row.getInt(1);
                        if (!row.wasNull()) {
                            change(update, select, next);
                        }
                    }
                }
                Thread.sleep(WRITE_PAUSE);
            }
        }
    }

    private void change(PreparedStatement update, PreparedStatement select, int key)
            throws SQLException {
        update.setInt(1, key);
        update.executeUpdate();
        final long committed = System.nanoTime();
        // Only this server writes the key
        print("W " + key + " " + version(select, key) + " " + committed);
        cache.evict(key);
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(
                url,
                System.getProperty("jgroups.connection.username"),
                System.getProperty("jgroups.connection.password"));
    }

    private void print(String line) {
        synchronized (out) {
            out.println(line);
            out.flush();
        }
    }

    private Thread thread(String name, Work work) {
        final Thread thread =
                new Thread(
                        () -> {
                            try {
                                work.run();
                            } catch (Exception e) {
                                e.printStackTrace();
                                Runtime.getRuntime().halt(1);
                            }
                        },
                        name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    @FunctionalInterface
    private interface Work {
        void run() throws Exception;
    }
}
