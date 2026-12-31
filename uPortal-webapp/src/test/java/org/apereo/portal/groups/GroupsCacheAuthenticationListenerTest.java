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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.UserRemovedEvent;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.cache.SourceAwareCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

public class GroupsCacheAuthenticationListenerTest {

    private MockedStatic<EntityTypesLocator> entityTypes;

    @BeforeEach
    public void setUp() {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(IPerson.class)).thenReturn(2);
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
    }

    @AfterEach
    public void tearDown() {
        entityTypes.close();
    }

    @Test
    public void testUserAuthenticated() {

        final IPerson person = PersonFactory.createPerson();
        person.setAttribute(IPerson.USERNAME, "mock.person");
        final IPerson other = PersonFactory.createPerson();
        other.setAttribute(IPerson.USERNAME, "other.person");

        final IEntityGroup group = new MockEntityGroup("mock.group", IPerson.class);
        final IEntityGroup otherGroup = new MockEntityGroup("other.group", IPerson.class);

        final Cache parentGroupsCache = new ConcurrentMapCache("parentGroupsCache");
        parentGroupsCache.put(person.getEntityIdentifier(), Collections.singleton(group));
        parentGroupsCache.put(other.getEntityIdentifier(), Collections.singleton(otherGroup));

        final Cache childrenCache = new ConcurrentMapCache("childrenCache");
        childrenCache.put(group.getUnderlyingEntityIdentifier(), new Object());
        childrenCache.put(otherGroup.getUnderlyingEntityIdentifier(), new Object());

        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setParentGroupsCache(
                new SourceAwareCache(parentGroupsCache, new ConcurrentMapCache("incomplete")));
        listener.setChildrenCache(
                new SourceAwareCache(childrenCache, new ConcurrentMapCache("incomplete")));
        final Cache storedGroupsCache = new ConcurrentMapCache("storedGroupsCache");
        storedGroupsCache.put("mock.person:2", Collections.singletonList(group));
        storedGroupsCache.put("other.person:2", Collections.singletonList(otherGroup));
        listener.setStoredGroupsCache(storedGroupsCache);
        listener.userAuthenticated(person);

        // The user's parent groups and those groups' children are purged
        assertNull(parentGroupsCache.get(person.getEntityIdentifier()));
        assertNull(childrenCache.get(group.getUnderlyingEntityIdentifier()));
        // So are the groups that the store read for the user
        assertNull(storedGroupsCache.get("mock.person:2"));
        // Another user's entries stay
        assertNotNull(storedGroupsCache.get("other.person:2"));
        assertNotNull(parentGroupsCache.get(other.getEntityIdentifier()));
        assertNotNull(childrenCache.get(otherGroup.getUnderlyingEntityIdentifier()));
    }

    /** Even if the parent groups aren't in the cache, as after an eviction. */
    @Test
    public void forgetsTheStoredGroupsWithoutParentGroupsInTheCache() {
        final IPerson person = PersonFactory.createPerson();
        person.setAttribute(IPerson.USERNAME, "mock.person");
        final Cache storedGroupsCache = new ConcurrentMapCache("storedGroupsCache");
        storedGroupsCache.put("mock.person:2", Collections.emptyList());
        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setParentGroupsCache(
                new SourceAwareCache(
                        new ConcurrentMapCache("parentGroupsCache"),
                        new ConcurrentMapCache("incomplete")));
        listener.setStoredGroupsCache(storedGroupsCache);

        listener.userAuthenticated(person);

        assertNull(storedGroupsCache.get("mock.person:2"));
    }

    /** The members of a group are looked up by the group's key in the database. */
    @Test
    public void forgetsTheGroupsAndMembershipsOfARemovedUser() {
        final EntityIdentifier removed = new EntityIdentifier("mock.person", IPerson.class);
        final Cache parentGroupsCache = new ConcurrentMapCache("parentGroupsCache");
        parentGroupsCache.put(removed, Collections.emptySet());
        final EntityIdentifier group = new CompositeEntityIdentifier("14", IEntityGroup.class);
        final EntityIdentifier otherGroup = new CompositeEntityIdentifier("15", IEntityGroup.class);
        final Cache childrenCache = new ConcurrentMapCache("childrenCache");
        childrenCache.put(group, new Object());
        childrenCache.put(otherGroup, new Object());
        final Cache storedGroupsCache = new ConcurrentMapCache("storedGroupsCache");
        storedGroupsCache.put("mock.person:2", Collections.emptyList());
        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setParentGroupsCache(
                new SourceAwareCache(parentGroupsCache, new ConcurrentMapCache("incomplete")));
        listener.setChildrenCache(
                new SourceAwareCache(childrenCache, new ConcurrentMapCache("incomplete")));
        listener.setStoredGroupsCache(storedGroupsCache);

        listener.userRemoved(new UserRemovedEvent(this, "mock.person", 7, List.of("14")));

        assertNull(parentGroupsCache.get(removed));
        assertNull(storedGroupsCache.get("mock.person:2"));
        assertNull(childrenCache.get(group));
        assertNotNull(childrenCache.get(otherGroup));
    }
}
