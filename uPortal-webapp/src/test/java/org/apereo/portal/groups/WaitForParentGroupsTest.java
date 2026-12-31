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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;

/** Many requests ask for the groups of one member at the same time, as all guests do. */
// In the thread of the test, because the static mocks belong to that thread
@Timeout(60)
public class WaitForParentGroupsTest {

    private static final int REQUESTS = 10;

    private final ICompositeGroupService groupService = mock(ICompositeGroupService.class);
    private final AtomicInteger questions = new AtomicInteger();
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answer = new CountDownLatch(1);
    private IEntityGroup before;
    private IEntityGroup after;
    private IEntity guest;
    private IEntity alice;

    /** What a request got: the groups, and the sources that were noted as failed. */
    private record Answer(Set<IEntityGroup> groups, Set<String> failed) {}

    private final List<MockedStatic<?>> statics = new ArrayList<>();

    @BeforeEach
    public void setUp() {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(new ConcurrentMapCacheManager());
        final MockedStatic<EntityTypesLocator> locator = mockStatic(EntityTypesLocator.class);
        statics.add(locator);
        locator.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        final MockedStatic<ApplicationContextLocator> contexts =
                mockStatic(ApplicationContextLocator.class);
        statics.add(contexts);
        contexts.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);

        before = new EntityGroupImpl("before", IPerson.class);
        after = new EntityGroupImpl("after", IPerson.class);
        guest = new EntityImpl("guest", IPerson.class);
        alice = new EntityImpl("alice", IPerson.class);
    }

    @AfterEach
    public void tearDown() {
        answer.countDown();
        statics.forEach(MockedStatic::close);
    }

    /** The first question waits for {@link #answer}. */
    private void theSourceIsSlow(boolean fails) {
        when(groupService.findParentGroups(guest))
                .thenAnswer(
                        invocation -> {
                            final boolean first = questions.incrementAndGet() == 1;
                            if (first) {
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                            }
                            if (fails) {
                                SourceFailures.add("directory", new IOException("away"));
                            }
                            return Collections.singleton(first ? before : after).iterator();
                        });
    }

    private Answer ask(IEntity member) {
        try (MockedStatic<GroupService> service = mockStatic(GroupService.class);
                SourceFailures.Recorder failures = SourceFailures.record()) {
            service.when(GroupService::getCompositeGroupService).thenReturn(groupService);
            final Set<IEntityGroup> groups = member.getParentGroups();
            return new Answer(groups, failures.getSources());
        }
    }

    /** One request asks the source, and the others wait for it. */
    private List<FutureTask<Answer>> askTogether() throws InterruptedException {
        final List<FutureTask<Answer>> requests = new ArrayList<>();
        final List<Thread> waiting = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            final FutureTask<Answer> request = new FutureTask<>(() -> ask(guest));
            final Thread thread = new Thread(request);
            thread.setDaemon(true);
            thread.start();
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
        theSourceIsSlow(false);
        final List<FutureTask<Answer>> requests = askTogether();
        answer.countDown();
        for (FutureTask<Answer> request : requests) {
            assertEquals(
                    new Answer(Collections.singleton(before), Collections.emptySet()),
                    request.get());
        }
        assertEquals(1, questions.get());
    }

    @Test
    public void anIncompleteAnswerIsAlsoIncompleteForTheOnesThatWaited() throws Exception {
        theSourceIsSlow(true);
        final List<FutureTask<Answer>> requests = askTogether();
        answer.countDown();
        for (FutureTask<Answer> request : requests) {
            assertEquals(
                    new Answer(Collections.singleton(before), Collections.singleton("directory")),
                    request.get());
        }
        assertEquals(1, questions.get());
    }

    @Test
    public void afterAChangeTheOnesThatWaitedAskAgain() throws Exception {
        theSourceIsSlow(false);
        final List<FutureTask<Answer>> requests = askTogether();
        ((GroupMemberImpl) guest).invalidateInParentGroupsCache(Collections.singleton(guest));
        answer.countDown();
        for (FutureTask<Answer> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get().groups());
        }
        assertEquals(2, questions.get(), "one more question for all of them");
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
        final List<FutureTask<Answer>> requests = askTogether();
        answer.countDown();
        assertThrows(ExecutionException.class, () -> requests.get(0).get());
        for (FutureTask<Answer> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get().groups());
        }
        assertEquals(2, questions.get());
    }

    /** Also with a request under way. */
    @Test
    public void afterASignInTheGroupsAreReadAgain() throws Exception {
        theSourceIsSlow(false);
        final List<FutureTask<Answer>> requests = askTogether();
        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setCacheManager(
                ApplicationContextLocator.getApplicationContext().getBean(CacheManager.class));
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier()).thenReturn(guest.getUnderlyingEntityIdentifier());

        listener.userAuthenticated(person);
        // The new session has a member of its own
        final IEntity signedIn = new EntityImpl("guest", IPerson.class);
        assertEquals(Collections.singleton(after), ask(signedIn).groups());
        answer.countDown();

        for (FutureTask<Answer> request : requests.subList(1, REQUESTS)) {
            assertEquals(Collections.singleton(after), request.get().groups());
        }
        assertEquals(Collections.singleton(after), ask(signedIn).groups());
        assertEquals(2, questions.get());
    }

    @Test
    public void aSignInOfAnotherPersonDoesntCount() throws Exception {
        theSourceIsSlow(false);
        final List<FutureTask<Answer>> requests = askTogether();
        ParentGroupsCacheGuard.memberChanged(alice.getKey(), () -> {});
        answer.countDown();
        for (FutureTask<Answer> request : requests) {
            assertEquals(Collections.singleton(before), request.get().groups());
        }
        assertEquals(1, questions.get());
    }

    @Test
    public void anotherPersonDoesntWait() throws Exception {
        theSourceIsSlow(false);
        when(groupService.findParentGroups(alice))
                .thenReturn(Collections.singleton(after).iterator());
        final List<FutureTask<Answer>> requests = askTogether();
        assertEquals(Collections.singleton(after), ask(alice).groups());
        assertEquals(false, requests.get(0).isDone(), "the guests still wait");
    }
}
