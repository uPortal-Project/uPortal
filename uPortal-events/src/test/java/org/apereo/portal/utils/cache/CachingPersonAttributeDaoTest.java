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
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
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
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.cache.Cache;

/**
 * Behaviour of the user attribute cache: hits and misses, key equality, cached null results,
 * eviction by seed and purging by username tag. Runs on the portal's own cache with the tags, as
 * configured in cache-regions.properties.
 */
public class CachingPersonAttributeDaoTest {

    private static final String CACHE_NAME = "org.apereo.services.persondir.USER_INFO.merged";

    @Mock private IPersonAttributeDao delegate;
    @Mock private IPersonAttributeDaoFilter filter;

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private InvalidatingCacheManager cacheManager;
    private InvalidatingCache cache;
    private final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
    private PersonDirectoryCacheKeyGenerator keyGenerator;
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

        final SimpleUsernameAttributeProvider usernameAttributeProvider =
                new SimpleUsernameAttributeProvider("username");
        keyGenerator = new PersonDirectoryCacheKeyGenerator();
        keyGenerator.setUsernameAttributeProvider(usernameAttributeProvider);
        keyGenerator.setIgnoreEmptyAttributes(true);

        dao = new CachingPersonAttributeDao();
        dao.setUsernameAttributeProvider(usernameAttributeProvider);
        dao.setCacheNullResults(true);
        dao.setCacheKeyGenerator(keyGenerator);
        dao.setUserInfoCache(SourceAwareCache.require(cacheManager, CACHE_NAME));
        dao.setCachedPersonAttributesDao(delegate);

        when(delegate.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenAnswer(
                        invocation -> {
                            final Map<String, List<Object>> seed = invocation.getArgument(0);
                            final List<Object> username = seed.get("username");
                            if (username == null || username.isEmpty()) {
                                return null;
                            }
                            final String name = (String) username.get(0);
                            if (name.startsWith("unknown")) {
                                return null;
                            }
                            return Collections.singleton(
                                    new NamedPersonImpl(name, Collections.emptyMap()));
                        });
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

    private static Map<String, List<Object>> seed(String username) {
        final Map<String, List<Object>> seed = new HashMap<>();
        seed.put("username", Collections.singletonList(username));
        return seed;
    }

    @Test
    public void missThenHitForEqualSeeds() {
        final Set<IPersonAttributes> first =
                dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        final Set<IPersonAttributes> second =
                dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);

        assertEquals("student", first.iterator().next().getName());
        assertSame(first, second);
        verify(delegate, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(1, cache.getNativeCache().asMap().size());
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
                .getPeopleWithMultivaluedAttributes(any(), any());
        for (int i = 0; i < 2; i++) {
            try (SourceFailures.Recorder failures = SourceFailures.record()) {
                assertNull(dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
                assertEquals(Collections.singleton("ldap"), failures.getSources());
            }
        }

        verify(delegate, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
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
                            return Collections.singleton(
                                    new NamedPersonImpl("student", Collections.emptyMap()));
                        })
                .when(delegate)
                .getPeopleWithMultivaluedAttributes(any(), any());

        final Set<Object> answers = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Future<Object> call : callAtOnce(4)) {
            answers.add(call.get());
        }

        assertEquals(1, answers.size(), "the same object for all");
        verify(delegate, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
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
                .doReturn(Collections.emptySet())
                .when(delegate)
                .getPeopleWithMultivaluedAttributes(any(), any());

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
                                                    () ->
                                                            dao.getPeopleWithMultivaluedAttributes(
                                                                    seed("student"), filter)));
                                    return notes.getSources();
                                }
                            }));
        }
        for (final Future<Set<String>> call : calls) {
            assertEquals(Collections.singleton("ldap"), call.get());
        }

        verify(delegate, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(
                Collections.emptySet(),
                dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
    }

    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void anAnswerFromBeforeARemovalIsNotGivenToLaterCallers() throws Exception {
        final Set<IPersonAttributes> old =
                Collections.singleton(new NamedPersonImpl("old", Collections.emptyMap()));
        final Set<IPersonAttributes> current =
                Collections.singleton(new NamedPersonImpl("new", Collections.emptyMap()));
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
                .getPeopleWithMultivaluedAttributes(any(), any());

        final Future<Object> before = callAtOnce(1).get(0);
        reading.await();
        dao.removeUserAttributes("student");
        assertSame(current, dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
        goOn.countDown();

        assertSame(old, before.get());
        assertSame(current, dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    /** A source that asks for the same person would wait for itself. */
    @Test
    @Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSourceCanAskForTheSamePersonAgain() {
        final Set<IPersonAttributes> inner = Collections.emptySet();
        doAnswer(i -> dao.getPeopleWithMultivaluedAttributes(seed("student"), filter))
                .doReturn(inner)
                .when(delegate)
                .getPeopleWithMultivaluedAttributes(any(), any());

        assertSame(inner, dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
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
                            return Collections.emptySet();
                        })
                .doAnswer(
                        i -> {
                            secondHasAsked.countDown();
                            return Collections.emptySet();
                        })
                .when(delegate)
                .getPeopleWithMultivaluedAttributes(any(), any());

        for (final Future<Object> call : callAtOnce(2)) {
            assertEquals(Collections.emptySet(), call.get());
        }
        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    private List<Future<Object>> callAtOnce(int callers) {
        final List<Future<Object>> calls = new ArrayList<>();
        for (int i = 0; i < callers; i++) {
            calls.add(
                    threads.submit(
                            () -> dao.getPeopleWithMultivaluedAttributes(seed("student"), filter)));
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
        dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);

        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(2, cache.getNativeCache().asMap().size());
    }

    @Test
    public void nullResultsAreCachedAsMarker() {
        assertNull(dao.getPeopleWithMultivaluedAttributes(seed("unknown1"), filter));
        assertNull(dao.getPeopleWithMultivaluedAttributes(seed("unknown1"), filter));

        verify(delegate, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(1, cache.getNativeCache().asMap().size());
    }

    @Test
    public void nullResultsAreNotCachedWhenDisabled() {
        dao.setCacheNullResults(false);
        assertNull(dao.getPeopleWithMultivaluedAttributes(seed("unknown1"), filter));
        assertNull(dao.getPeopleWithMultivaluedAttributes(seed("unknown1"), filter));

        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(0, cache.getNativeCache().asMap().size());
    }

    @Test
    public void seedWithoutKeyAttributesIsNotCached() {
        dao.getPeopleWithMultivaluedAttributes(new HashMap<>(), filter);
        dao.getPeopleWithMultivaluedAttributes(new HashMap<>(), filter);

        verify(delegate, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
        assertEquals(0, cache.getNativeCache().asMap().size());
    }

    /** uPortal's cache ignores a null key, but another one can refuse it. */
    @Test
    public void anAnswerWithoutAKeyNeverGetsToTheCache() {
        final Cache strict = mock(Cache.class);
        dao.setUserInfoCache(new SourceAwareCache(strict, strict));
        final Set<IPersonAttributes> people = Collections.emptySet();
        doReturn(people).when(delegate).getPeopleWithMultivaluedAttributes(any(), any());

        assertSame(people, dao.getPeopleWithMultivaluedAttributes(new HashMap<>(), filter));
        verifyNoInteractions(strict);
    }

    @Test
    public void removeUserAttributesEvictsTheUser() {
        dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);

        dao.removeUserAttributes("student");
        dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);

        // student was loaded twice, staff once
        verify(delegate, times(3)).getPeopleWithMultivaluedAttributes(any(), any());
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
        dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);

        final int purged =
                purger.purgeCacheEntries(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));

        assertEquals(1, purged);
        assertEquals(1, cache.getNativeCache().asMap().size());
        dao.getPeopleWithMultivaluedAttributes(seed("student"), filter);
        dao.getPeopleWithMultivaluedAttributes(seed("staff"), filter);
        verify(delegate, times(3)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    @Test
    public void keysAreEqualForEqualSeedsAndIgnoreEmptyAttributes() throws Exception {
        final Method method =
                IPersonAttributeDao.class.getMethod(
                        "getPeopleWithMultivaluedAttributes",
                        Map.class,
                        IPersonAttributeDaoFilter.class);
        final Map<String, List<Object>> withEmpty = seed("student");
        withEmpty.put("mail", Collections.emptyList());

        final Object key = keyGenerator.generate(dao, method, seed("student"));
        assertEquals(key, keyGenerator.generate(dao, method, seed("student")));
        assertEquals(
                key.hashCode(), keyGenerator.generate(dao, method, seed("student")).hashCode());
        assertEquals(key, keyGenerator.generate(dao, method, withEmpty));
        assertNotEquals(key, keyGenerator.generate(dao, method, seed("staff")));
        assertEquals(
                Collections.singleton(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student")),
                ((CacheKey) key).getTags());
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
                            return Collections.singleton(
                                    new NamedPersonImpl(
                                            question == 1 ? "before" : "after",
                                            Collections.emptyMap()));
                        })
                .when(delegate)
                .getPeopleWithMultivaluedAttributes(any(), any());
        final Future<Set<IPersonAttributes>> old =
                threads.submit(
                        () -> dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
        assertTrue(asked.await(30, TimeUnit.SECONDS));
        final IPerson student = mock(IPerson.class);
        when(student.getUserName()).thenReturn("student");
        purger.purgeCacheEntries(UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));
        dao.userAuthenticated(student);

        final Future<Set<IPersonAttributes>> signIn =
                threads.submit(
                        () -> dao.getPeopleWithMultivaluedAttributes(seed("student"), filter));
        try {
            assertEquals("after", signIn.get(25, TimeUnit.SECONDS).iterator().next().getName());
        } finally {
            answer.countDown();
        }
        old.get();
        assertEquals(
                "after",
                dao.getPeopleWithMultivaluedAttributes(seed("student"), filter)
                        .iterator()
                        .next()
                        .getName());
    }
}
