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
package org.apereo.portal.security.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpSession;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.ISecurityContextFactory;
import org.apereo.portal.security.InitialSecurityContextFactory;
import org.apereo.portal.security.PersonFactory;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The person of a request at a site whose web server signs people in and passes the user name on as
 * {@code REMOTE_USER}, such as Apache httpd with Shibboleth. {@code /Login} starts a new session,
 * asks for the person and authenticates the person's security context. Each test does the same.
 */
public class RemoteUserPersonManagerTest {

    private static final int GUEST_ID = 42;

    private RemoteUserPersonManager personManager;

    @Before
    public void setUp() {
        personManager = personManager(true, new RemoteUserSecurityContextFactory());
    }

    @Test
    public void userOfTheWebServerIsSignedIn() throws Exception {
        final IPerson person = signIn("jdoe", new MockHttpSession());

        assertTrue(person.getSecurityContext().isAuthenticated());
        assertEquals("jdoe", person.getSecurityContext().getPrincipal().getUID());
    }

    @Test
    public void requestWithoutUserIsGuest() throws Exception {
        assertGuest(signIn(null, new MockHttpSession()));
    }

    /** The person stays the same for the whole session. */
    @Test
    public void personStaysTheSameForTheSession() throws Exception {
        final HttpSession session = new MockHttpSession();
        final IPerson person = signIn("jdoe", session);

        assertSame(person, personManager.getPerson(request(null, session)));
        assertTrue(person.getSecurityContext().isAuthenticated());
        assertEquals("jdoe", person.getSecurityContext().getPrincipal().getUID());
    }

    @Test
    public void eachSessionHasItsOwnUser() throws Exception {
        final HttpSession first = new MockHttpSession();
        final HttpSession second = new MockHttpSession();
        signIn("jdoe", first);
        signIn("asmith", second);

        assertUser("jdoe", personManager.getPerson(request(null, first)));
        assertUser("asmith", personManager.getPerson(request(null, second)));
        assertGuest(signIn(null, new MockHttpSession()));
    }

    /** Asking for the person doesn't start a session. */
    @Test
    public void requestWithoutSessionGetsItsUserAndNoSession() throws Exception {
        final MockHttpServletRequest request = request("jdoe", null);
        final IPerson person = personManager.getPerson(request);
        person.getSecurityContext().authenticate();

        assertUser("jdoe", person);
        assertNull(request.getSession(false));
    }

    /** {@code REMOTE_USER} must not sign anybody in at a site that hasn't turned this on. */
    @Test
    public void userOfTheWebServerIsIgnoredWhenTurnedOff() throws Exception {
        personManager = personManager(false, new RemoteUserSecurityContextFactory());

        assertGuest(signIn("jdoe", new MockHttpSession()));
    }

    /** The other ways to sign in stay in the person's chain. */
    @Test
    public void otherSecurityContextsStayInTheChain() throws Exception {
        final ISecurityContext other = new RefusingSecurityContext();
        final ISecurityContextFactory otherFactory = mock(ISecurityContextFactory.class);
        when(otherFactory.isEnabled()).thenReturn(true);
        when(otherFactory.getName()).thenReturn("other");
        when(otherFactory.getSecurityContext()).thenReturn(other);
        personManager = personManager(true, new RemoteUserSecurityContextFactory(), otherFactory);

        final IPerson person = signIn("jdoe", new MockHttpSession());

        assertUser("jdoe", person);
        assertSame(other, person.getSecurityContext().getSubContext("other"));
    }

    private IPerson signIn(String remoteUser, HttpSession session) throws Exception {
        final IPerson person = personManager.getPerson(request(remoteUser, session));
        assertSame(person, session.getAttribute(IPersonManager.PERSON_SESSION_KEY));
        person.getSecurityContext().authenticate();
        return person;
    }

    private static MockHttpServletRequest request(String remoteUser, HttpSession session) {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteUser(remoteUser);
        request.setSession(session);
        return request;
    }

    private static void assertUser(String expected, IPerson person) {
        assertTrue(person.getSecurityContext().isAuthenticated());
        assertEquals(expected, person.getSecurityContext().getPrincipal().getUID());
    }

    private static void assertGuest(IPerson person) {
        assertNotNull(person);
        assertFalse(person.getSecurityContext().isAuthenticated());
        assertNull(person.getSecurityContext().getPrincipal());
        assertEquals("guest", person.getUserName());
        assertEquals(GUEST_ID, person.getID());
    }

    private static RemoteUserPersonManager personManager(
            boolean enabled,
            RemoteUserSecurityContextFactory remoteUser,
            ISecurityContextFactory... others) {
        ReflectionTestUtils.setField(remoteUser, "enabled", enabled);
        final PersonFactory personFactory = new PersonFactory();
        personFactory.setGuestUsernamesProperty("guest");
        personFactory.init();
        final IUserIdentityStore userIdentityStore = mock(IUserIdentityStore.class);
        when(userIdentityStore.getPortalUserId("guest")).thenReturn(GUEST_ID);
        final Set<ISecurityContextFactory> factories = new HashSet<>(Set.of(others));
        factories.add(remoteUser);
        final InitialSecurityContextFactory contexts = new InitialSecurityContextFactory();
        ReflectionTestUtils.setField(contexts, "securityContextFactories", factories);
        contexts.init();

        final RemoteUserPersonManager result = new RemoteUserPersonManager();
        ReflectionTestUtils.setField(result, "remoteUserSecurityContextFactory", remoteUser);
        ReflectionTestUtils.setField(result, "guestUsernameSelectors", List.of());
        ReflectionTestUtils.setField(result, "userIdentityStore", userIdentityStore);
        ReflectionTestUtils.setField(result, "initialSecurityContextFactory", contexts);
        return result;
    }

    /** Signs nobody in. */
    private static class RefusingSecurityContext extends ChainingSecurityContext {
        @Override
        public int getAuthType() {
            return 0;
        }
    }
}
