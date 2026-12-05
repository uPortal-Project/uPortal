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

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Collections;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

public class GroupsCacheAuthenticationListenerTest {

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
        listener.setParentGroupsCache(parentGroupsCache);
        listener.setChildrenCache(childrenCache);
        listener.userAuthenticated(person);

        // The user's parent groups and those groups' children are purged
        assertNull(parentGroupsCache.get(person.getEntityIdentifier()));
        assertNull(childrenCache.get(group.getUnderlyingEntityIdentifier()));
        // Another user's entries stay
        assertNotNull(parentGroupsCache.get(other.getEntityIdentifier()));
        assertNotNull(childrenCache.get(otherGroup.getUnderlyingEntityIdentifier()));
    }
}
