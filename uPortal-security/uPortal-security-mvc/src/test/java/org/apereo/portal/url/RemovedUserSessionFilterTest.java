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
package org.apereo.portal.url;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.apereo.portal.UserRemovedEvent;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

public class RemovedUserSessionFilterTest {

    private final RemovedUserSessionFilter filter = new RemovedUserSessionFilter();

    private final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);

    @BeforeEach
    public void setUp() {
        filter.setIdentitySwapperManager(swapper);
        filter.setCacheManager(new ConcurrentMapCacheManager());
        filter.onUserRemoved(new UserRemovedEvent(this, "leaver", 7, List.of()));
    }

    /** Sends a request in the session. It must reach the portal in any case. */
    private void send(MockHttpSession session) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        final MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest());
    }

    private static MockHttpSession sessionOf(int userId) {
        final IPerson person = new PersonImpl();
        person.setUserName("leaver");
        person.setID(userId);
        final MockHttpSession session = new MockHttpSession();
        session.setAttribute(IPersonManager.PERSON_SESSION_KEY, person);
        return session;
    }

    @Test
    public void endsEverySessionOfARemovedUser() throws Exception {
        for (final MockHttpSession session : List.of(sessionOf(7), sessionOf(7))) {
            send(session);
            assertTrue(session.isInvalid());
        }
    }

    @Test
    public void keepsTheSessionOfANewUserWithTheSameName() throws Exception {
        final MockHttpSession session = sessionOf(8);
        send(session);
        assertEquals(false, session.isInvalid());
    }

    @Test
    public void endsASessionInWhichTheRemovedUserActsAsSomeoneElse() throws Exception {
        final MockHttpSession session = sessionOf(8);
        when(swapper.getOriginalUserId(session)).thenReturn(7);

        send(session);

        assertTrue(session.isInvalid());
    }

    /** Of two parallel requests, the second finds a session that the first has ended. */
    @Test
    public void goesOnWhenAnotherRequestHasEndedTheSession() throws Exception {
        final MockHttpSession session = sessionOf(7);
        session.invalidate();
        final HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getSession(false)).thenReturn(session);
        final MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest());
    }

    @Test
    public void keepsASessionWithoutAPerson() throws Exception {
        final MockHttpSession session = new MockHttpSession();
        send(session);
        assertEquals(false, session.isInvalid());
    }

    /** A local account whose owner never signed in has no id, and no session. */
    @Test
    public void ignoresAUserWithoutAnId() {
        filter.onUserRemoved(new UserRemovedEvent(this, "new", null, List.of()));
    }
}
