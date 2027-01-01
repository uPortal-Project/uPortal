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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends invalidation batches through two tables of the portal's database, so that the servers need
 * no connections to each other. Each server polls the tables.
 *
 * <p>{@code UP_CACHE_SERVER} has a row for each server with the number of its newest batch. {@code
 * UP_CACHE_BATCH} has the batches. A sender writes both in one transaction, and a reader reads the
 * batches of a server only when that server's number has moved. The numbers are each server's own,
 * so transactions that commit at the same time can't hide a batch from a reader.
 *
 * <p>No time is stored, and the clocks of two servers are never compared. A server counts another
 * one as gone when it has seen no change of its row for {@code keep}, and deletes its rows. Each
 * server deletes its own batches when they are that old.
 *
 * <p>A server reports {@link Receiver#batchesMissed()}, which empties its caches, when it hasn't
 * read for half of that time, finds its own row deleted or misses a batch. It also does when
 * another server falls silent or its row goes away without the mark of an orderly end: that server
 * may have changed data and stopped before it could send the removal. One case is left: a server
 * that can read and not write, and still changes data. The others empty their caches when it falls
 * silent, and not again until it can write or ends.
 *
 * <p>One thread only reads, and one only shows that this server runs. What can wait for a lock of a
 * server that hangs is in a third one. Not every database ends such a wait after a timeout.
 */
public final class DatabaseInvalidationTransport implements InvalidationTransport {

    public static final Duration DEFAULT_POLL_INTERVAL = Duration.ofMillis(500);
    public static final Duration DEFAULT_KEEP = Duration.ofMinutes(1);

    /** The length of UP_CACHE_BATCH.DATA in tables.xml. */
    static final int PART_LENGTH = 30_000;

    private static final String READ_SERVERS =
            "SELECT SERVER_ID, LAST_BATCH, HEARTBEAT FROM UP_CACHE_SERVER";

    /** The heartbeat of a server that ended in order. */
    private static final int ENDED = -1;

    /** The same of one that couldn't send all: the others empty their caches. */
    private static final int ENDED_UNSENT = -2;

    private static final Logger logger =
            LoggerFactory.getLogger(DatabaseInvalidationTransport.class);

    private final DataSource dataSource;
    private final long pollMillis;
    private final long keepNanos;
    private final int timeoutSeconds;
    private final String serverId = UUID.randomUUID().toString();

    // The sender's and the heartbeat's thread both write this server's row
    private final Object ownRow = new Object();
    // Guarded by ownRow
    private final Deque<Sent> sent = new ArrayDeque<>();
    private int lastBatch;
    private int heartbeat;

    /** Whether this server has marked its row as ended. Nothing writes it after that. */
    private boolean ended;

    /** Whether a send is under way or the last one failed. */
    private volatile boolean unsent;

    /** Whether the database makes a read wait for a transaction that has the row locked. */
    private volatile boolean readsWaitForLocks;

    // Only start() and the poller's thread use them. A server stays here after its row is gone: the
    // row comes back when its deletion is rolled back, and this server then goes on where it was.
    private final Map<String, Seen> servers = new HashMap<>();
    private boolean ownRowSeen = true;

    /** Whether this server has reported that it couldn't read for long. */
    private boolean lateReported;

    /** Whether there is something to report. It stays until the report is made. */
    private boolean missed;

    /** Servers that the poller has seen no sign of for long, with their rows. */
    private volatile Map<String, Row> gone = Map.of();

    /** This server's newest batch that can be deleted, or 0. Only the housekeeper uses it. */
    private int oldBatch;

    /** Whether this server had to insert its row again. */
    private final AtomicBoolean rejoined = new AtomicBoolean();

    private volatile long lastPoll;
    private volatile boolean running;

    /** Whether this server has a row to mark at the end. A start can fail after its insert. */
    private volatile boolean joined;

    private final List<Thread> threads = new ArrayList<>();

    public DatabaseInvalidationTransport(DataSource dataSource) {
        this(dataSource, DEFAULT_POLL_INTERVAL, DEFAULT_KEEP);
    }

    /**
     * @param pollInterval how long a server waits between two reads. The others serve an old entry
     *     for up to this time after a change.
     * @param keep how long batches are kept, and the time after which a silent server is gone
     */
    public DatabaseInvalidationTransport(
            DataSource dataSource, Duration pollInterval, Duration keep) {
        if (pollInterval.isZero()
                || pollInterval.isNegative()
                || pollInterval.multipliedBy(10).compareTo(keep) > 0) {
            throw new IllegalArgumentException(
                    "The poll interval is "
                            + pollInterval.toMillis()
                            + " ms, and has to be from 1 to "
                            + keep.toMillis() / 10);
        }
        this.dataSource = dataSource;
        this.pollMillis = pollInterval.toMillis();
        this.keepNanos = keep.toNanos();
        this.timeoutSeconds = (int) Math.max(1, keep.toSeconds() / 6);
    }

    @Override
    public void start(Receiver receiver) throws Exception {
        requireTables();
        // Inserted without an update before it, which would lock the gap in MySQL and MariaDB. Two
        // servers that start together would then wait for each other.
        inTransaction(connection -> insertOwnRow(connection, heartbeat));
        joined = true;
        // This server's caches are empty, so it needs only what is sent from now on
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);
            readsWaitForLocks =
                    connection
                            .getMetaData()
                            .getDatabaseProductName()
                            .startsWith("Microsoft SQL Server");
            readServers(connection)
                    .forEach((id, row) -> servers.put(id, new Seen(row, row.lastBatch)));
        }
        servers.remove(serverId);
        lastPoll = System.nanoTime();
        running = true;
        startThread("uP-CacheInvalidationPoller", pollMillis, () -> poll(receiver));
        startThread("uP-CacheInvalidationHeartbeat", keepNanos / 6_000_000, this::beat);
        startThread("uP-CacheInvalidationHousekeeper", keepNanos / 6_000_000, this::keepHouse);
    }

    /**
     * A database that was set up before uPortal had the two tables doesn't have them. These reads
     * touch no row, so they never wait for a lock of another server.
     */
    private void requireTables() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement servers =
                            prepare(connection, "SELECT 1 FROM UP_CACHE_SERVER WHERE 1 = 0");
                    PreparedStatement batches =
                            prepare(connection, "SELECT 1 FROM UP_CACHE_BATCH WHERE 1 = 0")) {
                servers.executeQuery().close();
                batches.executeQuery().close();
            } catch (SQLException e) {
                throw new IllegalStateException(
                        "The portal can't read the tables UP_CACHE_SERVER and UP_CACHE_BATCH, through"
                                + " which the servers of a cluster send each other their cache"
                                + " removals. If the database doesn't have them, create them as"
                                + " docs/UPGRADING-6.0.md says. A portal of one server can set"
                                + " org.apereo.portal.cache.cluster.enabled=false instead.",
                        e);
            }
        }
    }

    private void startThread(String name, long pauseMillis, Work work) {
        final Thread thread = new Thread(() -> repeat(name, pauseMillis, work), name);
        thread.setDaemon(true);
        threads.add(thread);
        thread.start();
    }

    private void repeat(String name, long pauseMillis, Work work) {
        boolean failing = false;
        while (running) {
            try {
                Thread.sleep(pauseMillis);
                work.run();
                if (failing) {
                    logger.info("{} works again", name);
                    failing = false;
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception | Error e) {
                // The next round does what this one didn't
                if (running && !failing) {
                    logger.warn("{} failed, will try again", name, e);
                    failing = true;
                }
            }
        }
    }

    @Override
    public void send(byte[] batch) throws Exception {
        unsent = true;
        synchronized (ownRow) {
            if (ended) {
                // It came after the mark of an orderly end, which is wrong now
                markAsEnded();
                throw new IllegalStateException("This server has left the cluster");
            }
            // Also after a failure, which can come after the database has committed
            lastBatch++;
            inTransaction(
                    connection -> {
                        insertBatch(connection, batch);
                        writeOwnRow(connection);
                    });
            unsent = false;
            sent.add(new Sent(lastBatch, System.nanoTime()));
        }
    }

    /**
     * Whether this server could read the tables lately. One that can only read them stays
     * connected: a database that refuses writes would otherwise take every server out at once, and
     * it mostly refuses the changes that the others would have to hear of, too.
     */
    @Override
    public boolean isConnected() {
        return running && System.nanoTime() - lastPoll < keepNanos / 2;
    }

    /**
     * Marks this server's row as ended. The row and the last batches stay for the others, which
     * delete them later.
     */
    @Override
    public void close() {
        running = false;
        for (Thread thread : threads) {
            thread.interrupt();
        }
        for (Thread thread : threads) {
            join(thread);
        }
        if (joined) {
            joined = false;
            // In a thread of its own, because a send that hangs must not keep the portal from
            // ending
            final Thread end = new Thread(this::markAsEnded, "uP-CacheInvalidationEnd");
            end.setDaemon(true);
            end.start();
            join(end);
        }
    }

    private void markAsEnded() {
        synchronized (ownRow) {
            ended = true;
            final int mark = unsent ? ENDED_UNSENT : ENDED;
            try {
                inTransaction(
                        connection -> {
                            if (!updateOwnRow(connection, mark) && mark == ENDED_UNSENT) {
                                insertOwnRow(connection, mark);
                            }
                        });
            } catch (SQLException e) {
                logger.info("Couldn't tell the other servers that this one ends", e);
            }
        }
    }

    private static void join(Thread thread) {
        try {
            thread.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The key of this server's rows, for tests. */
    String getServerId() {
        return serverId;
    }

    private void poll(Receiver receiver) throws SQLException {
        final long now = System.nanoTime();
        final boolean late = now - lastPoll > keepNanos / 2;
        // A row that this thread has seen missing is reported already
        missed |= rejoined.getAndSet(false) && ownRowSeen;
        final boolean lateAgain = late && lateReported;
        try {
            readOthers(now, late, receiver);
            // The caches have filled since the first report, and a server may have ended meanwhile
            missed |= lateAgain;
        } finally {
            // Also when a read failed: what is known to be missed doesn't wait for it
            if (missed) {
                logger.warn("This server may have missed cache removals of the others");
                receiver.batchesMissed();
                missed = false;
            }
        }
        lastPoll = now;
        lateReported = false;
    }

    private void readOthers(long now, boolean late, Receiver receiver) throws SQLException {
        final Map<String, Row> silent = new HashMap<>();
        try (Connection connection = dataSource.getConnection()) {
            // Each read has to see what is committed by then
            connection.setAutoCommit(true);
            final Map<String, Row> rows = readServers(connection);
            final Set<String> locked = readLocked(connection, rows);
            for (String id : locked) {
                // Also one that hangs since its start: when its row can be read, all its batches
                // are new
                if (!id.equals(serverId)) {
                    servers.computeIfAbsent(id, server -> new Seen(new Row(0, 0), 0));
                }
            }
            // Not at each try: once here, and once more when a poll succeeds
            missed |= late && !lateReported;
            lateReported |= late;
            final boolean ownRow = rows.remove(serverId) != null || locked.contains(serverId);
            missed |= ownRowSeen && !ownRow;
            ownRowSeen = ownRow;
            for (Map.Entry<String, Row> entry : rows.entrySet()) {
                final Row row = entry.getValue();
                final boolean isNew = !servers.containsKey(entry.getKey());
                final Seen seen = servers.computeIfAbsent(entry.getKey(), id -> new Seen(row, 0));
                if (isNew || !row.equals(seen.row)) {
                    missed |= row.heartbeat == ENDED_UNSENT;
                    seen.row = row;
                    seen.changed = now;
                    seen.reported = false;
                }
                if (row.lastBatch > seen.lastRead) {
                    readBatches(connection, entry.getKey(), seen, receiver);
                }
            }
            for (String id : locked) {
                // Its number can't be read, so the batches themselves show what is new. They also
                // include those that an earlier poll knew of and couldn't read.
                final Seen seen = servers.get(id);
                if (seen != null) {
                    final int newest = readNewestBatch(connection, id);
                    if (newest > seen.row.lastBatch) {
                        seen.row = new Row(newest, seen.row.heartbeat);
                        seen.changed = now;
                        seen.reported = false;
                    }
                    if (seen.row.lastBatch > seen.lastRead) {
                        readBatches(connection, id, seen, receiver);
                    }
                }
            }
            for (Map.Entry<String, Seen> entry : servers.entrySet()) {
                final Seen seen = entry.getValue();
                if (late) {
                    // While this server stood still it saw nobody's changes
                    seen.changed = now;
                }
                final boolean isSilent = now - seen.changed > keepNanos;
                final boolean isGone =
                        !rows.containsKey(entry.getKey()) && !locked.contains(entry.getKey());
                if ((isSilent || isGone) && !seen.reported) {
                    // Once, whether or not its row can be deleted: it may hang with a lock on it
                    seen.reported = true;
                    if (seen.row.heartbeat >= 0) {
                        logger.warn("The server {} stopped without an orderly end", entry.getKey());
                        missed = true;
                    }
                }
                if (isSilent && !isGone) {
                    silent.put(entry.getKey(), seen.row);
                }
            }
        }
        gone = silent;
    }

    private void keepHouse() throws SQLException {
        // Each in a transaction of its own, so that one that waits for a lock holds no other
        deleteOldBatches(System.nanoTime());
        deleteGoneServers();
    }

    /**
     * The number of the newest batch that a server with a locked row has committed, or 0. It is
     * read before the batches: a batch that is committed during that read could come without its
     * first part.
     */
    private int readNewestBatch(Connection connection, String server) throws SQLException {
        try (PreparedStatement select =
                prepare(
                        connection,
                        "SELECT MAX(BATCH) FROM UP_CACHE_BATCH WITH (READPAST, ROWLOCK)"
                                + " WHERE SERVER_ID = ?")) {
            select.setString(1, server);
            try (ResultSet row = select.executeQuery()) {
                row.next();
                return row.getInt(1);
            }
        }
    }

    /** Reads up to the server's newest batch, and notes when one isn't there. */
    private void readBatches(Connection connection, String server, Seen seen, Receiver receiver)
            throws SQLException {
        try (PreparedStatement select =
                prepare(
                        connection,
                        "SELECT BATCH, DATA FROM UP_CACHE_BATCH"
                                + (readsWaitForLocks ? " WITH (READPAST, ROWLOCK)" : "")
                                + " WHERE SERVER_ID = ? AND BATCH > ? AND BATCH <= ?"
                                + " ORDER BY BATCH, PART")) {
            select.setString(1, server);
            select.setInt(2, seen.lastRead);
            select.setInt(3, seen.row.lastBatch);
            try (ResultSet rows = select.executeQuery()) {
                int batch = 0;
                final ByteArrayOutputStream data = new ByteArrayOutputStream();
                while (rows.next()) {
                    final int next = rows.getInt(1);
                    if (next != batch && batch != 0) {
                        deliver(batch, data, seen, receiver);
                    }
                    batch = next;
                    data.writeBytes(rows.getBytes(2));
                }
                if (batch != 0) {
                    deliver(batch, data, seen, receiver);
                }
            }
        }
        missed |= seen.lastRead != seen.row.lastBatch;
        seen.lastRead = seen.row.lastBatch;
    }

    private void deliver(int batch, ByteArrayOutputStream data, Seen seen, Receiver receiver) {
        final boolean missedBefore = missed || batch != seen.lastRead + 1;
        // Stays when the receiver throws: the channel doesn't take a batch a second time
        missed = true;
        seen.lastRead = batch;
        receiver.receive(data.toByteArray());
        data.reset();
        missed = missedBefore;
    }

    /**
     * The rows as last committed. SQL Server by default makes a read wait for the transaction that
     * has a row locked, so there the read leaves such rows out.
     */
    private Map<String, Row> readServers(Connection connection) throws SQLException {
        final Map<String, Row> rows = new HashMap<>();
        try (PreparedStatement select =
                        prepare(
                                connection,
                                readsWaitForLocks
                                        ? READ_SERVERS + " WITH (READPAST, ROWLOCK)"
                                        : READ_SERVERS);
                ResultSet row = select.executeQuery()) {
            while (row.next()) {
                rows.put(row.getString(1), new Row(row.getInt(2), row.getInt(3)));
            }
        }
        return rows;
    }

    /** The servers whose rows are there, but were left out by {@link #readServers}. */
    private Set<String> readLocked(Connection connection, Map<String, Row> rows)
            throws SQLException {
        final Set<String> locked = new HashSet<>();
        if (readsWaitForLocks) {
            try (PreparedStatement select =
                            prepare(
                                    connection,
                                    "SELECT SERVER_ID FROM UP_CACHE_SERVER WITH (NOLOCK)");
                    ResultSet row = select.executeQuery()) {
                while (row.next()) {
                    if (!rows.containsKey(row.getString(1))) {
                        locked.add(row.getString(1));
                    }
                }
            }
        }
        return locked;
    }

    private void insertBatch(Connection connection, byte[] batch) throws SQLException {
        try (PreparedStatement insert =
                prepare(
                        connection,
                        "INSERT INTO UP_CACHE_BATCH (SERVER_ID, BATCH, PART, DATA)"
                                + " VALUES (?, ?, ?, ?)")) {
            int part = 0;
            for (int from = 0; from < batch.length; from += PART_LENGTH) {
                insert.setString(1, serverId);
                insert.setInt(2, lastBatch);
                insert.setInt(3, part++);
                insert.setBytes(
                        4,
                        Arrays.copyOfRange(
                                batch, from, Math.min(batch.length, from + PART_LENGTH)));
                insert.executeUpdate();
            }
        }
    }

    /** Updates this server's row, or inserts it if another server has deleted it. */
    private void writeOwnRow(Connection connection) throws SQLException {
        if (!updateOwnRow(connection, ++heartbeat)) {
            rejoined.set(true);
            insertOwnRow(connection, heartbeat);
        }
    }

    private boolean updateOwnRow(Connection connection, int beat) throws SQLException {
        try (PreparedStatement update =
                prepare(
                        connection,
                        "UPDATE UP_CACHE_SERVER SET LAST_BATCH = ?, HEARTBEAT = ?"
                                + " WHERE SERVER_ID = ?")) {
            update.setInt(1, lastBatch);
            update.setInt(2, beat);
            update.setString(3, serverId);
            return update.executeUpdate() > 0;
        }
    }

    private void insertOwnRow(Connection connection, int beat) throws SQLException {
        try (PreparedStatement insert =
                prepare(
                        connection,
                        "INSERT INTO UP_CACHE_SERVER (LAST_BATCH, HEARTBEAT, SERVER_ID)"
                                + " VALUES (?, ?, ?)")) {
            insert.setInt(1, lastBatch);
            insert.setInt(2, beat);
            insert.setString(3, serverId);
            insert.executeUpdate();
        }
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_JDBC",
            justification = "Every statement is a constant of this class; values are bound")
    private PreparedStatement prepare(Connection connection, String sql) throws SQLException {
        final PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setQueryTimeout(timeoutSeconds);
        } catch (SQLException e) {
            statement.close();
            throw e;
        }
        return statement;
    }

    /** Shows the others that this server runs. */
    private void beat() throws SQLException {
        synchronized (ownRow) {
            if (!ended) {
                inTransaction(this::writeOwnRow);
            }
        }
    }

    private void deleteOldBatches(long now) throws SQLException {
        int old = 0;
        synchronized (ownRow) {
            while (!sent.isEmpty() && now - sent.getFirst().time > keepNanos) {
                old = sent.removeFirst().number;
            }
        }
        // If it fails, the next one deletes these too
        oldBatch = Math.max(oldBatch, old);
        if (oldBatch > 0) {
            final int last = oldBatch;
            inTransaction(connection -> deleteBatches(connection, serverId, last));
            oldBatch = 0;
        }
    }

    private void deleteGoneServers() throws SQLException {
        SQLException failure = null;
        for (Map.Entry<String, Row> entry : gone.entrySet()) {
            try {
                inTransaction(
                        connection -> deleteServer(connection, entry.getKey(), entry.getValue()));
            } catch (SQLException e) {
                // One that hangs with a lock doesn't keep the others.
                failure = e;
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /** Deletes the rows of a server unless it has changed its row again. */
    private void deleteServer(Connection connection, String server, Row row) throws SQLException {
        try (PreparedStatement delete =
                prepare(
                        connection,
                        "DELETE FROM UP_CACHE_SERVER WHERE SERVER_ID = ?"
                                + " AND LAST_BATCH = ? AND HEARTBEAT = ?")) {
            delete.setString(1, server);
            delete.setInt(2, row.lastBatch);
            delete.setInt(3, row.heartbeat);
            if (delete.executeUpdate() > 0) {
                deleteBatches(connection, server, row.lastBatch);
            }
        }
    }

    private void deleteBatches(Connection connection, String server, int last) throws SQLException {
        try (PreparedStatement delete =
                prepare(
                        connection,
                        "DELETE FROM UP_CACHE_BATCH WHERE SERVER_ID = ? AND BATCH <= ?")) {
            delete.setString(1, server);
            delete.setInt(2, last);
            delete.executeUpdate();
        }
    }

    private void inTransaction(Changes changes) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            final boolean autoCommit = connection.getAutoCommit();
            final int isolation = connection.getTransactionIsolation();
            // MySQL and MariaDB by default also lock the gaps between rows, and so the inserts of
            // another server
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            boolean committed = false;
            try {
                changes.apply(connection);
                connection.commit();
                committed = true;
            } finally {
                if (!committed) {
                    rollBack(connection);
                }
                // A connection from a pool goes back as it came
                connection.setAutoCommit(autoCommit);
                connection.setTransactionIsolation(isolation);
            }
        }
    }

    /** The failure that led here counts, not one of the rollback. */
    private static void rollBack(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            logger.debug("Failed to roll back", e);
        }
    }

    @FunctionalInterface
    private interface Work {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface Changes {
        void apply(Connection connection) throws SQLException;
    }

    private record Row(int lastBatch, int heartbeat) {}

    private record Sent(int number, long time) {}

    /** What this server knows of another one. */
    private static final class Seen {
        private Row row;
        private int lastRead;
        private long changed = System.nanoTime();

        /** Whether this server has reported that the other one stopped. */
        private boolean reported;

        Seen(Row row, int lastRead) {
            this.row = row;
            this.lastRead = lastRead;
        }
    }
}
