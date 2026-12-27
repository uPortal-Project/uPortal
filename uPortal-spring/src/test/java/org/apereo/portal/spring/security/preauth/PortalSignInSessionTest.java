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
package org.apereo.portal.spring.security.preauth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.PortalSecurityException;
import org.apereo.portal.security.mvc.LoginController;
import org.apereo.portal.security.oauth.IdTokenFactory;
import org.apereo.portal.security.oauth.SignIns;
import org.apereo.portal.services.Authentication;
import org.apereo.portal.url.ReplacedSessionIds;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * What a sign-in at /Login does to the browser's session. The filter's other tests mock one session
 * object for every {@code getSession} call, so they can't see which session the person ends up in.
 * Here the sessions are real mock sessions, and the person lives in the session, as {@code
 * BasePersonManager} keeps it.
 *
 * <p>The Jakarta step moves this filter to Spring Security 6, which changes how sessions and
 * security contexts are handled at sign-in. These tests hold what uPortal does today: a sign-in
 * never keeps the session it arrived with (session fixation), and a failed sign-in leaves the error
 * flag, and no signed-in person, in the session the browser uses next.
 */
public class PortalSignInSessionTest {

    private static final String USER = "student";
    private static final String PASSWORD = "secret";

    private final PortalPreAuthenticatedProcessingFilter filter =
            new PortalPreAuthenticatedProcessingFilter();
    private final SessionPersonManager personManager = new SessionPersonManager();
    private final StubAuthentication authentication = new StubAuthentication(personManager);

    @Before
    public void setUp() {
        filter.setPersonManager(personManager);
        filter.setAuthenticationService(authentication);
        filter.setApplicationEventPublisher(mock(ApplicationEventPublisher.class));
        filter.setIdentitySwapperManager(
                mock(org.apereo.portal.security.IdentitySwapperManager.class));
        filter.setIdTokenFactory(mock(IdTokenFactory.class));
        filter.setAuthenticationManager(mock(AuthenticationManager.class));
        filter.setSecurityContextFactories(Collections.emptySet());
        filter.setClearSecurityContextPriorToPortalAuthentication(true);
        filter.setReplacedSessionIds(new ReplacedSessionIds());
        filter.setSignIns(mock(SignIns.class));
        filter.afterPropertiesSet();
    }

    @After
    public void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void aSignInDoesNotKeepTheSessionItArrivedWith() throws Exception {
        final MockHttpSession guestSession = new MockHttpSession();
        final IPerson guest = personManager.guestIn(guestSession);

        final MockHttpServletRequest request = signIn(guestSession, PASSWORD);

        assertTrue("The session the sign-in arrived with is still valid", guestSession.isInvalid());
        final HttpSession session = request.getSession(false);
        assertNotNull("No session after the sign-in", session);
        assertNotSame(guestSession, session);
        final IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        assertNotNull("No person in the new session", person);
        assertNotSame("The guest of the old session was signed in", guest, person);
        assertTrue(person.getSecurityContext().isAuthenticated());
        assertEquals(USER, person.getName());
        assertNull(session.getAttribute(LoginController.AUTH_ERROR_KEY));
    }

    /** As after a logout: the browser still sends the cookie of the session that ended. */
    @Test
    public void aSignInWithTheCookieOfAnEndedSessionGetsANewSession() throws Exception {
        final MockHttpSession ended = new MockHttpSession();
        ended.invalidate();

        final MockHttpServletRequest request = signIn(ended, PASSWORD);

        final HttpSession session = request.getSession(false);
        assertNotNull("No session after the sign-in", session);
        assertNotSame(ended, session);
        final IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        assertNotNull("No person in the new session", person);
        assertTrue(person.getSecurityContext().isAuthenticated());
    }

    /**
     * A sign-in that fails with an exception after a security context accepted the credentials (in
     * the steps that follow, such as loading attributes) must not leave a signed-in person behind.
     */
    @Test
    public void aSignInThatFailsLeavesTheErrorAndNoSignedInPerson() throws Exception {
        final MockHttpSession guestSession = new MockHttpSession();
        personManager.guestIn(guestSession);
        authentication.failAfterAccepting.set(true);

        final MockHttpServletRequest request = signIn(guestSession, PASSWORD);

        assertTrue("The session the sign-in arrived with is still valid", guestSession.isInvalid());
        final HttpSession session = request.getSession(false);
        assertNotNull("No session after the failed sign-in", session);
        assertEquals(Boolean.TRUE, session.getAttribute(LoginController.AUTH_ERROR_KEY));
        final IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        assertTrue(
                "A signed-in person is in the session of a failed sign-in",
                person == null || !person.getSecurityContext().isAuthenticated());
    }

    @Test
    public void aWrongPasswordLeavesAGuestInANewSession() throws Exception {
        final MockHttpSession guestSession = new MockHttpSession();
        personManager.guestIn(guestSession);

        final MockHttpServletRequest request = signIn(guestSession, "wrong");

        assertTrue("The session the sign-in arrived with is still valid", guestSession.isInvalid());
        final HttpSession session = request.getSession(false);
        assertNotNull(session);
        final IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        assertNotNull(person);
        assertFalse(person.getSecurityContext().isAuthenticated());
    }

    private MockHttpServletRequest signIn(MockHttpSession session, String password)
            throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/uPortal/Login");
        request.setServletPath("/Login");
        request.setSession(session);
        request.setRequestedSessionId(session.getId());
        request.setRequestedSessionIdValid(!session.isInvalid());
        request.addParameter("userName", USER);
        request.addParameter("password", password);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return request;
    }

    /** Keeps the person in the session, and makes a guest for a session without one. */
    private static final class SessionPersonManager implements IPersonManager {
        private final Map<IPerson, Runnable> signIns = new IdentityHashMap<>();

        /** What a security context does when it accepts the credentials. */
        void signIn(IPerson person) {
            signIns.get(person).run();
        }

        IPerson guestIn(HttpSession session) {
            final IPerson guest = newPerson("guest");
            session.setAttribute(PERSON_SESSION_KEY, guest);
            return guest;
        }

        @Override
        public IPerson getPerson(HttpServletRequest request) {
            final HttpSession session = request.getSession(false);
            if (session == null) {
                return newPerson("guest");
            }
            IPerson person = (IPerson) session.getAttribute(PERSON_SESSION_KEY);
            if (person == null) {
                person = guestIn(session);
            }
            return person;
        }

        private IPerson newPerson(String name) {
            final AtomicBoolean authenticated = new AtomicBoolean();
            final String[] userName = {name};
            final ISecurityContext context = mock(ISecurityContext.class);
            when(context.isAuthenticated()).thenAnswer(invocation -> authenticated.get());
            final IPerson person = mock(IPerson.class);
            when(person.getSecurityContext()).thenReturn(context);
            when(person.getName()).thenAnswer(invocation -> userName[0]);
            when(person.isGuest()).thenAnswer(invocation -> !authenticated.get());
            signIns.put(
                    person,
                    () -> {
                        authenticated.set(true);
                        userName[0] = USER;
                    });
            return person;
        }
    }

    /** Accepts the password {@link #PASSWORD} for {@link #USER}. */
    private static final class StubAuthentication extends Authentication {
        final AtomicBoolean failAfterAccepting = new AtomicBoolean();
        private final SessionPersonManager personManager;

        StubAuthentication(SessionPersonManager personManager) {
            this.personManager = personManager;
        }

        @Override
        public void authenticate(
                HttpServletRequest request,
                Map<String, String> principals,
                Map<String, String> credentials,
                IPerson person)
                throws PortalSecurityException {
            if (USER.equals(request.getParameter("userName"))
                    && PASSWORD.equals(request.getParameter("password"))) {
                personManager.signIn(person);
                if (failAfterAccepting.get()) {
                    throw new PortalSecurityException("Loading the attributes failed");
                }
            }
        }
    }
}
