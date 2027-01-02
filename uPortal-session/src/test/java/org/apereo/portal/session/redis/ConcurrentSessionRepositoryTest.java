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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.data.redis.core.BoundHashOperations;
import org.springframework.data.redis.core.BoundSetOperations;
import org.springframework.data.redis.core.BoundValueOperations;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.ExpiringSession;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisOperationsSessionRepository;
import org.springframework.session.web.http.CookieHttpSessionStrategy;
import org.springframework.session.web.http.SessionRepositoryFilter;

/** Uses the session repository of Spring Session with a map in place of the Redis server. */
public class ConcurrentSessionRepositoryTest {

    private final Map<Object, Map<Object, Object>> hashes = new ConcurrentHashMap<>();
    private final Map<Object, Set<Object>> sets = new ConcurrentHashMap<>();
    private final ExecutorService portletWorker = Executors.newSingleThreadExecutor();

    /** Runs once, while the next save writes to Redis. */
    private Callable<?> duringSave;

    private int writes;

    private FindByIndexNameSessionRepository<? extends ExpiringSession> repository;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        final RedisOperations<Object, Object> operations = mock(RedisOperations.class);
        when(operations.boundHashOps(any())).thenAnswer(call -> hash(call.getArgument(0)));
        when(operations.boundSetOps(any())).thenAnswer(call -> set(call.getArgument(0)));
        when(operations.boundValueOps(any())).thenReturn(mock(BoundValueOperations.class));
        this.repository =
                new ConcurrentSessionRepository<>(new RedisOperationsSessionRepository(operations));
    }

    private BoundHashOperations<Object, Object, Object> hash(Object key) {
        final BoundHashOperations<Object, Object, Object> hash = mock(BoundHashOperations.class);
        when(hash.entries())
                .thenAnswer(
                        call ->
                                new HashMap<>(
                                        this.hashes.getOrDefault(key, Collections.emptyMap())));
        doAnswer(
                        call -> {
                            write(key, call.getArgument(0));
                            return null;
                        })
                .when(hash)
                .putAll(anyMap());
        return hash;
    }

    /** Reads the changes one by one, as Spring Data does to serialize them. */
    private void write(Object key, Map<Object, Object> changes) throws Exception {
        this.writes++;
        final Map<Object, Object> written = new HashMap<>();
        Callable<?> action = this.duringSave;
        this.duringSave = null;
        for (Map.Entry<Object, Object> change : changes.entrySet()) {
            written.put(change.getKey(), change.getValue());
            if (action != null) {
                action.call();
                action = null;
            }
        }
        this.hashes.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        written.forEach(
                (name, value) -> {
                    if (value == null) {
                        this.hashes.get(key).remove(name);
                    } else {
                        this.hashes.get(key).put(name, value);
                    }
                });
    }

    private BoundSetOperations<Object, Object> set(Object key) {
        final BoundSetOperations<Object, Object> set = mock(BoundSetOperations.class);
        final Set<Object> members =
                this.sets.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet());
        when(set.members()).thenAnswer(call -> new HashSet<>(members));
        when(set.add(any())).thenAnswer(call -> members.add(call.getArgument(0)) ? 1L : 0L);
        when(set.remove(any())).thenAnswer(call -> members.remove(call.getArgument(0)) ? 1L : 0L);
        return set;
    }

    @After
    public void tearDown() {
        this.portletWorker.shutdownNow();
    }

    @SuppressWarnings("unchecked")
    private <S extends ExpiringSession> void save(ExpiringSession session) {
        ((SessionRepository<S>) this.repository).save((S) session);
    }

    /** Runs the change in another thread and waits for it, so it fails if it waits for the save. */
    private void duringNextSave(Runnable change) {
        this.duringSave = () -> this.portletWorker.submit(change).get(10, TimeUnit.SECONDS);
    }

    private ExpiringSession savedSession() {
        final ExpiringSession session = this.repository.createSession();
        session.setAttribute("a", "old");
        save(session);
        return session;
    }

    private ExpiringSession load(ExpiringSession session) {
        return this.repository.getSession(session.getId());
    }

    private static Set<String> names(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    /** Without the wrapper, this fails with a ConcurrentModificationException. */
    @Test
    public void attributeSetDuringASaveIsReadAtOnceAndSavedToo() {
        final ExpiringSession session = savedSession();
        session.setAttribute("b", "early");
        session.setAttribute("b2", "early");
        duringNextSave(
                () -> {
                    session.setAttribute("a", "new");
                    session.setAttribute("c", "late");
                    assertEquals("new", session.getAttribute("a"));
                    assertEquals(names("a", "b", "b2", "c"), session.getAttributeNames());
                });

        save(session);

        assertEquals("new", session.getAttribute("a"));
        assertEquals("new", load(session).getAttribute("a"));
        assertEquals("early", load(session).getAttribute("b"));
        assertEquals("late", load(session).getAttribute("c"));
    }

    @Test
    public void saveEndsAlthoughSomethingChangesInEachWrite() {
        final ExpiringSession session = savedSession();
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
        final ExpiringSession session = savedSession();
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
    public void parallelSavesRunInTurnAndKeepBothChanges() throws Exception {
        final ExpiringSession session = savedSession();
        session.setAttribute("b", "first");
        final Future<?>[] other = new Future<?>[1];
        this.duringSave =
                () -> {
                    other[0] =
                            this.portletWorker.submit(
                                    () -> {
                                        session.setAttribute("c", "second");
                                        save(session);
                                    });
                    assertThrows(
                            TimeoutException.class, () -> other[0].get(200, TimeUnit.MILLISECONDS));
                    return null;
                };

        save(session);
        other[0].get(10, TimeUnit.SECONDS);

        assertEquals("first", load(session).getAttribute("b"));
        assertEquals("second", load(session).getAttribute("c"));
    }

    @Test
    public void findsTheSessionsOfAUser() {
        final ExpiringSession session = savedSession();
        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, "student");
        save(session);

        final Map<String, ? extends ExpiringSession> found = findByUser("student");

        assertEquals(Collections.singleton(session.getId()), found.keySet());
        assertEquals("old", found.get(session.getId()).getAttribute("a"));
        assertTrue(findByUser("faculty").isEmpty());
    }

    private Map<String, ? extends ExpiringSession> findByUser(String name) {
        return this.repository.findByIndexNameAndIndexValue(
                FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, name);
    }

    @Test
    public void attributeRemovedDuringASaveIsGone() {
        final ExpiringSession session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.removeAttribute("a");
                    assertNull(session.getAttribute("a"));
                    assertFalse(session.getAttributeNames().contains("a"));
                });

        save(session);

        assertNull(load(session).getAttribute("a"));
        assertFalse(load(session).getAttributeNames().contains("a"));
        assertEquals("early", load(session).getAttribute("b"));
    }

    @Test
    public void timesSetDuringASaveAreSavedToo() {
        final ExpiringSession session = savedSession();
        final long time = session.getLastAccessedTime() + 5000;
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    session.setMaxInactiveIntervalInSeconds(300);
                    session.setLastAccessedTime(time);
                    assertEquals(300, session.getMaxInactiveIntervalInSeconds());
                    assertEquals(time, session.getLastAccessedTime());
                });

        save(session);

        assertEquals(300, load(session).getMaxInactiveIntervalInSeconds());
        assertEquals(time, load(session).getLastAccessedTime());
    }

    /**
     * Without the wrapper, this fails with a ConcurrentModificationException or lost attributes.
     */
    @Test
    public void noAttributeIsLostWhenSavesCopyTheChanges() throws Exception {
        final ExpiringSession session = savedSession();
        final int count = 20_000;
        final Future<?> changes =
                this.portletWorker.submit(
                        () -> {
                            for (int i = 0; i < count; i++) {
                                session.setAttribute("n" + i, i);
                            }
                        });
        while (!changes.isDone()) {
            save(session);
        }
        changes.get();
        save(session);

        final ExpiringSession loaded = load(session);
        for (int i = 0; i < count; i++) {
            assertEquals(Integer.valueOf(i), loaded.getAttribute("n" + i));
        }
    }

    @Test
    public void changesOfAFailedSaveAreSavedByTheNext() {
        final ExpiringSession session = savedSession();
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

    /** Spring Session 1.3 makes a new session for a new id, and copies the attributes. */
    @Test
    public void newSessionIdAtSignInKeepsTheAttributes() throws Exception {
        final ExpiringSession guest = savedSession();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final CookieHttpSessionStrategy cookies = new CookieHttpSessionStrategy();
        final MockHttpServletResponse guestResponse = new MockHttpServletResponse();
        cookies.onNewSession(guest, request, guestResponse);
        request.setCookies(guestResponse.getCookies());
        final String[] newId = new String[1];

        final SessionRepositoryFilter<?> filter = new SessionRepositoryFilter<>(this.repository);
        filter.setHttpSessionStrategy(cookies);
        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                new MockFilterChain(
                        new HttpServlet() {
                            @Override
                            protected void service(
                                    HttpServletRequest signIn, HttpServletResponse response) {
                                newId[0] = signIn.changeSessionId();
                                signIn.getSession().setAttribute("person", "student");
                            }
                        }));

        assertNotEquals(guest.getId(), newId[0]);
        assertNull(load(guest));
        assertEquals("old", this.repository.getSession(newId[0]).getAttribute("a"));
        assertEquals("student", this.repository.getSession(newId[0]).getAttribute("person"));
    }

    /** Another request of the user signs out. */
    @Test
    public void aSessionThatEndsDuringASaveStaysEnded() {
        final ExpiringSession session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    this.repository.delete(session.getId());
                    session.setAttribute("c", "late");
                });

        save(session);

        assertNull(load(session));
    }

    @Test
    public void expiryCountsTheTimesSetDuringASave() {
        final ExpiringSession session = savedSession();
        session.setAttribute("b", "early");
        duringNextSave(
                () -> {
                    assertFalse(session.isExpired());
                    session.setLastAccessedTime(
                            System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(10));
                    assertFalse(session.isExpired());
                    session.setMaxInactiveIntervalInSeconds(300);
                    assertTrue(session.isExpired());
                    session.setMaxInactiveIntervalInSeconds(-1);
                    assertFalse(session.isExpired());
                });

        save(session);
    }

    @Test
    public void unknownSessionIsNotFound() {
        assertNull(this.repository.getSession("unknown"));
    }
}
