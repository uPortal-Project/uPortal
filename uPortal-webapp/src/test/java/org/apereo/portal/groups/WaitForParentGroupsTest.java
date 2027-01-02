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
package org.apereo.portal.groups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.Configuration;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** Many requests ask for the groups of one member at the same time, as all guests do. */
public class WaitForParentGroupsTest {

    private static final int REQUESTS = 10;
    private static final String PARENTS = "org.apereo.portal.groups.GroupMemberImpl.parentGroups";
    private static final String STORED = "stored groups";
    private static final String CHILDREN = "org.apereo.portal.groups.EntityGroupImpl.children";

    @Rule public final Timeout perTest = Timeout.seconds(60);

    private final ICompositeGroupService groupService = mock(ICompositeGroupService.class);
    private final AtomicInteger questions = new AtomicInteger();
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answer = new CountDownLatch(1);
    private final List<Thread> threads = new ArrayList<>();
    private IEntityGroup before;
    private IEntityGroup after;
    private IEntity guest;
    private IEntity alice;

    private CacheManager caches;
    private ApplicationContextLocator contextLocator;
    private EntityTypesLocator typesLocator;

    @Before
    public void setUp() throws Exception {
        caches = CacheManager.newInstance(new Configuration().name("WaitForParentGroupsTest"));
        for (String name : Arrays.asList(PARENTS, CHILDREN, STORED)) {
            caches.addCache(new Cache(name, 100, false, false, 300, 300));
        }
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        typesLocator = new EntityTypesLocator(types);
        typesLocator.afterPropertiesSet();
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean("cacheManager", CacheManager.class)).thenReturn(caches);
        contextLocator = new ApplicationContextLocator(context);
        contextLocator.afterPropertiesSet();

        before = new EntityGroupImpl("before", IPerson.class);
        after = new EntityGroupImpl("after", IPerson.class);
        guest = new EntityImpl("guest", IPerson.class);
        alice = new EntityImpl("alice", IPerson.class);
    }

    @After
    public void tearDown() throws Exception {
        answer.countDown();
        // The guard is static, and the next test looks at what is left there
        for (Thread thread : threads) {
            thread.join();
        }
        typesLocator.destroy();
        contextLocator.destroy();
        caches.shutdown();
    }

    /** The first question waits for {@link #answer}. */
    private void theSourceIsSlow() {
        when(groupService.findParentGroups(guest))
                .thenAnswer(
                        invocation -> {
                            final boolean first = questions.incrementAndGet() == 1;
                            if (first) {
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                            }
                            return Collections.singleton(first ? before : after).iterator();
                        });
    }

    private Set<IEntityGroup> ask(IEntity member) {
        try (MockedStatic<GroupService> service = statically(GroupService.class)) {
            service.when(GroupService::getCompositeGroupService).thenReturn(groupService);
            return member.getParentGroups();
        }
    }

    private static <T> MockedStatic<T> statically(Class<T> type) {
        return mockStatic(type, withSettings().mockMaker(MockMakers.INLINE));
    }

    /** One request asks the source, and the others wait for it. */
    private List<FutureTask<Set<IEntityGroup>>> askTogether() throws InterruptedException {
        final List<FutureTask<Set<IEntityGroup>>> requests = new ArrayList<>();
        final List<Thread> waiting = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            final FutureTask<Set<IEntityGroup>> request = new FutureTask<>(() -> ask(guest));
            final Thread thread = new Thread(request);
            thread.setDaemon(true);
            thread.start();
            threads.add(thread);
            requests.add(request);
            if (i == 0) {
                asked.await();
            } else {
                waiting.add(thread);
            }
        }
        for (Thread thread : waiting) {
            while (thread.getState() != Thread.State.BLOCKED) {
                Thread.sleep(5);
            }
        }
        return requests;
    }

    @Test
    public void theOnesThatWaitedTakeTheAnswer() throws Exception {
        theSourceIsSlow();
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        answer.countDown();
        for (FutureTask<Set<IEntityGroup>> request : requests) {
            assertEquals(Collections.singleton(before), request.get());
        }
        assertEquals(1, questions.get());
    }

    @Test
    public void afterASignInTheOnesThatWaitedAskAgain() throws Exception {
        theSourceIsSlow();
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        signIn(guest);
        answer.countDown();
        for (FutureTask<Set<IEntityGroup>> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get());
        }
        assertEquals("one more question for all of them", 2, questions.get());
    }

    /** The next one asks for itself and for the others. */
    @Test
    public void anErrorIsOnlyForTheOneThatAsked() throws Exception {
        when(groupService.findParentGroups(guest))
                .thenAnswer(
                        invocation -> {
                            if (questions.incrementAndGet() == 1) {
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                                throw new GroupsException("away");
                            }
                            return Collections.singleton(after).iterator();
                        });
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        answer.countDown();
        assertThrows(ExecutionException.class, () -> requests.get(0).get());
        for (FutureTask<Set<IEntityGroup>> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get());
        }
        assertEquals(2, questions.get());
    }

    private void signIn(IEntity member) {
        final EntityIdentifier key = member.getUnderlyingEntityIdentifier();
        ParentGroupsCacheGuard.forget(key, () -> caches.getCache(PARENTS).remove(key));
    }

    /** Also with a request under way. */
    @Test
    public void afterASignInTheGroupsAreReadAgain() throws Exception {
        theSourceIsSlow();
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setParentGroupsCache(caches.getCache(PARENTS));
        listener.setChildrenCache(caches.getCache(CHILDREN));
        listener.setStoredGroupsCache(caches.getCache(STORED));
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier()).thenReturn(guest.getUnderlyingEntityIdentifier());

        listener.userAuthenticated(person);
        // The new session has a member of its own
        final IEntity signedIn = new EntityImpl("guest", IPerson.class);
        assertEquals(Collections.singleton(after), ask(signedIn));
        answer.countDown();

        for (FutureTask<Set<IEntityGroup>> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get());
        }
        assertEquals(Collections.singleton(after), ask(signedIn));
        assertEquals(2, questions.get());
    }

    @Test
    public void aSignInOfAnotherPersonDoesntCount() throws Exception {
        theSourceIsSlow();
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        signIn(alice);
        answer.countDown();
        for (FutureTask<Set<IEntityGroup>> request : requests) {
            assertEquals(Collections.singleton(before), request.get());
        }
        assertEquals(1, questions.get());
    }

    @Test
    public void nothingIsLeftOfARead() {
        when(groupService.findParentGroups(alice))
                .thenThrow(new GroupsException("away"))
                .thenReturn(Collections.emptyIterator());
        assertThrows(GroupsException.class, () -> ask(alice));
        assertEquals(Collections.emptySet(), ask(alice));
        assertEquals(
                Collections.emptySet(),
                ReflectionTestUtils.getField(ParentGroupsCacheGuard.class, "reads"));
    }

    @Test
    public void anotherPersonDoesntWait() throws Exception {
        theSourceIsSlow();
        when(groupService.findParentGroups(alice))
                .thenReturn(Collections.singleton(after).iterator());
        final List<FutureTask<Set<IEntityGroup>>> requests = askTogether();
        assertEquals(Collections.singleton(after), ask(alice));
        assertEquals("the guests still wait", false, requests.get(0).isDone());
    }
}
