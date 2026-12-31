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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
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
                AnnotationConfigApplicationContext context =
                        new AnnotationConfigApplicationContext()) {
            doAnswer(
                            invocation -> {
                                events.add("purge");
                                assertTrue(
                                        ParentGroupsCacheGuard.inStep(),
                                        "in one step with the count");
                                return null;
                            })
                    .when(purger)
                    .purgeTaggedCacheEntries("amy");
            context.getBeanFactory().registerSingleton("purger", purger);
            context.getBeanFactory()
                    .registerSingleton("cacheManager", new ConcurrentMapCacheManager());
            context.getBeanFactory()
                    .registerSingleton("threads", mock(ThreadNamingRequestFilter.class));
            context.getBeanFactory().registerSingleton("ids", mock(IUserIdentityStore.class));
            context.getBeanFactory()
                    .registerSingleton("eventFactory", mock(IPortalAuthEventFactory.class));
            context.getBeanFactory()
                    .registerSingleton("signInAttributes", mock(SignInAttributes.class));
            context.register(Second.class, First.class, Authentication.class);
            context.refresh();

            context.getBean(Authentication.class)
                    .authenticate(null, Collections.emptyMap(), Collections.emptyMap(), amy());
        }

        assertEquals(Arrays.asList("first", "second", "purge"), events);
    }

    private static <T> MockedStatic<T> statically(Class<T> type) {
        return mockStatic(type);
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
