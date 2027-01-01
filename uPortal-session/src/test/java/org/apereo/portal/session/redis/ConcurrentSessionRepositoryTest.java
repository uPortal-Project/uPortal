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
package org.apereo.portal.session.redis;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.BoundHashOperations;
import org.springframework.data.redis.core.BoundSetOperations;
import org.springframework.data.redis.core.BoundValueOperations;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;

/** Uses the session repository of Spring Session with a map in place of the Redis server. */
public class ConcurrentSessionRepositoryTest {

    private static final String KEY = "spring:session:sessions:";

    private final Map<String, Map<String, Object>> hashes = new ConcurrentHashMap<>();
    private final Map<String, Set<Object>> sets = new ConcurrentHashMap<>();
    private final ExecutorService portletWorker = Executors.newSingleThreadExecutor();

    /** Runs once, while the next save writes to Redis. */
    private Callable<?> duringSave;

    private int writes;

    private ConcurrentSessionRepository<?> repository;

    @BeforeEach
    @SuppressWarnings("unchecked")
    public void setUp() {
        final RedisOperations<String, Object> operations = mock(RedisOperations.class);
        when(operations.boundHashOps(anyString())).thenAnswer(call -> hash(call.getArgument(0)));
        when(operations.boundSetOps(anyString())).thenAnswer(call -> set(call.getArgument(0)));
        when(operations.boundValueOps(anyString())).thenReturn(mock(BoundValueOperations.class));
        doAnswer(
                        call -> {
                            final var hash = this.hashes.remove(call.<String>getArgument(0));
                            return hash == null ? null : this.hashes.put(call.getArgument(1), hash);
                        })
                .when(operations)
                .rename(any(), any());
        this.repository =
                new ConcurrentSessionRepository<>(new RedisIndexedSessionRepository(operations));
    }

    private BoundHashOperations<String, String, Object> hash(String key) {
        final BoundHashOperations<String, String, Object> hash = mock(BoundHashOperations.class);
        when(hash.entries())
                .thenAnswer(call -> new HashMap<>(this.hashes.getOrDefault(key, Map.of())));
        doAnswer(
                        call -> {
                            this.writes++;
                            final Callable<?> action = this.duringSave;
                            this.duringSave = null;
                            if (action != null) {
                                action.call();
                            }
                            this.hashes
                                    .computeIfAbsent(key, k -> new HashMap<>())
                                    .putAll(call.getArgument(0));
                            return null;
                        })
                .when(hash)
                .putAll(anyMap());
        return hash;
    }

    private BoundSetOperations<String, Object> set(String key) {
        final BoundSetOperations<String, Object> set = mock(BoundSetOperations.class);
        final Set<Object> members =
                this.sets.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
        when(set.members()).thenAnswer(call -> Set.copyOf(members));
        when(set.add(any())).thenAnswer(call -> members.add(call.getArgument(0)) ? 1L : 0L);
        when(set.remove(any())).thenAnswer(call -> members.remove(call.getArgument(0)) ? 1L : 0L);
        return set;
    }

    @AfterEach
    public void tearDown() {
        this.portletWorker.shutdownNow();
    }

    @SuppressWarnings("unchecked")
    private <S extends Session> void save(Session session) {
        ((SessionRepository<S>) this.repository).save((S) session);
    }

    /** Runs the change in another thread and waits for it, so it fails if it waits for the save. */
    private void duringNextSave(Runnable change) {
        this.duringSave = () -> this.portletWorker.submit(change).get(10, TimeUnit.SECONDS);
    }

    private Session savedSession() {
        final Session session = this.repository.createSession();
        session.setAttribute("a", "old");
        save(session);
        return session;
    }

    private Session load(Session session) {
        return this.repository.findById(session.getId());
    }

    @Test
    public void attributeSetDuringASaveIsReadAtOnceAndSavedToo() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setAttribute("a", "new");
                    session.setAttribute("c", "late");
                    assertEquals("new", session.getAttribute("a"));
                    assertEquals(Set.of("a", "b", "c"), session.getAttributeNames());
                });

        save(session);

        assertEquals("new", session.getAttribute("a"));
        assertEquals("new", load(session).getAttribute("a"));
        assertEquals("early", load(session).getAttribute("b"));
        assertEquals("late", load(session).getAttribute("c"));
    }

    @Test
    public void saveEndsAlthoughSomethingChangesInEachWrite() {
        final Session session = savedSession();
        session.setAttribute("n", 0);
        this.writes = 0;
        this.duringSave =
                () -> {
                    session.setAttribute("n", 1);
                    this.duringSave =
                            () -> {
                                session.setAttribute("n", 2);
                                return null;
                            };
                    return null;
                };

        save(session);

        assertEquals(2, this.writes);
        assertEquals(Integer.valueOf(1), load(session).getAttribute("n"));
        assertEquals(Integer.valueOf(2), session.getAttribute("n"));
        save(session);
        assertEquals(Integer.valueOf(2), load(session).getAttribute("n"));
    }

    @Test
    public void saveInsideASaveLeavesTheOuterOneProtected() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        this.duringSave =
                () -> {
                    save(session);
                    session.setAttribute("a", "new");
                    return null;
                };

        save(session);

        assertEquals("new", load(session).getAttribute("a"));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void findsTheSessionsOfAUser() {
        final Session session = savedSession();
        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, "student");
        save(session);

        final var found = this.repository.findByPrincipalName("student");

        assertEquals(Set.of(session.getId()), found.keySet());
        assertEquals("old", found.get(session.getId()).getAttribute("a"));
        assertTrue(this.repository.findByPrincipalName("faculty").isEmpty());
    }

    @Test
    public void attributeRemovedDuringASaveIsGone() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.removeAttribute("a");
                    assertNull(session.getAttribute("a"));
                    assertFalse(session.getAttributeNames().contains("a"));
                });

        save(session);

        assertNull(load(session).getAttribute("a"));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void timesSetDuringASaveAreSavedToo() {
        final Session session = savedSession();
        final var time = session.getLastAccessedTime().plusSeconds(5);
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setMaxInactiveInterval(Duration.ofMinutes(5));
                    session.setLastAccessedTime(time);
                    assertEquals(Duration.ofMinutes(5), session.getMaxInactiveInterval());
                    assertEquals(time, session.getLastAccessedTime());
                });

        save(session);

        assertEquals(Duration.ofMinutes(5), load(session).getMaxInactiveInterval());
        assertEquals(time.toEpochMilli(), load(session).getLastAccessedTime().toEpochMilli());
    }

    /**
     * Without the wrapper, this fails with a ConcurrentModificationException or lost attributes.
     */
    @Test
    public void noAttributeIsLostWhenSavesCopyTheChanges() throws Exception {
        final Session session = savedSession();
        final int count = 20_000;
        final Future<?> writes =
                this.portletWorker.submit(
                        () -> {
                            for (int i = 0; i < count; i++) {
                                session.setAttribute("n" + i, i);
                            }
                        });
        while (!writes.isDone()) {
            save(session);
        }
        writes.get();
        save(session);

        final Session loaded = load(session);
        for (int i = 0; i < count; i++) {
            assertEquals(Integer.valueOf(i), loaded.getAttribute("n" + i));
        }
    }

    @Test
    public void changesOfAFailedSaveAreSavedByTheNext() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        this.duringSave =
                () -> {
                    session.setAttribute("c", "late");
                    throw new IllegalStateException("Redis is gone");
                };

        assertThrows(IllegalStateException.class, () -> save(session));
        save(session);

        assertEquals("early", load(session).getAttribute("b"));
        assertEquals("late", load(session).getAttribute("c"));
    }

    @Test
    public void aSessionThatNeverTimesOutIsStoredForAYear() {
        final Session session = savedSession();
        session.setMaxInactiveInterval(Duration.ofSeconds(-1));

        save(session);

        assertStoredForAYear(session);
    }

    @Test
    public void aSessionThatNeverTimesOutSinceASaveIsStoredForAYear() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setMaxInactiveInterval(Duration.ofSeconds(-1));
                    assertEquals(Duration.ofSeconds(-1), session.getMaxInactiveInterval());
                });

        save(session);

        assertStoredForAYear(session);
    }

    private void assertStoredForAYear(Session session) {
        assertEquals(
                (int) Duration.ofDays(365).getSeconds(),
                this.hashes.get(KEY + session.getId()).get("maxInactiveInterval"));
        assertEquals(Duration.ofSeconds(-1), session.getMaxInactiveInterval());
        assertEquals(Duration.ofSeconds(-1), load(session).getMaxInactiveInterval());
        assertFalse(load(session).isExpired());
    }

    @Test
    public void newSessionIdAtSignInKeepsTheAttributes() {
        final Session session = savedSession();
        final String guestId = session.getId();

        final String newId = session.changeSessionId();
        session.setAttribute("person", "student");
        save(session);

        assertNotEquals(guestId, newId);
        assertEquals(newId, session.getId());
        assertNull(this.repository.findById(guestId));
        assertEquals("old", load(session).getAttribute("a"));
        assertEquals("student", load(session).getAttribute("person"));
    }

    @Test
    public void newSessionIdWaitsForTheSave() throws Exception {
        final Session session = savedSession();
        final String guestId = session.getId();
        session.setAttribute("b", "early");
        final Future<?>[] change = new Future<?>[1];
        this.duringSave =
                () -> {
                    change[0] = this.portletWorker.submit(session::changeSessionId);
                    assertThrows(
                            TimeoutException.class,
                            () -> change[0].get(200, TimeUnit.MILLISECONDS));
                    return null;
                };

        save(session);
        change[0].get(10, TimeUnit.SECONDS);
        save(session);

        assertFalse(this.hashes.containsKey(KEY + guestId));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void invalidationDoesNotWaitForASave() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(() -> this.repository.deleteById(session.getId()));

        save(session);

        assertNull(load(session));
    }

    @Test
    public void expiryCountsTheTimesSetDuringASave() {
        final Session session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    assertFalse(session.isExpired());
                    session.setLastAccessedTime(Instant.now().minus(Duration.ofMinutes(10)));
                    assertFalse(session.isExpired());
                    session.setMaxInactiveInterval(Duration.ofMinutes(5));
                    assertTrue(session.isExpired());
                    session.setMaxInactiveInterval(Duration.ofSeconds(-1));
                    assertFalse(session.isExpired());
                });

        save(session);
    }

    @Test
    public void unknownSessionIsNotFound() {
        assertNull(this.repository.findById("unknown"));
    }
}
