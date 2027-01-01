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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.cache.SourceAwareCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;

/** Which answers are stored when somebody signs in while the groups of a person are read. */
public class SignInDuringAReadOfGroupsTest {

    private final GenericApplicationContext context = new GenericApplicationContext();
    private final ConcurrentMapCacheManager cacheManager = new ConcurrentMapCacheManager();
    private final LocalGroupsCacheAuthenticationListener listener =
            new LocalGroupsCacheAuthenticationListener();
    private MockedStatic<EntityTypesLocator> entityTypes;
    private MockedStatic<ApplicationContextLocator> appContext;
    private MockedStatic<GroupService> groupService;
    private Runnable duringTheRead;

    @BeforeEach
    public void setUp() {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(2);
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        context.getBeanFactory().registerSingleton("cacheManager", cacheManager);
        context.refresh();
        appContext = mockStatic(ApplicationContextLocator.class);
        appContext.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);
        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(
                        call -> {
                            duringTheRead.run();
                            return Collections.emptyIterator();
                        });
        groupService = mockStatic(GroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(composite);
        listener.setCacheManager(cacheManager);
    }

    @AfterEach
    public void tearDown() {
        groupService.close();
        appContext.close();
        entityTypes.close();
        context.close();
    }

    @Test
    public void ofAnotherPersonStoresTheAnswer() {
        assertNotNull(storedAfterRead("ofAnother", () -> signIn("somebody")));
    }

    @Test
    public void ofTheSamePersonDoesNotStoreTheAnswer() {
        assertNull(storedAfterRead("ofTheSame", () -> signIn("ofTheSame")));
    }

    @Test
    public void aChangeOfGroupsDoesNotStoreTheAnswer() {
        assertNull(storedAfterRead("change", () -> ParentGroupsCacheGuard.changed(() -> {})));
    }

    /** The guard keeps a limited number of sign-ins, and none is lost with that. */
    @Test
    public void ofTheSamePersonBeforeManyOthersDoesNotStoreTheAnswer() {
        assertNull(
                storedAfterRead(
                        "beforeMany",
                        () -> {
                            signIn("beforeMany");
                            for (int i = 0; i < ParentGroupsCacheGuard.MAX_MEMBERS; i++) {
                                ParentGroupsCacheGuard.memberChanged("other" + i, () -> {});
                            }
                        }));
    }

    @Test
    public void groupsReadAheadDuringASignInAreNotKept() {
        assertReadAgainAfter(evictions -> ParentGroupsCacheGuard.memberChanged("ahead", evictions));
    }

    @Test
    public void groupsReadAheadDuringAChangeAreNotKept() {
        assertReadAgainAfter(ParentGroupsCacheGuard::changed);
    }

    private void assertReadAgainAfter(Consumer<Runnable> change) {
        final AtomicInteger reads = new AtomicInteger();
        duringTheRead = reads::incrementAndGet;
        final IGroupMember member = new EntityImpl("ahead", IPerson.class);
        try (ReadAhead ahead = ReadAhead.of(List.of("ahead"))) {
            change.accept(member::getParentGroups);
            member.getParentGroups();
        }
        assertEquals(2, reads.get());
    }

    @Test
    public void theGroupsGoInOneStepWithTheCount() {
        final AtomicBoolean inOneStep = new AtomicBoolean();
        final Cache parentGroups =
                new ConcurrentMapCache("parentGroups") {
                    @Override
                    public void evict(Object key) {
                        inOneStep.set(ParentGroupsCacheGuard.inStep());
                        super.evict(key);
                    }
                };
        parentGroups.put(
                new EntityImpl("amy", IPerson.class).getUnderlyingEntityIdentifier(),
                Collections.emptySet());
        listener.setParentGroupsCache(
                new SourceAwareCache(parentGroups, new ConcurrentMapCache("incomplete")));

        signIn("amy");

        assertTrue(inOneStep.get());
    }

    private void signIn(String userName) {
        final IPerson person = PersonFactory.createPerson();
        person.setAttribute(IPerson.USERNAME, userName);
        listener.userAuthenticated(person);
    }

    private Cache.ValueWrapper storedAfterRead(String userName, Runnable meanwhile) {
        duringTheRead = meanwhile;
        final IGroupMember member = new EntityImpl(userName, IPerson.class);
        member.getParentGroups();
        return cacheManager
                .getCache("org.apereo.portal.groups.GroupMemberImpl.parentGroups")
                .get(member.getUnderlyingEntityIdentifier());
    }
}
