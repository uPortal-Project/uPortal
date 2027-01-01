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
package org.apereo.portal.concurrency.locking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.IPortalInfoProvider;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.ThreadGroupRunner;
import org.apereo.portal.utils.threading.ThrowingRunnable;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaClusterLockDaoTestContext.xml")
public class JpaClusterLockDaoTest extends BasePortalJpaDaoTest {
    @Autowired private IClusterLockDao clusterLockDao;
    @Autowired private IPortalInfoProvider portalInfoProvider;
    @Autowired private AutowireCapableBeanFactory beanFactory;

    /** Misses the mutex on its first lookup, as if another server created it a moment later. */
    static class LateJpaClusterLockDao extends JpaClusterLockDao {
        private final AtomicBoolean missNextLookup = new AtomicBoolean(true);

        @Override
        protected ClusterMutex getClusterMutexInternal(String mutexName) {
            if (missNextLookup.getAndSet(false)) {
                return null;
            }
            return super.getClusterMutexInternal(mutexName);
        }
    }

    @Test
    public void testLostCreationRace() {
        final String mutexName = "testLostCreationRace";
        final ClusterMutex otherServersMutex =
                execute(() -> clusterLockDao.getClusterMutex(mutexName));

        // This server's insert fails on the unique name; it must find the other mutex instead
        final IClusterLockDao lateDao =
                (IClusterLockDao)
                        beanFactory.createBean(
                                LateJpaClusterLockDao.class,
                                AutowireCapableBeanFactory.AUTOWIRE_NO,
                                false);
        final ClusterMutex mutex = execute(() -> lateDao.getClusterMutex(mutexName));
        assertEquals(otherServersMutex.getId(), mutex.getId());
    }

    /**
     * Hibernate 5 wraps the violation of the unique name, Hibernate 6 throws it as it is. Both mean
     * that another server created the mutex.
     */
    @Test
    public void testLostCreationRaceWithAndWithoutWrapper() {
        final ConstraintViolationException violation =
                new ConstraintViolationException("test", new SQLException("test"), "UK_test");
        assertNull(mutexCreatedWhenFlushThrows(violation));
        assertNull(mutexCreatedWhenFlushThrows(new PersistenceException(violation)));

        final PersistenceException other = new PersistenceException(new SQLException("test"));
        assertSame(
                other,
                assertThrows(PersistenceException.class, () -> mutexCreatedWhenFlushThrows(other)));
    }

    private static ClusterMutex mutexCreatedWhenFlushThrows(RuntimeException flushFailure) {
        final EntityManager entityManager = mock(EntityManager.class);
        doThrow(flushFailure).when(entityManager).flush();
        final PlatformTransactionManager transactionManager =
                mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        final LateJpaClusterLockDao dao = new LateJpaClusterLockDao();
        dao.setEntityManager(entityManager);
        dao.setPlatformTransactionManager(transactionManager);
        return dao.findOrCreateClusterMutex("mutex");
    }

    /** Pauses getLock after it has read the mutex in its transaction, before it locks it. */
    static class PausingJpaClusterLockDao extends JpaClusterLockDao {
        // The bean comes back behind a proxy, so the test hands the latches over statically
        static volatile CountDownLatch read;
        static volatile CountDownLatch resume;

        @Override
        protected ClusterMutex findClusterMutex(String mutexName) {
            final ClusterMutex clusterMutex = super.findClusterMutex(mutexName);
            read.countDown();
            try {
                if (!resume.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Not resumed");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            return clusterMutex;
        }
    }

    /**
     * Two servers lock the same free mutex at once: B reads it, A locks it and commits, then B
     * tries to lock the copy it read. B has to lose quietly, with no lock and no error. Under
     * snapshot isolation the update of a row that changed after the transaction read it fails
     * instead of matching no row: MariaDB 11.6 and later do that by default under REPEATABLE READ
     * (innodb_snapshot_isolation; "Record has changed since last read in table 'UP_MUTEX'",
     * MOD-I99). The databases that read the latest committed row pass either way.
     *
     * <p>B runs inside a transaction of its caller, as the threads of testConcurrentLocking do, so
     * getLock's own transaction gets a new EntityManager and really reads the row; with an
     * EntityManager already bound to the thread it would find the mutex in that persistence context
     * instead, and take no snapshot.
     */
    @Test
    public void testLockTakenBetweenReadAndUpdate() throws Exception {
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerA");
        // B only asks for its name after A has locked, so the owner tells the two locks apart
        final String mutexName = "testLockTakenBetweenReadAndUpdate";
        execute(() -> clusterLockDao.getClusterMutex(mutexName));

        final CountDownLatch read = new CountDownLatch(1);
        final CountDownLatch resume = new CountDownLatch(1);
        PausingJpaClusterLockDao.read = read;
        PausingJpaClusterLockDao.resume = resume;
        final IClusterLockDao serverB =
                (IClusterLockDao)
                        beanFactory.createBean(
                                PausingJpaClusterLockDao.class,
                                AutowireCapableBeanFactory.AUTOWIRE_NO,
                                false);
        final AtomicReference<ClusterMutex> lockOfB = new AtomicReference<>();
        final AtomicReference<Throwable> errorOfB = new AtomicReference<>();
        final Thread threadB =
                new Thread(
                        () -> {
                            try {
                                lockOfB.set(executeInTransaction(() -> serverB.getLock(mutexName)));
                            } catch (Throwable t) {
                                errorOfB.set(t);
                            }
                        },
                        "JpaClusterLockDaoTest-serverB");
        threadB.start();
        assertTrue(read.await(30, TimeUnit.SECONDS), "B read the mutex");

        final ClusterMutex lockOfA = execute(() -> clusterLockDao.getLock(mutexName));
        assertNotNull(lockOfA, "A took the free lock");

        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerB");
        resume.countDown();
        threadB.join(TimeUnit.SECONDS.toMillis(30));
        assertFalse(threadB.isAlive());
        if (errorOfB.get() != null) {
            throw new AssertionError("B failed instead of losing the race", errorOfB.get());
        }
        assertNull(lockOfB.get(), "B lost the race");

        final ClusterMutex mutex = execute(() -> clusterLockDao.getClusterMutex(mutexName));
        assertTrue(mutex.isLocked());
        assertEquals("ServerA", mutex.getServerId());
        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerA");
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        clusterLockDao.releaseLock(mutexName);
                    }
                });
    }

    @Test
    public void testConcurrentCreation() throws InterruptedException {
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerA");

        final ThreadGroupRunner threadGroupRunner =
                new ThreadGroupRunner("JpaClusterLockDaoTest-", true);

        threadGroupRunner.addTask(
                3,
                new ThrowingRunnable() {
                    @Override
                    public void runWithException() throws Throwable {
                        executeInTransaction(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        try {
                                            final String mutexName = "testConcurrentCreation";

                                            threadGroupRunner.tick(1);
                                            ClusterMutex mutex =
                                                    clusterLockDao.getClusterMutex(mutexName);
                                            assertNotNull(mutex);
                                        } catch (InterruptedException e) {
                                            throw new RuntimeException(e);
                                        }
                                    }
                                });
                    }
                });

        threadGroupRunner.start();
        threadGroupRunner.join();
    }

    @Test
    public void testConcurrentLocking() throws InterruptedException {
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerA");

        final String mutexName = "testConcurrentLocking";

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final ClusterMutex mutex = clusterLockDao.getClusterMutex(mutexName);
                        assertNotNull(mutex);
                    }
                });

        // The context's DAO treats a lock as abandoned after 100ms. On a busy machine a thread can
        // hold it longer than that. Lock with the default (60s).
        final IClusterLockDao lockingDao =
                (IClusterLockDao)
                        beanFactory.createBean(
                                JpaClusterLockDao.class,
                                AutowireCapableBeanFactory.AUTOWIRE_NO,
                                false);

        final ThreadGroupRunner threadGroupRunner =
                new ThreadGroupRunner("JpaClusterLockDaoTest-", true);

        final AtomicInteger lockCounter = new AtomicInteger();

        threadGroupRunner.addTask(
                3,
                new ThrowingRunnable() {
                    @Override
                    public void runWithException() throws Throwable {
                        executeInTransaction(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        try {
                                            threadGroupRunner.tick(1);
                                            try {
                                                final ClusterMutex mutex =
                                                        lockingDao.getLock(mutexName);
                                                if (mutex != null) {
                                                    lockCounter.incrementAndGet();
                                                }
                                            } finally {
                                                threadGroupRunner.tick(3);
                                            }
                                        } catch (InterruptedException e) {
                                            throw new RuntimeException(e);
                                        }
                                    }
                                });
                    }
                });

        threadGroupRunner.start();
        threadGroupRunner.join();

        assertEquals(1, lockCounter.intValue());

        ClusterMutex mutex = clusterLockDao.getClusterMutex(mutexName);
        assertTrue(mutex.isLocked());

        clusterLockDao.releaseLock(mutexName);

        mutex = clusterLockDao.getClusterMutex(mutexName);
        assertFalse(mutex.isLocked());
    }

    /** Three threads lock a mutex that doesn't exist yet: one creates and locks it. */
    @Test
    public void testConcurrentCreateLocking() throws InterruptedException {
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("ServerA");

        final String mutexName = "testConcurrentCreateLocking";
        final ThreadGroupRunner threadGroupRunner =
                new ThreadGroupRunner("JpaClusterLockDaoTest-", true);

        final AtomicInteger lockCounter = new AtomicInteger();

        threadGroupRunner.addTask(
                3,
                new ThrowingRunnable() {
                    @Override
                    public void runWithException() throws Throwable {
                        executeInTransaction(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        try {
                                            threadGroupRunner.tick(1);
                                            try {
                                                final ClusterMutex mutex =
                                                        clusterLockDao.getLock(mutexName);
                                                if (mutex != null) {
                                                    lockCounter.incrementAndGet();
                                                }
                                            } finally {
                                                threadGroupRunner.tick(3);
                                            }
                                        } catch (InterruptedException e) {
                                            throw new RuntimeException(e);
                                        }
                                    }
                                });
                    }
                });

        threadGroupRunner.start();
        threadGroupRunner.join();

        assertEquals(1, lockCounter.intValue());

        ClusterMutex mutex = clusterLockDao.getClusterMutex(mutexName);
        assertTrue(mutex.isLocked());

        clusterLockDao.releaseLock(mutexName);

        mutex = clusterLockDao.getClusterMutex(mutexName);
        assertFalse(mutex.isLocked());
    }

    /** Answers the server names the test sets, starting with the given one. */
    private AtomicReference<String> serverNamed(String name) {
        final AtomicReference<String> server = new AtomicReference<>(name);
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenAnswer(invocation -> server.get());
        return server;
    }

    /**
     * Moves the lock's last update back in the database, as if its server had stopped updating it
     * that long ago. The tests then don't wait for the lock to age.
     */
    private void lastUpdatedAgo(String mutexName, Duration age) {
        final int updated =
                executeInTransaction(
                        () ->
                                getEntityManager()
                                        .createQuery(
                                                "UPDATE ClusterMutex m SET m.lastUpdate = :lastUpdate"
                                                        + " WHERE m.name = :name")
                                        .setParameter("lastUpdate", Instant.now().minus(age))
                                        .setParameter("name", mutexName)
                                        .executeUpdate());
        assertEquals(1, updated);
    }

    private void updateLock(IClusterLockDao dao, String mutexName) {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        dao.updateLock(mutexName);
                    }
                });
    }

    private void releaseLock(IClusterLockDao dao, String mutexName) {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        dao.releaseLock(mutexName);
                    }
                });
    }

    /**
     * A lock whose server last updated it less than the abandoned-lock age ago stays with that
     * server, and the server's update makes it current again. The margins are seconds.
     */
    @Test
    public void testNotAbandoned() throws Exception {
        final AtomicReference<String> server = serverNamed("ServerA");
        final IClusterLockDao dao = daoWithAbandonedLockAge(TimeUnit.MINUTES.toMillis(1));
        final String mutexName = "testNotAbandoned";
        assertNotNull(execute(() -> dao.getLock(mutexName)));

        lastUpdatedAgo(mutexName, Duration.ofSeconds(50));
        server.set("ServerB");
        assertNull(execute(() -> dao.getLock(mutexName)), "50 s old, under the 60 s age");

        server.set("ServerA");
        updateLock(dao, mutexName);
        final ClusterMutex updated = execute(() -> dao.getClusterMutex(mutexName));
        assertTrue(
                updated.getLastUpdate() > System.currentTimeMillis() - 10_000,
                "the update moved the last update to now");

        server.set("ServerB");
        assertNull(execute(() -> dao.getLock(mutexName)));
        final ClusterMutex mutex = execute(() -> dao.getClusterMutex(mutexName));
        assertTrue(mutex.isLocked());
        assertEquals("ServerA", mutex.getServerId());

        server.set("ServerA");
        releaseLock(dao, mutexName);
        assertFalse(execute(() -> dao.getClusterMutex(mutexName)).isLocked());
    }

    /**
     * A lock whose server last updated it more than the abandoned-lock age ago goes to the next
     * server that asks. The old server has lost it: its update and its release both fail.
     */
    @Test
    public void testAbandoned() throws Exception {
        final AtomicReference<String> server = serverNamed("ServerA");
        final IClusterLockDao dao = daoWithAbandonedLockAge(TimeUnit.MINUTES.toMillis(1));
        final String mutexName = "testAbandoned";
        assertNotNull(execute(() -> dao.getLock(mutexName)));

        lastUpdatedAgo(mutexName, Duration.ofSeconds(70));
        server.set("ServerB");
        final ClusterMutex taken = execute(() -> dao.getLock(mutexName));
        assertNotNull(taken, "70 s old, over the 60 s age");
        assertEquals("ServerB", taken.getServerId());
        assertEquals("ServerA", taken.getPreviousServerId());

        server.set("ServerA");
        assertThrows(IllegalMonitorStateException.class, () -> updateLock(dao, mutexName));
        assertThrows(IllegalMonitorStateException.class, () -> releaseLock(dao, mutexName));

        server.set("ServerB");
        final ClusterMutex mutex = execute(() -> dao.getClusterMutex(mutexName));
        assertTrue(mutex.isLocked());
        assertEquals("ServerB", mutex.getServerId());
        releaseLock(dao, mutexName);
        assertFalse(execute(() -> dao.getClusterMutex(mutexName)).isLocked());
    }

    /**
     * Two servers find the same abandoned lock, one after the other. The first unlocks it. The
     * second finds it already unlocked and leaves it alone.
     */
    @Test
    public void anAbandonedLockIsUnlockedOnce() throws Exception {
        serverNamed("ServerA");
        final IClusterLockDao dao = daoWithAbandonedLockAge(TimeUnit.MINUTES.toMillis(1));
        final JpaClusterLockDao target =
                (JpaClusterLockDao) ((Advised) dao).getTargetSource().getTarget();
        final String mutexName = "anAbandonedLockIsUnlockedOnce";
        assertNotNull(execute(() -> dao.getLock(mutexName)));
        lastUpdatedAgo(mutexName, Duration.ofSeconds(70));

        for (int server = 0; server < 2; server++) {
            execute(
                    new CallableWithoutResult() {
                        @Override
                        protected void callWithoutResult() {
                            target.unlockAbandonedLock(mutexName);
                        }
                    });
        }

        assertFalse(execute(() -> dao.getClusterMutex(mutexName)).isLocked());
    }

    /**
     * Two servers read the same abandoned lock at the same moment, both still locked. A unlocks it
     * and commits first. B's unlock then matches no row, because the version moved on: an
     * optimistic lock failure that B swallows, so B loses the race quietly.
     */
    @Test
    public void anAbandonedLockUnlockedAtTheSameMomentIsUnlockedOnce() throws Exception {
        serverNamed("ServerA");
        final String mutexName = "anAbandonedLockUnlockedAtTheSameMomentIsUnlockedOnce";
        assertNotNull(execute(() -> clusterLockDao.getLock(mutexName)));
        lastUpdatedAgo(mutexName, Duration.ofSeconds(70));

        final CountDownLatch read = new CountDownLatch(1);
        final CountDownLatch resume = new CountDownLatch(1);
        PausingJpaClusterLockDao.read = read;
        PausingJpaClusterLockDao.resume = resume;
        final IClusterLockDao pausing =
                (IClusterLockDao)
                        beanFactory.createBean(
                                PausingJpaClusterLockDao.class,
                                AutowireCapableBeanFactory.AUTOWIRE_NO,
                                false);
        final JpaClusterLockDao serverB =
                (JpaClusterLockDao) ((Advised) pausing).getTargetSource().getTarget();
        final JpaClusterLockDao serverA =
                (JpaClusterLockDao) ((Advised) clusterLockDao).getTargetSource().getTarget();
        final AtomicReference<Throwable> errorOfB = new AtomicReference<>();
        final Thread threadB =
                new Thread(
                        () -> {
                            try {
                                executeInTransaction(
                                        () -> {
                                            serverB.unlockAbandonedLock(mutexName);
                                            return null;
                                        });
                            } catch (Throwable t) {
                                errorOfB.set(t);
                            }
                        },
                        "JpaClusterLockDaoTest-serverB");
        threadB.start();
        assertTrue(read.await(30, TimeUnit.SECONDS), "B read the locked mutex");

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        serverA.unlockAbandonedLock(mutexName);
                    }
                });
        assertFalse(execute(() -> clusterLockDao.getClusterMutex(mutexName)).isLocked());

        resume.countDown();
        threadB.join(TimeUnit.SECONDS.toMillis(30));
        assertFalse(threadB.isAlive());
        if (errorOfB.get() != null) {
            throw new AssertionError("B failed instead of losing the race", errorOfB.get());
        }
        final ClusterMutex mutex = execute(() -> clusterLockDao.getClusterMutex(mutexName));
        assertFalse(mutex.isLocked());
        assertEquals("ServerA", mutex.getPreviousServerId());
    }

    @Test
    public void testUnlockedUpdate() throws Exception {
        // Used to make a 'mutable string'
        final AtomicReference<String> currentServer = new AtomicReference<String>("ServerA");
        final String mutexName = "testUnlockedUpdate";

        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName())
                .thenAnswer(
                        new Answer<String>() {
                            @Override
                            public String answer(InvocationOnMock invocation) throws Throwable {
                                return currentServer.get();
                            }
                        });

        // get/create the mutex
        assertThrows(
                IllegalMonitorStateException.class,
                () ->
                        execute(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        clusterLockDao.updateLock(mutexName);
                                    }
                                }));
    }

    @Test
    public void testUnlockedRelease() throws Exception {
        // Used to make a 'mutable string'
        final AtomicReference<String> currentServer = new AtomicReference<String>("ServerA");
        final String mutexName = "testUnlockedRelease";

        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName())
                .thenAnswer(
                        new Answer<String>() {
                            @Override
                            public String answer(InvocationOnMock invocation) throws Throwable {
                                return currentServer.get();
                            }
                        });

        // get/create the mutex
        assertThrows(
                IllegalMonitorStateException.class,
                () ->
                        execute(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        clusterLockDao.releaseLock(mutexName);
                                    }
                                }));
    }

    @Test
    public void testWrongServerUpdate() throws Exception {
        // Used to make a 'mutable string'
        final AtomicReference<String> currentServer = new AtomicReference<String>("ServerA");
        final String mutexName = "testUnlockedUpdate";

        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName())
                .thenAnswer(
                        new Answer<String>() {
                            @Override
                            public String answer(InvocationOnMock invocation) throws Throwable {
                                return currentServer.get();
                            }
                        });

        // get/create the mutex
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        clusterLockDao.getLock(mutexName);
                    }
                });

        currentServer.set("ServerB");
        // get/create the mutex
        assertThrows(
                IllegalMonitorStateException.class,
                () ->
                        execute(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        clusterLockDao.updateLock(mutexName);
                                    }
                                }));
    }

    @Test
    public void testWrongServerRelease() throws Exception {
        // Used to make a 'mutable string'
        final AtomicReference<String> currentServer = new AtomicReference<String>("ServerA");
        final String mutexName = "testUnlockedRelease";

        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName())
                .thenAnswer(
                        new Answer<String>() {
                            @Override
                            public String answer(InvocationOnMock invocation) throws Throwable {
                                return currentServer.get();
                            }
                        });

        // get/create the mutex
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        clusterLockDao.getLock(mutexName);
                    }
                });

        currentServer.set("ServerB");

        // get/create the mutex
        assertThrows(
                IllegalMonitorStateException.class,
                () ->
                        execute(
                                new CallableWithoutResult() {
                                    @Override
                                    protected void callWithoutResult() {
                                        clusterLockDao.releaseLock(mutexName);
                                    }
                                }));
    }

    /** A DAO of its own with the given abandoned-lock age, for the takeover tests. */
    private IClusterLockDao daoWithAbandonedLockAge(long millis) throws Exception {
        final IClusterLockDao dao =
                (IClusterLockDao)
                        beanFactory.createBean(
                                JpaClusterLockDao.class,
                                AutowireCapableBeanFactory.AUTOWIRE_NO,
                                false);
        // The bean is a proxy of the interface; the age is set on the DAO behind it
        final JpaClusterLockDao target =
                (JpaClusterLockDao) ((Advised) dao).getTargetSource().getTarget();
        target.setAbandonedLockAge(java.time.Duration.ofMillis(millis));
        return dao;
    }

    /**
     * A lock its server stopped updating is taken over once it is older than the abandoned-lock
     * age. Deterministic, unlike testAbandoned: the age is 1 ms and the lock is 100 ms old.
     */
    @Test
    public void anAbandonedLockIsTakenOver() throws Exception {
        final AtomicReference<String> server = new AtomicReference<>("ServerA");
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenAnswer(invocation -> server.get());
        final IClusterLockDao dao = daoWithAbandonedLockAge(1);
        final String mutexName = "anAbandonedLockIsTakenOver";
        assertNotNull(execute(() -> dao.getLock(mutexName)));
        TimeUnit.MILLISECONDS.sleep(100);

        server.set("ServerB");
        final ClusterMutex taken = execute(() -> dao.getLock(mutexName));
        assertNotNull(taken, "ServerB takes over the abandoned lock");
        assertEquals("ServerB", taken.getServerId());
        assertTrue(execute(() -> dao.getClusterMutex(mutexName)).isLocked());
    }

    /**
     * A lock younger than the abandoned-lock age stays with its server, and its server's update
     * moves its last update on. Deterministic, unlike testNotAbandoned: the age is one hour.
     */
    @Test
    public void aLiveLockStaysWithItsServer() throws Exception {
        final AtomicReference<String> server = new AtomicReference<>("ServerA");
        reset(portalInfoProvider);
        when(portalInfoProvider.getUniqueServerName()).thenAnswer(invocation -> server.get());
        final IClusterLockDao dao = daoWithAbandonedLockAge(TimeUnit.HOURS.toMillis(1));
        final String mutexName = "aLiveLockStaysWithItsServer";
        final ClusterMutex locked = execute(() -> dao.getLock(mutexName));
        assertNotNull(locked);

        server.set("ServerB");
        assertNull(execute(() -> dao.getLock(mutexName)), "the lock is not abandoned");

        TimeUnit.MILLISECONDS.sleep(100);
        server.set("ServerA");
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        dao.updateLock(mutexName);
                    }
                });
        final ClusterMutex updated = execute(() -> dao.getClusterMutex(mutexName));
        assertTrue(updated.isLocked());
        assertEquals("ServerA", updated.getServerId());
        assertTrue(
                updated.getLastUpdate() > locked.getLastUpdate(),
                updated.getLastUpdate() + " after " + locked.getLastUpdate());
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        dao.releaseLock(mutexName);
                    }
                });
        assertFalse(execute(() -> dao.getClusterMutex(mutexName)).isLocked());
    }

    /**
     * Every lock operation runs in a new READ COMMITTED transaction (MOD-I99): the optimistic
     * update must see the latest committed row. HSQLDB reads committed rows anyway, so this checks
     * the transaction the DAO asks for.
     */
    @Test
    public void lockTransactionsAreNewAndReadCommitted() {
        final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        final JpaClusterLockDao dao = new JpaClusterLockDao();
        dao.setPlatformTransactionManager(transactions);
        assertEquals("result", dao.executeIgnoreRollback(status -> "result"));
        final ArgumentCaptor<TransactionDefinition> definition =
                ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions).getTransaction(definition.capture());
        assertEquals(
                TransactionDefinition.ISOLATION_READ_COMMITTED,
                definition.getValue().getIsolationLevel());
        assertEquals(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW,
                definition.getValue().getPropagationBehavior());
    }
}
