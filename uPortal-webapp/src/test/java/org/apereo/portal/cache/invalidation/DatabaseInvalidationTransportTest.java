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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * {@link DatabaseInvalidationTransport} with several servers on one database, which is HSQLDB or
 * the one of the uportal.test.db.* system properties.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class DatabaseInvalidationTransportTest {

    private static final Duration POLL = Duration.ofMillis(20);

    /**
     * A server that can't read for half of this time reports it. It is long enough that a busy
     * machine doesn't cause that.
     */
    private static final Duration SHORT = Duration.ofSeconds(2);

    private static final Duration LONG = Duration.ofMinutes(10);

    private final org.apache.tomcat.jdbc.pool.DataSource database =
            TransportTables.pool(
                    Objects.requireNonNullElse(
                            TransportTables.url(), "jdbc:hsqldb:mem:invalidation;hsqldb.tx=mvcc"),
                    TransportTables.username(),
                    TransportTables.password());
    private final List<Server> servers = new ArrayList<>();

    @BeforeEach
    public void createTables() throws Exception {
        try (Connection connection = database.getConnection()) {
            TransportTables.create(connection);
        }
    }

    @AfterEach
    public void close() throws Exception {
        for (Server server : servers) {
            server.transport.close();
        }
        try (Connection connection = database.getConnection()) {
            TransportTables.drop(connection);
        }
        database.close(true);
    }

    @Test
    public void eachServerGetsTheBatchesOfTheOthersInOrder() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        final Server c = server(LONG);
        for (int i = 0; i < 50; i++) {
            a.transport.send(new byte[] {1, (byte) i});
            b.transport.send(new byte[] {2, (byte) i});
        }
        await("all batches", () -> c.received.size() == 100 && b.received.size() == 50);
        for (int sender = 1; sender <= 2; sender++) {
            int next = 0;
            for (byte[] batch : c.received) {
                if (batch[0] == sender) {
                    assertEquals(next++, batch[1]);
                }
            }
        }
        assertEquals(0, c.reports.get());
        for (byte[] batch : b.received) {
            assertEquals(1, batch[0], "B gets only what A sent");
        }
    }

    @Test
    public void aBatchLongerThanARowArrivesWhole() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        final byte[] batch = new byte[3 * DatabaseInvalidationTransport.PART_LENGTH + 1];
        new Random(1).nextBytes(batch);
        a.transport.send(batch);
        a.transport.send(new byte[] {7});
        await("both batches", () -> b.received.size() == 2);
        assertArrayEquals(batch, b.received.get(0));
        assertArrayEquals(new byte[] {7}, b.received.get(1));
    }

    @Test
    public void aServerThatStartsLaterGetsOnlyWhatComesAfter() throws Exception {
        final Server a = server(LONG);
        a.transport.send(new byte[] {1});
        final Server b = server(LONG);
        a.transport.send(new byte[] {2});
        await("the second batch", () -> !b.received.isEmpty());
        assertEquals(1, b.received.size());
        assertArrayEquals(new byte[] {2}, b.received.get(0));
        assertEquals(0, b.reports.get());
    }

    @Test
    public void aServerThatStopsHasSentItsLastBatch() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        a.transport.send(new byte[] {1});
        a.transport.close();
        await("the last batch", () -> b.received.size() == 1);
    }

    /** As after a failure whose batch the database didn't keep. */
    @Test
    public void aMissingBatchIsReported() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute(
                    "ALTER TABLE UP_CACHE_BATCH ADD CONSTRAINT REFUSE CHECK (BATCH <> 2)");
        }
        a.transport.send(new byte[] {1});
        try {
            a.transport.send(new byte[] {2});
        } catch (SQLException expected) {
            a.transport.send(new byte[] {3});
        }
        await("a report", () -> b.reports.get() == 1);
        assertEquals(2, b.received.size());
        assertArrayEquals(new byte[] {3}, b.received.get(1));
    }

    @Test
    public void aServerWhoseRowIsGoneReportsItAndComesBack() throws Exception {
        final Server a = server(SHORT);
        final Server b = server(SHORT);
        execute("DELETE FROM UP_CACHE_SERVER");
        await("both reports", () -> a.reports.get() > 0 && b.reports.get() > 0);
        await("both rows", () -> count("UP_CACHE_SERVER") == 2);
        a.transport.send(new byte[] {1});
        await("a batch", () -> b.received.size() == 1);
    }

    /**
     * A server hangs in the middle of a change to its row. The others go on reading although they
     * can't delete that row.
     */
    @Test
    public void aServerThatHangsInATransactionDoesNotStopTheOthers() throws Exception {
        // Longer than a statement may wait, which is a second here
        final Duration keep = Duration.ofSeconds(3);
        final Server hanging = server(keep);
        final Server a = server(keep);
        final Server b = server(keep);
        a.transport.send(new byte[] {1});
        await("a first batch", () -> b.received.size() == 1);
        hanging.dataSource.failing = true;
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.executeUpdate(
                    "UPDATE UP_CACHE_SERVER SET LAST_BATCH = LAST_BATCH + 1 WHERE SERVER_ID = '"
                            + hanging.transport.getServerId()
                            + "'");
            final long end = System.nanoTime() + 3 * keep.toNanos();
            int sent = 1;
            while (System.nanoTime() < end) {
                a.transport.send(new byte[] {(byte) ++sent});
                final int expected = sent;
                await("batch " + sent, () -> b.received.size() == expected);
                Thread.sleep(20);
            }
            assertTrue(b.transport.isConnected());
            // It may have changed data that the hanging transaction would tell of
            assertEquals(1, a.reports.get(), "A's reports");
            assertEquals(1, b.reports.get(), "B's reports");
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }

    /**
     * On SQL Server a read can leave out a locked row. Here B locks its row right after its start,
     * before A has read it once. A reads B's batch all the same.
     */
    @Test
    public void aNewServerThatHangsInATransactionIsReported() throws Exception {
        // B's batch must stay until A can read it
        final Duration keep = Duration.ofSeconds(3);
        final Server b = new Server(new TestDataSource(database), keep);
        servers.add(b);
        final Server a = new Server(new TestDataSource(database), keep);
        servers.add(a);
        a.dataSource.lockedOnSqlServer = b.transport.getServerId();
        a.transport.start(a);
        b.transport.start(b);
        b.transport.send(new byte[] {1});
        b.dataSource.failing = true;
        await("the batch", () -> a.received.size() == 1);
        await("the report", () -> a.reports.get() == 1);
        a.dataSource.lockedOnSqlServer = "none";
        b.dataSource.failing = false;
        b.transport.send(new byte[] {2});
        await("the next batch", () -> a.received.size() == 2);
        assertEquals(1, a.reports.get());
    }

    /** A server sends and then hangs with its row locked, before the others have read the batch. */
    @Test
    public void aServerThatHangsAfterASendHasSentItsBatch() throws Exception {
        final Server hanging = server(LONG);
        final Server a = server(LONG);
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement()) {
            a.dataSource.reads.lock();
            try {
                hanging.transport.send(new byte[DatabaseInvalidationTransport.PART_LENGTH + 1]);
                hanging.dataSource.failing = true;
                connection.setAutoCommit(false);
                statement.executeUpdate(
                        "UPDATE UP_CACHE_SERVER SET HEARTBEAT = HEARTBEAT + 1 WHERE SERVER_ID = '"
                                + hanging.transport.getServerId()
                                + "'");
            } finally {
                a.dataSource.reads.unlock();
            }
            await("the batch", () -> a.received.size() == 1);
            assertEquals(
                    DatabaseInvalidationTransport.PART_LENGTH + 1,
                    a.received.get(0).length,
                    "The length of the batch");
            assertEquals(0, a.reports.get(), "A's reports");
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }

    /**
     * In a large table, SQL Server can lock pages in place of rows, and a read then waits. It
     * doesn't each time: without ROWLOCK this test failed there in most runs.
     */
    @Test
    public void aServerThatHangsWithManyUnreadBatchesDoesNotStopReading() throws Exception {
        final int many = 12_000;
        final Server hanging = server(LONG);
        final Server a = server(LONG);
        final Server b = server(LONG);
        hanging.dataSource.failing = true;
        final String id = hanging.transport.getServerId();
        final String newest =
                "UPDATE UP_CACHE_SERVER SET LAST_BATCH = %d WHERE SERVER_ID = '" + id + "'";
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement();
                PreparedStatement insert =
                        connection.prepareStatement(
                                "INSERT INTO UP_CACHE_BATCH (SERVER_ID, BATCH, PART, DATA)"
                                        + " VALUES (?, ?, 0, ?)")) {
            connection.setAutoCommit(false);
            insert.setString(1, id);
            insert.setBytes(3, new byte[200]);
            // SQL Server plans the first read for the size that the table has then
            a.dataSource.reads.lock();
            b.dataSource.reads.lock();
            try {
                for (int batch = 1; batch <= many; batch++) {
                    insert.setInt(2, batch);
                    insert.addBatch();
                }
                insert.executeBatch();
                statement.executeUpdate(String.format(newest, many));
                connection.commit();
                insert.setInt(2, many + 1);
                insert.executeUpdate();
                statement.executeUpdate(String.format(newest, many + 1));
            } finally {
                b.dataSource.reads.unlock();
                a.dataSource.reads.unlock();
            }
            await("the batches", () -> a.received.size() == many);
            b.transport.send(new byte[] {2});
            await("a batch of another server", () -> a.received.size() == many + 1);
            assertEquals(0, a.reports.get(), "A's reports");
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }

    /** A send waits for the database, and this server still reads what the others send. */
    @Test
    public void aSendThatHangsDoesNotStopReading() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        a.dataSource.commits.lock();
        final Thread sender = new Thread(() -> a.send(1));
        try {
            sender.start();
            await("the hanging send", () -> a.dataSource.commits.hasQueuedThreads());
            b.transport.send(new byte[] {2});
            await("a batch", () -> a.received.size() == 1);
            b.transport.send(new byte[] {3});
            await("the next batch", () -> a.received.size() == 2);
        } finally {
            a.dataSource.commits.unlock();
        }
        sender.join();
        await("the sent batch", () -> b.received.size() == 1);
        assertEquals(0, a.reports.get() + b.reports.get());
    }

    /**
     * An update that finds no row locks the gap in MySQL and MariaDB. Servers that start together
     * would then block each other's insert.
     */
    @Test
    public void aStartingServerInsertsItsRowWithoutAnUpdate() throws Exception {
        final Server a = server(LONG);
        final List<String> writes = new ArrayList<>(a.dataSource.statements);
        writes.removeIf(sql -> sql.startsWith("SELECT"));
        assertEquals(1, writes.size());
        assertTrue(writes.get(0).startsWith("INSERT INTO UP_CACHE_SERVER"), writes.get(0));
    }

    /** Otherwise the others would take it for a server that crashed, and empty their caches. */
    @Test
    public void aStartThatFailsAfterItsInsertEndsInOrder() throws Exception {
        final Server a = new Server(new TestDataSource(database), LONG);
        a.dataSource.failingServers = true;
        assertThrows(SQLException.class, () -> a.transport.start(a));
        a.transport.close();
        assertEquals(1, count("UP_CACHE_SERVER WHERE HEARTBEAT = -1"));
    }

    @Test
    public void aMissingTableStopsTheStartAndIsNamed() throws Exception {
        for (String table : List.of("UP_CACHE_BATCH", "UP_CACHE_SERVER")) {
            execute("DROP TABLE " + table);
            final Server a = new Server(new TestDataSource(database), LONG);
            final IllegalStateException e =
                    assertThrows(IllegalStateException.class, () -> a.transport.start(a));
            assertTrue(e.getMessage().contains(table), e.getMessage());
            assertTrue(e.getMessage().contains("docs/UPGRADING-6.0.md"), e.getMessage());
            a.transport.close();
        }
    }

    /** A server that crashed may have changed data without sending the removal. */
    @Test
    public void aServerThatGoesWithoutAnOrderlyEndIsReported() throws Exception {
        final Server a = server(SHORT);
        final Server b = server(LONG);
        b.dataSource.failing = true;
        await("the report", () -> a.reports.get() == 1);
        await("the deletion", () -> count("UP_CACHE_SERVER") == 1);
    }

    /** A send at the shutdown fails, though the database has kept it: no batch is missing. */
    @Test
    public void aServerWhoseLastSendFailedHasNoOrderlyEnd() throws Exception {
        final Server a = server(SHORT);
        final Server b = server(LONG);
        b.dataSource.failingCommits = true;
        assertThrows(SQLException.class, () -> b.transport.send(new byte[] {1}));
        b.dataSource.failingCommits = false;
        b.transport.close();
        await("the report", () -> a.reports.get() == 1);
    }

    /** The others reported it when it fell silent, and again for what it couldn't send later. */
    @Test
    public void aServerThatCouldNotWriteIsReportedAgainWhenItEnds() throws Exception {
        final Server a = server(SHORT);
        final Server b = server(SHORT);
        b.dataSource.commits.lock();
        final Thread sender = new Thread(() -> b.send(1));
        try {
            sender.start();
            await("the report", () -> a.reports.get() == 1);
            assertTrue(b.transport.isConnected(), "B still reads");
        } finally {
            b.dataSource.failingCommits = true;
            b.dataSource.commits.unlock();
        }
        sender.join();
        assertEquals(1, b.failedSends.get());
        b.dataSource.failingCommits = false;
        final int before = a.reports.get();
        b.transport.close();
        await("another report", () -> a.reports.get() > before);
    }

    /** The table of the batches is locked for long, and the other one isn't. */
    @Test
    public void aServerThatCannotReadBatchesReportsItTwice() throws Exception {
        // B must not delete the batch before A can read it
        final Duration keep = Duration.ofSeconds(6);
        final Server a = server(keep);
        final Server b = server(keep);
        a.dataSource.failingBatches = true;
        b.transport.send(new byte[] {1});
        await("a to be cut off", () -> !a.transport.isConnected());
        await("the report", () -> a.reports.get() == 1);
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(1, a.reports.get());
        a.dataSource.failingBatches = false;
        await("the batch", () -> a.received.size() == 1);
        await("a report for the time since the first", () -> a.reports.get() == 2);
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(2, a.reports.get());
    }

    /**
     * On SQL Server a read can leave out a locked row. A already knows of a batch that it couldn't
     * read, so it has to try again although B's row is locked.
     */
    @Test
    public void aBatchOfALockedServerIsReadAgain() throws Exception {
        final Duration keep = Duration.ofSeconds(6);
        final Server a = new Server(new TestDataSource(database), keep);
        servers.add(a);
        a.dataSource.lockedOnSqlServer = "none";
        a.transport.start(a);
        final Server b = server(keep);
        a.dataSource.failingBatches = true;
        b.transport.send(new byte[] {1});
        await("the report", () -> a.reports.get() == 1);
        a.dataSource.lockedOnSqlServer = b.transport.getServerId();
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(1, a.reports.get());
        assertFalse(a.transport.isConnected(), "A can't read B's batch");
        a.dataSource.failingBatches = false;
        await("the batch", () -> a.received.size() == 1);
    }

    /** The channel had one more removal when the server ended. */
    @Test
    public void aSendAfterTheEndTakesTheOrderlyMarkBack() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        b.transport.close();
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(0, a.reports.get());
        b.send(1);
        assertEquals(1, b.failedSends.get());
        await("the report", () -> a.reports.get() == 1);
    }

    /** Another server has deleted the row of one that ends without having sent all. */
    @Test
    public void anEndThatIsNotOrderlyIsMarkedWithoutARow() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        b.dataSource.failingCommits = true;
        b.send(1);
        b.dataSource.failingCommits = false;
        await("the batch", () -> a.received.size() == 1);
        execute(
                "DELETE FROM UP_CACHE_SERVER WHERE SERVER_ID = '"
                        + b.transport.getServerId()
                        + "'");
        await("the report", () -> a.reports.get() == 1);
        b.transport.close();
        await("another report", () -> a.reports.get() == 2);
    }

    /** The channel takes a batch only once, so this one is lost. */
    @Test
    public void aBatchThatFailsIsReported() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        b.failingBatch = true;
        a.transport.send(new byte[] {1});
        await("the report", () -> b.reports.get() == 1);
        a.transport.send(new byte[] {2});
        await("the next batch", () -> b.received.size() == 1);
    }

    /** The newest batch is missing, so no later one shows the gap. */
    @Test
    public void aMissingNewestBatchIsReported() throws Exception {
        final Server a = server(LONG);
        final Server b = server(LONG);
        execute(
                "UPDATE UP_CACHE_SERVER SET LAST_BATCH = 1 WHERE SERVER_ID = '"
                        + a.transport.getServerId()
                        + "'");
        await("the report", () -> b.reports.get() == 1);
    }

    /** Another server deleted this one's row, and a send brings it back before the next poll. */
    @Test
    public void aRowThatComesBackBetweenTwoReadsIsReportedOnce() throws Exception {
        final Server a = server(LONG);
        a.dataSource.reads.lock();
        try {
            await("a waiting read", () -> a.dataSource.reads.hasQueuedThreads());
            execute("DELETE FROM UP_CACHE_SERVER");
            a.send(1);
        } finally {
            a.dataSource.reads.unlock();
        }
        await("the report", () -> a.reports.get() == 1);
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(1, a.reports.get());
    }

    /** A server stood still for long. The others have deleted nothing it would miss. */
    @Test
    public void aServerThatStoodStillReportsIt() throws Exception {
        final Server a = server(SHORT);
        a.dataSource.reads.lock();
        try {
            await("a waiting read", () -> a.dataSource.reads.hasQueuedThreads());
            Thread.sleep(SHORT.toMillis());
        } finally {
            a.dataSource.reads.unlock();
        }
        await("the report", () -> a.reports.get() == 1);
    }

    /** A silent server goes on between the look at its row and the deletion. */
    @Test
    public void aServerThatGoesOnIsNotDeleted() throws Exception {
        final Server a = server(SHORT);
        a.dataSource.deletions.lock();
        try {
            execute("INSERT INTO UP_CACHE_SERVER VALUES ('other', 0, 1)");
            await("a deletion", () -> a.dataSource.deletions.hasQueuedThreads());
            execute("UPDATE UP_CACHE_SERVER SET HEARTBEAT = 2 WHERE SERVER_ID = 'other'");
        } finally {
            a.dataSource.deletions.unlock();
        }
        Thread.sleep(SHORT.toMillis() / 2);
        assertEquals(2, count("UP_CACHE_SERVER"));
    }

    /** What was missed is reported although the first try to report it fails. */
    @Test
    public void aFailedReportIsMadeAgain() throws Exception {
        final Server a = server(LONG);
        a.failingReports = 2;
        execute("DELETE FROM UP_CACHE_SERVER");
        await("the third report", () -> a.reports.get() >= 1);
        assertEquals(0, a.failingReports);
    }

    @Test
    public void closingDoesNotWaitForASendThatHangs() throws Exception {
        final Server a = server(LONG);
        a.dataSource.commits.lock();
        final Thread sender = new Thread(() -> a.send(1));
        try {
            sender.start();
            await("the hanging send", () -> a.dataSource.commits.hasQueuedThreads());
            final long start = System.nanoTime();
            a.transport.close();
            assertTrue(System.nanoTime() - start < Duration.ofSeconds(15).toNanos());
        } finally {
            a.dataSource.commits.unlock();
        }
        sender.join();
        await("the mark of the end", () -> count("UP_CACHE_SERVER WHERE HEARTBEAT = -1") == 1);
    }

    /** With a short time, a batch and a server that ended go soon. */
    @Test
    public void oldBatchesAndServersThatEndedAreDeleted() throws Exception {
        final Duration keep = SHORT;
        final Server a = server(keep);
        final Server b = server(keep);
        final Server c = server(keep);
        a.transport.send(new byte[] {1});
        c.transport.send(new byte[] {2});
        await("both batches", () -> b.received.size() == 2);
        assertEquals(2, count("UP_CACHE_BATCH"));
        c.transport.close();
        await("no batches", () -> count("UP_CACHE_BATCH") == 0);
        await("two servers", () -> count("UP_CACHE_SERVER") == 2);
        a.transport.send(new byte[] {3});
        await("a later batch", () -> b.received.size() == 3);
        assertEquals(0, a.reports.get() + b.reports.get(), "C ended in order");
    }

    @Test
    public void aServerThatCannotReadIsNotConnectedAndReportsItLater() throws Exception {
        final Server a = server(SHORT);
        final Server b = server(LONG);
        assertTrue(a.transport.isConnected());
        a.dataSource.failingServers = true;
        await("a to be cut off", () -> !a.transport.isConnected());
        Thread.sleep(10 * POLL.toMillis());
        assertEquals(0, a.reports.get(), "Nothing to report without the database");
        a.dataSource.failingServers = false;
        await("a report", () -> a.reports.get() == 1);
        await("a to be back", a.transport::isConnected);
        b.transport.send(new byte[] {1});
        await("a batch", () -> a.received.size() == 1);
        a.transport.close();
        assertFalse(a.transport.isConnected());
    }

    private Server server(Duration keep) throws Exception {
        final Server server = new Server(new TestDataSource(database), keep);
        servers.add(server);
        server.transport.start(server);
        return server;
    }

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        final long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "Timed out waiting for " + what);
            Thread.sleep(10);
        }
    }

    private void execute(String sql) throws Exception {
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private int count(String table) {
        try (Connection connection = database.getConnection();
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            row.next();
            return row.getInt(1);
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    private static final class Server implements InvalidationTransport.Receiver {
        final TestDataSource dataSource;
        final DatabaseInvalidationTransport transport;
        final List<byte[]> received = new CopyOnWriteArrayList<>();
        final AtomicInteger reports = new AtomicInteger();
        final AtomicInteger failedSends = new AtomicInteger();
        volatile int failingReports;
        volatile boolean failingBatch;

        Server(TestDataSource dataSource, Duration keep) {
            this.dataSource = dataSource;
            transport = new DatabaseInvalidationTransport(dataSource.proxy(), POLL, keep);
        }

        /** A failure is counted: the tests look at what the others see. */
        void send(int value) {
            try {
                transport.send(new byte[] {(byte) value});
            } catch (Exception e) {
                failedSends.incrementAndGet();
            }
        }

        @Override
        public void receive(byte[] batch) {
            if (failingBatch) {
                failingBatch = false;
                throw new OutOfMemoryError("The test lets this batch fail");
            }
            received.add(batch);
        }

        @Override
        public void membersMerged() {
            throw new AssertionError("Only for a split");
        }

        @Override
        public void batchesMissed() {
            if (failingReports > 0) {
                failingReports--;
                throw new IllegalStateException("The test lets this report fail");
            }
            reports.incrementAndGet();
        }
    }

    /** The database as one server sees it: gone, or with commits that hang. */
    private static final class TestDataSource {
        final ReentrantLock commits = new ReentrantLock();
        final List<String> statements = new CopyOnWriteArrayList<>();
        final ReentrantLock reads = new ReentrantLock();
        final ReentrantLock deletions = new ReentrantLock();
        volatile boolean failing;
        volatile boolean failingCommits;
        volatile boolean failingBatches;
        volatile boolean failingServers;

        /**
         * If not null, the database says that it is SQL Server, and a read with READPAST leaves out
         * the row of this server.
         */
        volatile String lockedOnSqlServer;

        private final DataSource database;

        TestDataSource(DataSource database) {
            this.database = database;
        }

        /** A DataSource has many methods, and the transport calls only this one. */
        DataSource proxy() {
            return (DataSource)
                    Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {DataSource.class},
                            (proxy, method, arguments) -> getConnection());
        }

        private Connection getConnection() throws SQLException {
            if (failing) {
                throw new SQLException("The test has cut this server off");
            }
            final Connection connection = database.getConnection();
            return (Connection)
                    Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {Connection.class},
                            (proxy, method, arguments) -> {
                                if ("commit".equals(method.getName())) {
                                    passThrough(commits);
                                    if (failingCommits) {
                                        connection.commit();
                                        throw new SQLException(
                                                "The test hides that this was committed");
                                    }
                                }
                                if (lockedOnSqlServer != null) {
                                    if ("getMetaData".equals(method.getName())) {
                                        final DatabaseMetaData data = mock(DatabaseMetaData.class);
                                        when(data.getDatabaseProductName())
                                                .thenReturn("Microsoft SQL Server");
                                        return data;
                                    }
                                    if ("prepareStatement".equals(method.getName())) {
                                        arguments[0] = withoutHints((String) arguments[0]);
                                    }
                                }
                                if ("prepareStatement".equals(method.getName())) {
                                    statements.add((String) arguments[0]);
                                    final String sql = (String) arguments[0];
                                    if (failingBatches && sql.startsWith("SELECT BATCH")
                                            || failingServers
                                                    && sql.startsWith("SELECT SERVER_ID")) {
                                        throw new SQLException("The test lets this read fail");
                                    }
                                    if (sql.startsWith("SELECT SERVER_ID")) {
                                        passThrough(reads);
                                    } else if (sql.startsWith("DELETE FROM UP_CACHE_SERVER")) {
                                        passThrough(deletions);
                                    }
                                }
                                try {
                                    return method.invoke(connection, arguments);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
        }

        /** The statement for HSQLDB, which doesn't know the hints. */
        private String withoutHints(String sql) {
            return sql.replace(
                            "FROM UP_CACHE_SERVER WITH (READPAST, ROWLOCK)",
                            "FROM UP_CACHE_SERVER WHERE SERVER_ID <> '" + lockedOnSqlServer + "'")
                    .replace(" WITH (READPAST, ROWLOCK)", "")
                    .replace(" WITH (NOLOCK)", "");
        }

        /** Waits while the test has the lock. */
        private static void passThrough(ReentrantLock lock) {
            lock.lock();
            lock.unlock();
        }
    }
}
