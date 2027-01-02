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
package org.apereo.portal.services;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.sf.ehcache.Cache;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.events.IPortalAuthEventFactory;
import org.apereo.portal.groups.ParentGroupsCacheGuard;
import org.apereo.portal.properties.PropertiesManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPrincipal;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.ThreadNamingRequestFilter;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.junit.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.annotation.Order;

/** What a sign-in clears, and in which order. */
public class AuthenticationTest {

    private static final EntityIdentifier AMY = new EntityIdentifier("amy", IPerson.class);

    /** Static, because the listeners are beans. */
    private static final List<String> events = new ArrayList<>();

    @Order(2)
    static class Second implements IAuthenticationListener {
        @Override
        public void userAuthenticated(IPerson user) {
            events.add("second");
        }
    }

    @Order(1)
    static class First implements IAuthenticationListener {
        @Override
        public void userAuthenticated(IPerson user) {
            events.add("first");
        }
    }

    @Test
    public void aSignInClearsWhatTheGroupsAreMadeOfFirst() throws Exception {
        events.clear();
        final UsernameTaggedCacheEntryPurger purger = mock(UsernameTaggedCacheEntryPurger.class);
        try (MockedStatic<GroupService> groups = statically(GroupService.class);
                MockedStatic<PropertiesManager> properties = statically(PropertiesManager.class);
                ParentGroupsCacheGuard.Read older = ParentGroupsCacheGuard.read(AMY);
                AnnotationConfigApplicationContext context =
                        new AnnotationConfigApplicationContext()) {
            doAnswer(
                            invocation -> {
                                events.add(
                                        Thread.holdsLock(ParentGroupsCacheGuard.class)
                                                ? "purge in one step with the mark"
                                                : "purge");
                                older.store(() -> events.add("an answer is stored"));
                                return null;
                            })
                    .when(purger)
                    .purgeTaggedCacheEntries("amy");
            context.getBeanFactory().registerSingleton("purger", purger);
            context.getBeanFactory()
                    .registerSingleton(
                            "org.apereo.portal.groups.GroupMemberImpl.parentGroups",
                            mock(Cache.class, withSettings().mockMaker(MockMakers.INLINE)));
            context.getBeanFactory()
                    .registerSingleton("threads", mock(ThreadNamingRequestFilter.class));
            context.getBeanFactory().registerSingleton("ids", mock(IUserIdentityStore.class));
            context.getBeanFactory()
                    .registerSingleton("eventFactory", mock(IPortalAuthEventFactory.class));
            context.getBeanFactory()
                    .registerSingleton("personAttributeDao", mock(IPersonAttributeDao.class));
            context.register(
                    Second.class,
                    First.class,
                    AttributesCacheAuthenticationListener.class,
                    Authentication.class);
            context.refresh();

            context.getBean(Authentication.class)
                    .authenticate(null, Collections.emptyMap(), Collections.emptyMap(), amy());
        }

        assertEquals(
                Arrays.asList(
                        "purge in one step with the mark",
                        "first",
                        "second",
                        "purge in one step with the mark"),
                events);
    }

    private static <T> MockedStatic<T> statically(Class<T> type) {
        return mockStatic(type, withSettings().mockMaker(MockMakers.INLINE));
    }

    private static IPerson amy() {
        final IPrincipal principal = mock(IPrincipal.class);
        when(principal.getUID()).thenReturn("amy");
        final ISecurityContext security = mock(ISecurityContext.class);
        when(security.isAuthenticated()).thenReturn(true);
        when(security.getPrincipal()).thenReturn(principal);
        when(security.getSubContextNames()).thenReturn(Collections.emptyEnumeration());
        final IPerson amy = mock(IPerson.class);
        when(amy.getSecurityContext()).thenReturn(security);
        when(amy.getEntityIdentifier()).thenReturn(AMY);
        when(amy.getFullName()).thenReturn("Amy");
        return amy;
    }
}
