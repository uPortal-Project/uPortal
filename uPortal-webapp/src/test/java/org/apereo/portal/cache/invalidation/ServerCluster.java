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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.hsqldb.server.Server;

/**
 * A cluster of {@link ClusterServer}s, each in a JVM of its own, on one database. The servers read
 * and write all the time. For each change, {@link #staleness} is how long another server still
 * served the value before it.
 */
final class ServerCluster implements AutoCloseable {

    private static final long WAIT_SECONDS = 60;

    private final Path logs;
    private final String transport;
    private final String url;
    private final String username;
    private final String password;
    private final Connection connection;
    private final List<Member> members = new ArrayList<>();

    /** HSQLDB, or null with the database of the uportal.test.db.* system properties. */
    private Server database;

    /** When each version of a key was committed, by "key version". */
    private final Map<String, Long> committed = new ConcurrentHashMap<>();

    private final List<Served> served = Collections.synchronizedList(new ArrayList<>());

    /**
     * @param transport as in org.apereo.portal.cache.cluster.transport
     */
    ServerCluster(Path logs, String transport) throws Exception {
        this.logs = logs;
        this.transport = transport;
        // JGroups doesn't need another database: its servers only find each other there
        final boolean given = TransportTables.url() != null && "database".equals(transport);
        url = given ? TransportTables.url() : startDatabase();
        username = given ? TransportTables.username() : "sa";
        password = given ? TransportTables.password() : "";
        connection = DriverManager.getConnection(url, username, password);
        try {
            createTables();
        } catch (SQLException | IOException e) {
            close();
            throw e;
        }
    }

    private String startDatabase() throws IOException {
        final int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        database = new Server();
        database.setSilent(true);
        database.setLogWriter(null);
        database.setAddress("127.0.0.1");
        database.setPort(port);
        database.setDatabaseName(0, "cluster");
        database.setDatabasePath(0, "mem:cluster-" + UUID.randomUUID() + ";hsqldb.tx=mvcc");
        database.start();
        return "jdbc:hsqldb:hsql://127.0.0.1:" + port + "/cluster";
    }

    private void stopDatabase() {
        if (database != null) {
            database.shutdown();
        }
    }

    private void createTables() throws SQLException, IOException {
        try (Statement statement = connection.createStatement()) {
            if ("jgroups".equals(transport)) {
                // As in properties/db/tables.xml
                statement.execute(
                        "CREATE TABLE JGROUPSPING (own_addr VARCHAR(200) NOT NULL, cluster_name"
                                + " VARCHAR(200) NOT NULL, ping_data VARBINARY(5000), PRIMARY KEY"
                                + " (own_addr, cluster_name))");
            }
            TransportTables.create(connection);
            statement.execute("DROP TABLE IF EXISTS TRUTH");
            statement.execute(
                    "CREATE TABLE TRUTH (ID INTEGER NOT NULL, WRITER INTEGER NOT NULL, VERSION"
                            + " INTEGER NOT NULL, PRIMARY KEY (ID))");
        }
        connection.setAutoCommit(false);
        try (PreparedStatement insert =
                connection.prepareStatement("INSERT INTO TRUTH VALUES (?, ?, 1)")) {
            for (int key = 0; key < ClusterServer.KEYS; key++) {
                insert.setInt(1, key);
                insert.setInt(2, key % ClusterServer.SERVERS);
                insert.addBatch();
            }
            insert.executeBatch();
        }
        connection.commit();
        connection.setAutoCommit(true);
    }

    /**
     * Starts the servers, and waits until each one has seen a change of every other. Then they also
     * change the keys that change once.
     *
     * @return the {@link System#nanoTime()} after that
     */
    long start() throws Exception {
        for (int number = 0; number < ClusterServer.SERVERS; number++) {
            members.add(start(number));
        }
        for (Member member : members) {
            member.await("server " + member.number + " to start", () -> member.ready);
        }
        for (Member member : members) {
            member.await(
                    "changes of the other servers on server " + member.number,
                    () -> member.heardFrom.size() == ClusterServer.SERVERS - 1);
        }
        for (Member member : members) {
            member.command("single");
        }
        return System.nanoTime();
    }

    private Member start(int number) throws IOException {
        final ProcessBuilder builder =
                new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-Xmx256m",
                        "-Djgroups.connection.url=" + url,
                        "-Djgroups.connection.username=" + username,
                        "-Djgroups.connection.password=" + password,
                        "-Djgroups.connection.driver_class=org.hsqldb.jdbc.JDBCDriver",
                        "-Dorg.apereo.portal.jgroups.auth.token=cluster-test",
                        "-DuPortal.cacheManager.jgroups.bind_addr=127.0.0.1",
                        ClusterServer.class.getName(),
                        url,
                        String.valueOf(number),
                        transport);
        builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
        final File log = logs.resolve("server-" + number + ".log").toFile();
        builder.redirectError(log);
        return new Member(number, builder.start(), log);
    }

    /** The server with the given number, from 0. */
    Member member(int number) {
        return members.get(number);
    }

    /**
     * Ends the changes, waits, and ends all servers. Each one must then have served the version of
     * every key that the database has. Without this, a removal that never arrives could go
     * unnoticed, because the next change of the same key repairs it.
     *
     * @param bound the milliseconds that the servers get for the last changes
     */
    void settleAndStop(long bound) throws Exception {
        for (Member member : members) {
            member.command("quiet");
        }
        // More than the bound, so that a server which stays behind exceeds it
        Thread.sleep(bound + 1_000);
        for (Member member : members) {
            member.command("stop");
        }
        for (Member member : members) {
            member.awaitEnd();
        }
        final Map<Integer, Long> truth = new HashMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("SELECT ID, VERSION FROM TRUTH")) {
            while (row.next()) {
                truth.put(row.getInt(1), row.getLong(2));
            }
        }
        for (int key = ClusterServer.KEYS - ClusterServer.SERVERS;
                key < ClusterServer.KEYS;
                key++) {
            assertEquals(1L, truth.get(key), "A server ran out of keys that change once");
        }
        for (Member member : members) {
            final Map<Integer, Long> stale = new HashMap<>(truth);
            stale.entrySet().removeAll(member.last.entrySet());
            assertEquals(
                    Collections.emptyMap(),
                    stale,
                    "Keys whose version server " + member.number + " didn't serve at the end");
        }
    }

    /**
     * For each change and each server that had the value before it, the milliseconds for which the
     * server went on serving that value, sorted. The time that this server or the one with the
     * change stood still doesn't count: they can't serve or send then. Call it after {@link
     * #settleAndStop}.
     *
     * @param from counts only changes committed after this {@link System#nanoTime()}
     */
    List<Double> staleness(long from) {
        final List<Double> all = new ArrayList<>();
        for (Served last : served) {
            final Long change = committed.get(last.key + " " + (last.version + 1));
            final int writer = last.key % ClusterServer.SERVERS;
            if (change != null && change >= from && last.member.number != writer) {
                all.add(ranBetween(change, last.time, last.member.number, writer) / 1e6);
                last.member.samples++;
            }
        }
        for (Member member : members) {
            assertTrue(
                    member.samples >= 100,
                    "Server " + member.number + " saw only " + member.samples + " changes");
        }
        Collections.sort(all);
        return all;
    }

    /** The nanoseconds between two times without the pauses of the two servers. */
    private long ranBetween(long from, long to, int reader, int writer) {
        long ran = to - from;
        for (Member member : members) {
            if (member.number == reader || member.number == writer) {
                for (Pause pause : member.pauses) {
                    ran -= Math.max(0, Math.min(to, pause.to) - Math.max(from, pause.from));
                }
            }
        }
        return Math.max(0, ran);
    }

    @Override
    public void close() throws Exception {
        for (Member member : members) {
            member.process.destroyForcibly().waitFor();
        }
        try (connection;
                Statement statement = connection.createStatement()) {
            TransportTables.drop(connection);
            statement.execute("DROP TABLE IF EXISTS TRUTH");
        } finally {
            stopDatabase();
        }
    }

    private record Served(Member member, int key, long version, long time) {}

    private record Pause(long from, long to) {}

    /** One server's process. */
    final class Member {
        final int number;
        final Process process;
        private final File log;
        private final PrintWriter commands;
        private final Thread output;
        private final List<Pause> pauses = Collections.synchronizedList(new ArrayList<>());
        private final Map<Integer, Long> last = new ConcurrentHashMap<>();
        private int samples;

        /** The other servers whose changes this one has seen. */
        private final Set<Integer> heardFrom = ConcurrentHashMap.newKeySet();

        private volatile boolean ready;
        private volatile long sent;

        Member(int number, Process process, File log) {
            this.number = number;
            this.process = process;
            this.log = log;
            commands = new PrintWriter(process.getOutputStream(), true, StandardCharsets.UTF_8);
            output = new Thread(this::readOutput, "server-" + number);
            output.setDaemon(true);
            output.start();
        }

        private void readOutput() {
            try (BufferedReader lines =
                    new BufferedReader(
                            new InputStreamReader(
                                    process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                    final String[] words = line.split(" ");
                    switch (words[0]) {
                        case "READY":
                            ready = true;
                            break;
                        case "W":
                            committed.put(words[1] + " " + words[2], Long.parseLong(words[3]));
                            break;
                        case "S":
                            final int key = Integer.parseInt(words[1]);
                            if (key % ClusterServer.SERVERS != number) {
                                heardFrom.add(key % ClusterServer.SERVERS);
                            }
                            served.add(
                                    new Served(
                                            this,
                                            key,
                                            Long.parseLong(words[2]),
                                            Long.parseLong(words[3])));
                            break;
                        case "F":
                            last.put(Integer.parseInt(words[1]), Long.parseLong(words[2]));
                            break;
                        case "SENT":
                            sent = Long.parseLong(words[1]);
                            break;
                        default:
                            // JGroups prints its address
                            break;
                    }
                }
            } catch (IOException e) {
                // The process was killed
            }
        }

        void command(String command) {
            commands.println(command);
        }

        /** Makes the removals of an import at once, and returns the milliseconds this took. */
        long burst(int count) throws InterruptedException {
            sent = 0;
            final long start = System.nanoTime();
            command("burst " + count);
            await("the burst", () -> sent != 0);
            return (sent - start) / 1_000_000;
        }

        /** Stops the process where it is, as a long garbage collection or a suspended VM does. */
        void pause(long millis) throws Exception {
            final long from = System.nanoTime();
            signal("STOP");
            try {
                Thread.sleep(millis);
            } finally {
                pauses.add(new Pause(from, System.nanoTime()));
                signal("CONT");
            }
        }

        private void signal(String signal) throws Exception {
            final Process kill =
                    new ProcessBuilder("kill", "-" + signal, String.valueOf(process.pid())).start();
            if (kill.waitFor() != 0) {
                throw new IllegalStateException("kill -" + signal + " failed");
            }
        }

        private void awaitEnd() throws Exception {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                throw new AssertionError("Server " + number + " doesn't end, see " + log);
            }
            output.join(10_000);
            assertFalse(output.isAlive(), "The output of server " + number + " didn't end");
            assertEquals(0, process.exitValue(), "Exit code of server " + number + ", see " + log);
        }

        private void await(String what, BooleanSupplier condition) throws InterruptedException {
            final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
            while (!condition.getAsBoolean()) {
                if (System.nanoTime() > end || !process.isAlive()) {
                    throw new AssertionError("No sign of " + what + ", see " + log);
                }
                Thread.sleep(5);
            }
        }
    }
}
