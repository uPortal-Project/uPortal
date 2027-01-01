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
package org.apereo.portal.utils.cache;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/**
 * Behavior of the user attribute cache: hits and misses, people whom nobody knows, searches,
 * eviction of a user and purging by username tag. Runs on the portal's own cache with the tags, as
 * configured in cache-regions.properties.
 */
public class CachingPersonAttributeDaoTest {

    private static final String CACHE_NAME = "org.apereo.services.persondir.USER_INFO.merged";

    @Mock private PersonAttributeSource delegate;

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private InvalidatingCacheManager cacheManager;
    private InvalidatingCache cache;
    private final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
    private CachingPersonAttributeDao dao;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        cacheManager =
                new InvalidatingCacheManager(
                        Arrays.asList(region(CACHE_NAME), region(CACHE_NAME + ".incomplete")),
                        null);
        cache = cacheManager.getCache(CACHE_NAME);
        purger.setCacheManager(cacheManager);

        dao =
                new CachingPersonAttributeDao(
                        delegate, SourceAwareCache.require(cacheManager, CACHE_NAME));

        when(delegate.getPerson(any()))
                .thenAnswer(
                        invocation -> {
                            final String name = invocation.getArgument(0);
                            return name.startsWith("unknown") ? null : person(name);
                        });
    }

    private static PersonAttributes person(String name) {
        return new SimplePersonAttributes(name, Collections.emptyMap());
    }

    private static CacheRegion region(String name) {
        return CacheRegion.named(name)
                .maximumSize(100)
                .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                .build();
    }

    @AfterEach
    public void tearDown() {
        threads.shutdownNow();
        cacheManager.close();
    }

    @Test
    public void missThenHitForEqualSeeds() {
        final PersonAttributes first = dao.getPerson("student");
        final PersonAttributes second = dao.getPerson("student");

        assertEquals("student", first.getName());
        assertSame(first, second);
        verify(delegate, times(1)).getPerson(any());
        assertEquals(1, cache.getNativeCache().asMap().size());
    }

    @Test
    public void aSignInForgetsThePersonAndTheSearchForTheName() {
        final Map<String, List<Object>> query = Map.of("username", List.of("student"));
        when(delegate.search(any())).thenReturn(PeopleFound.nobody());
        dao.getPerson("student");
        dao.search(query);
        dao.getPerson("staff");

        dao.removeUserAttributes("student");

        dao.getPerson("student");
        dao.search(query);
        dao.getPerson("staff");
        verify(delegate, times(2)).getPerson("student");
        verify(delegate, times(2)).search(query);
        verify(delegate, times(1)).getPerson("staff");
    }

    /** In a cache with a shorter time to live, and each hit says that a source is missing. */
    @Test
    public void resultWithoutAFailedSourceIsCachedApart() {
        doAnswer(
                        i -> {
                            SourceFailures.add("ldap", new IllegalStateException("refused"));
                            return null;
                        })
                .when(delegate)
                .getPerson(any());
        for (int i = 0; i < 2; i++) {
            try (SourceFailures.Recorder failures = SourceFailures.record()) {
                assertNull(dao.getPerson("student"));
                assertEquals(Collections.singleton("ldap"), failures.getSources());
            }
        }

        verify(delegate, times(1)).getPerson(any());
        assertEquals(0, cache.getNativeCache().asMap().size());
        assertEquals(
                1,
                purger.purgeCacheEntries(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student")));
    }

    /** The portlets of a page ask at the same time. */
    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void callersOfTheSameTimeGetTheAnswerOfTheFirst() throws Exception {
        doAnswer(
                        i -> {
                            awaitOtherCallers(3);
                            SourceFailures.add("ldap", new IllegalStateException("refused"));
                            return person("student");
                        })
                .when(delegate)
                .getPerson(any());

        final Set<Object> answers = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Future<Object> call : callAtOnce(4)) {
            answers.add(call.get());
        }

        assertEquals(1, answers.size(), "the same object for all");
        verify(delegate, times(1)).getPerson(any());
    }

    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void callersOfTheSameTimeGetTheFailureOfTheFirstAndLaterOnesDoNot() throws Exception {
        final RuntimeException failure = new IllegalStateException("broken");
        doAnswer(
                        i -> {
                            awaitOtherCallers(3);
                            SourceFailures.add("ldap", failure);
                            throw failure;
                        })
                .doReturn(null)
                .when(delegate)
                .getPerson(any());

        final List<Future<Set<String>>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            calls.add(
                    threads.submit(
                            () -> {
                                try (SourceFailures.Recorder notes = SourceFailures.record()) {
                                    assertSame(
                                            failure,
                                            assertThrows(
                                                    IllegalStateException.class,
                                                    () -> dao.getPerson("student")));
                                    return notes.getSources();
                                }
                            }));
        }
        for (final Future<Set<String>> call : calls) {
            assertEquals(Collections.singleton("ldap"), call.get());
        }

        verify(delegate, times(1)).getPerson(any());
        assertNull(dao.getPerson("student"));
    }

    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void anAnswerFromBeforeARemovalIsNotGivenToLaterCallers() throws Exception {
        final PersonAttributes old = person("old");
        final PersonAttributes current = person("new");
        final CountDownLatch reading = new CountDownLatch(1);
        final CountDownLatch goOn = new CountDownLatch(1);
        doAnswer(
                        i -> {
                            reading.countDown();
                            goOn.await();
                            return old;
                        })
                .doReturn(current)
                .when(delegate)
                .getPerson(any());

        final Future<Object> before = callAtOnce(1).get(0);
        reading.await();
        dao.removeUserAttributes("student");
        assertSame(current, dao.getPerson("student"));
        goOn.countDown();

        assertSame(old, before.get());
        assertSame(current, dao.getPerson("student"));
        verify(delegate, times(2)).getPerson(any());
    }

    /** A source that asks for the same person would wait for itself. */
    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSourceCanAskForTheSamePersonAgain() {
        final PersonAttributes inner = person("student");
        doAnswer(i -> dao.getPerson("student")).doReturn(inner).when(delegate).getPerson(any());

        assertSame(inner, dao.getPerson("student"));
        verify(delegate, times(2)).getPerson(any());
    }

    /** As when two sources ask for each other's person. */
    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aCallerThatWaitedTooLongAsksByItself() throws Exception {
        dao.setMaxWaitMillis(1);
        final CountDownLatch secondHasAsked = new CountDownLatch(1);
        doAnswer(
                        i -> {
                            secondHasAsked.await();
                            return null;
                        })
                .doAnswer(
                        i -> {
                            secondHasAsked.countDown();
                            return null;
                        })
                .when(delegate)
                .getPerson(any());

        for (final Future<Object> call : callAtOnce(2)) {
            assertNull(call.get());
        }
        verify(delegate, times(2)).getPerson(any());
    }

    private List<Future<Object>> callAtOnce(int callers) {
        final List<Future<Object>> calls = new ArrayList<>();
        for (int i = 0; i < callers; i++) {
            calls.add(threads.submit(() -> dao.getPerson("student")));
        }
        return calls;
    }

    /** The first caller is inside the source, and the others wait for it. */
    private void awaitOtherCallers(int callers) throws InterruptedException {
        while (Thread.getAllStackTraces().entrySet().stream()
                        .filter(e -> e.getKey().getState() == Thread.State.TIMED_WAITING)
                        .filter(
                                e ->
                                        Arrays.stream(e.getValue())
                                                .anyMatch(
                                                        f ->
                                                                f.getMethodName().equals("await")
                                                                        && f.getClassName()
                                                                                .contains(
                                                                                        "$Reading")))
                        .count()
                < callers) {
            Thread.sleep(5);
        }
    }

    @Test
    public void differentUsersAreCachedSeparately() {
        dao.getPerson("student");
        dao.getPerson("staff");
        dao.getPerson("staff");

        verify(delegate, times(2)).getPerson(any());
        assertEquals(2, cache.getNativeCache().asMap().size());
    }

    @Test
    public void nullResultsAreCachedAsMarker() {
        assertNull(dao.getPerson("unknown1"));
        assertNull(dao.getPerson("unknown1"));

        verify(delegate, times(1)).getPerson(any());
        assertEquals(1, cache.getNativeCache().asMap().size());
    }

    /** Nobody found is an answer of a search too. */
    @Test
    public void searchesAreCachedByTheirValues() {
        final PeopleFound smiths = new PeopleFound(Set.of(person("amy"), person("zoe")), false);
        when(delegate.search(Map.of("sn", List.of("Smith")))).thenReturn(smiths);
        when(delegate.search(Map.of("sn", List.of("Jones")))).thenReturn(PeopleFound.nobody());

        for (int i = 0; i < 2; i++) {
            assertEquals(smiths, dao.search(Map.of("sn", List.of("Smith"))));
            assertEquals(PeopleFound.nobody(), dao.search(Map.of("sn", List.of("Jones"))));
        }
        verify(delegate, times(2)).search(any());
    }

    /** They can come from other sources, and the values are the ones that somebody typed. */
    @Test
    public void aPersonAndASearchForTheNameAreCachedApart() {
        final Map<String, List<Object>> byName = Map.of("username", List.of("student"));
        when(delegate.search(byName)).thenReturn(PeopleFound.nobody());

        assertEquals("student", dao.getPerson("student").getName());
        assertEquals(PeopleFound.nobody(), dao.search(byName));
        assertEquals(
                2,
                purger.purgeCacheEntries(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student")),
                "Logging out forgets both");
    }

    @Test
    public void removeUserAttributesEvictsTheUser() {
        dao.getPerson("student");
        dao.getPerson("staff");

        dao.removeUserAttributes("student");
        dao.getPerson("student");
        dao.getPerson("staff");

        // student was loaded twice, staff once
        verify(delegate, times(3)).getPerson(any());
    }

    @Test
    public void removeUserAttributesDropsWhatWasReadAhead() {
        final List<List<String>> reads = new ArrayList<>();
        final Function<List<String>, Map<String, List<String>>> reader =
                names -> {
                    reads.add(new ArrayList<>(names));
                    return Collections.emptyMap();
                };
        try (ReadAhead ahead = ReadAhead.of(Arrays.asList("student", "faculty"))) {
            ReadAhead.find(this, "student", reader);
            dao.removeUserAttributes("faculty");
            ReadAhead.find(this, "faculty", reader);
        }
        assertEquals(2, reads.size());
    }

    @Test
    public void usernameTagPurgeEvictsOnlyThatUser() {
        dao.getPerson("student");
        dao.getPerson("staff");

        final int purged =
                purger.purgeCacheEntries(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));

        assertEquals(1, purged);
        assertEquals(1, cache.getNativeCache().asMap().size());
        dao.getPerson("student");
        dao.getPerson("staff");
        verify(delegate, times(3)).getPerson(any());
    }

    /** It doesn't wait for a read that is under way, and that one isn't stored. */
    @Test
    public void aSignInReadsTheAttributesAgain() throws Exception {
        final CountDownLatch asked = new CountDownLatch(1);
        final CountDownLatch answer = new CountDownLatch(1);
        final AtomicInteger questions = new AtomicInteger();
        doAnswer(
                        invocation -> {
                            final int question = questions.incrementAndGet();
                            if (question == 1) {
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                            }
                            return person(question == 1 ? "before" : "after");
                        })
                .when(delegate)
                .getPerson(any());
        final Future<PersonAttributes> old = threads.submit(() -> dao.getPerson("student"));
        assertTrue(asked.await(30, TimeUnit.SECONDS));
        final IPerson student = mock(IPerson.class);
        when(student.getUserName()).thenReturn("student");
        purger.purgeCacheEntries(UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));
        dao.userAuthenticated(student);

        final Future<PersonAttributes> signIn = threads.submit(() -> dao.getPerson("student"));
        try {
            assertEquals("after", signIn.get(25, TimeUnit.SECONDS).getName());
        } finally {
            answer.countDown();
        }
        old.get();
        assertEquals("after", dao.getPerson("student").getName());
    }
}
