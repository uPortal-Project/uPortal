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
package org.apereo.portal.security.oauth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.mvc.LogoutController;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.services.PersonService;
import org.apereo.portal.soffit.service.JwtEncryptor;
import org.apereo.portal.soffit.service.JwtSignatureAlgorithmFactory;
import org.apereo.portal.spring.security.preauth.PortalPreAuthenticatedProcessingFilter;
import org.apereo.portal.url.IAuthUrlCustomizer;
import org.apereo.portal.url.PortalRequestUtilsImpl;
import org.apereo.portal.url.ReplacedSessionIds;
import org.apereo.portal.url.UrlAuthCustomizerRegistry;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** An ID token ends with its session, on two servers with the portal's cache regions. */
public class TokenAfterSignOutTest {

    private static final String STUDENT = "student";

    private final TwoLinkedServers servers = new TwoLinkedServers();
    private final Server a = new Server(servers.a());
    private final Server b = new Server(servers.b());
    private final MockHttpSession session = new MockHttpSession();

    /** The parts of a portal that issue and check tokens. */
    private static final class Server {
        final SignIns signIns;
        final IdTokenFactory idTokens = new IdTokenFactory();

        Server(CacheManager cacheManager) {
            signIns = new SignIns(cacheManager, new PortalRequestUtilsImpl());
            final JwtSignatureAlgorithmFactory algorithms = new JwtSignatureAlgorithmFactory();
            ReflectionTestUtils.setField(
                    algorithms,
                    "algorithmStr",
                    JwtSignatureAlgorithmFactory.SIGNATURE_ALGORITHM_DEFAULT);
            algorithms.init();
            final JwtEncryptor encryptor = mock(JwtEncryptor.class);
            when(encryptor.decryptIfInvalidFormat(anyString())).thenAnswer(c -> c.getArgument(0));
            ReflectionTestUtils.setField(
                    idTokens, "signatureKey", Base64.getEncoder().encodeToString(new byte[64]));
            ReflectionTestUtils.setField(idTokens, "algorithmFactory", algorithms);
            ReflectionTestUtils.setField(idTokens, "jwtEncryptor", encryptor);
            final IAuthUrlCustomizer issuer = mock(IAuthUrlCustomizer.class);
            when(issuer.customizeUrl(any(), anyString())).thenAnswer(c -> c.getArgument(1));
            ReflectionTestUtils.setField(idTokens, "issuer", "/uPortal");
            ReflectionTestUtils.setField(idTokens, "issuerUrlCustomizer", issuer);
            final IPersonAttributeDao attributes = mock(IPersonAttributeDao.class);
            when(attributes.getPerson(anyString(), any()))
                    .thenReturn(mock(IPersonAttributes.class));
            ReflectionTestUtils.setField(idTokens, "personAttributeDao", attributes);
            ReflectionTestUtils.setField(idTokens, "signIns", signIns);
            ReflectionTestUtils.setField(idTokens, "timeoutSeconds", 300L);
            ReflectionTestUtils.setField(idTokens, "groupsWhitelistProperty", "");
            ReflectionTestUtils.setField(idTokens, "customClaimsProperty", "");
            idTokens.init();
        }

        /** An ID token, as /api/v5-1/userinfo gives to the page of a user. */
        String idToken(HttpServletRequest request) {
            try (MockedStatic<GroupService> groups = mockStatic(GroupService.class)) {
                return idTokens.createUserInfo(request, STUDENT);
            }
        }

        boolean accepts(String token) {
            return idTokens.parseBearerToken(token) != null;
        }
    }

    private static HttpServletRequest current() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private HttpServletRequest requestInTheSession() {
        final HttpServletRequest request = current();
        a.signIns.setCurrent(request, session, STUDENT);
        return request;
    }

    @Before
    public void requestOfNobody() {
        current();
    }

    @After
    public void close() {
        RequestContextHolder.resetRequestAttributes();
        servers.close();
    }

    @Test
    public void aSignOutEndsTheTokensOfTheSessionOnAllServers() {
        final HttpServletRequest request = requestInTheSession();
        final String idToken = a.idToken(request);
        for (Server server : new Server[] {a, b}) {
            assertTrue(server.accepts(idToken));
        }

        a.signIns.end(session);
        servers.deliver();

        for (Server server : new Server[] {a, b}) {
            assertFalse(server.accepts(idToken));
        }
    }

    /** With sessions in Redis, each request has a copy of the session. */
    @Test
    public void requestsWithACopyOfTheSessionShareItsSignIn() {
        a.signIns.start(session);
        final List<String> tokens = new ArrayList<>();
        for (Server server : new Server[] {a, b}) {
            final MockHttpSession copy = new MockHttpSession();
            for (String name : Collections.list(session.getAttributeNames())) {
                copy.setAttribute(name, session.getAttribute(name));
            }
            final HttpServletRequest request = current();
            server.signIns.setCurrent(request, copy, STUDENT);
            tokens.add(server.idToken(request));
        }

        a.signIns.end(session);
        servers.deliver();

        for (String token : tokens) {
            assertFalse(a.accepts(token));
            assertFalse(b.accepts(token));
        }
    }

    @Test
    public void aTimeoutEndsTheTokensToo() {
        final String token = a.idToken(requestInTheSession());
        a.signIns.onApplicationEvent(new HttpSessionDestroyedEvent(session));
        assertFalse(a.accepts(token));
    }

    @Test
    public void anotherSessionOfTheUserKeepsItsTokens() {
        final MockHttpSession other = new MockHttpSession();
        final HttpServletRequest request = current();
        a.signIns.setCurrent(request, other, STUDENT);
        final String token = a.idToken(request);
        requestInTheSession();
        a.signIns.end(session);
        assertTrue(a.accepts(token));
    }

    @Test
    public void aTokenThatIsIssuedDuringTheSignOutBelongsToTheSession() {
        final HttpServletRequest request = requestInTheSession();
        a.signIns.end(session);
        session.invalidate();
        assertFalse(a.accepts(a.idToken(request)));
    }

    /** A token that a page gets with its token instead of the session cookie. */
    @Test
    public void aTokenFromATokenBelongsToTheSameSession() {
        final String first = a.idToken(requestInTheSession());
        final Claims claims = b.idTokens.parseBearerToken(first).getPayload();
        final String signIn = b.idTokens.getSignInId(claims);
        assertNotNull(signIn);
        final HttpServletRequest request = current();
        b.signIns.setCurrent(request, signIn, STUDENT);
        final String second = b.idToken(request);
        assertTrue(a.accepts(second));

        a.signIns.end(session);
        servers.deliver();
        assertFalse(b.accepts(second));
    }

    /** As the token endpoint makes it for an account of a client, not for the request's user. */
    @Test
    public void aTokenOfAClientBelongsToNoSession() {
        final HttpServletRequest request = current();
        a.signIns.setCurrent(request, session, "somebody else");
        final String token = a.idToken(request);
        assertNull(a.idTokens.getSignInId(a.idTokens.parseBearerToken(token).getPayload()));
        a.signIns.end(session);
        assertTrue(a.accepts(token));
    }

    @Test
    public void theTokenHasAnIdOfItsOwn() {
        final String token = a.idToken(requestInTheSession());
        final String id = a.idTokens.parseBearerToken(token).getPayload().get("sid", String.class);
        assertNotEquals(session.getId(), id);
        assertEquals(36, id.length());
    }

    @Test
    public void theClaimIsAnIdOnlyIfItIsAText() {
        assertNull(a.idTokens.getSignInId(Jwts.claims().add("sid", 1).build()));
        assertNull(a.idTokens.getSignInId(Jwts.claims().build()));
    }

    @Test
    public void theSignOutPageEndsTheSignIn() throws Exception {
        final String token = a.idToken(requestInTheSession());
        final LogoutController controller = new LogoutController();
        controller.setSignIns(a.signIns);
        controller.setPersonManager(mock(IPersonManager.class));
        controller.setIdentitySwapperManager(mock(IdentitySwapperManager.class));
        final UrlAuthCustomizerRegistry urls = mock(UrlAuthCustomizerRegistry.class);
        when(urls.customizeUrl(any(), anyString())).thenReturn("/uPortal/");
        controller.setUrlCustomizer(urls);
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/uPortal/Logout");
        request.setSession(session);

        controller.doLogout(request, new MockHttpServletResponse());

        assertTrue(session.isInvalid());
        assertFalse(a.accepts(token));
    }

    /** The security filter of a server, with stand-ins for all but the tokens and the sign-ins. */
    private static PortalPreAuthenticatedProcessingFilter filter(Server server) {
        final PersonFactory personFactory = new PersonFactory();
        personFactory.setGuestUsernamesProperty("guest");
        personFactory.init();
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any()))
                .thenAnswer(
                        call -> {
                            final HttpSession session =
                                    ((HttpServletRequest) call.getArgument(0)).getSession(false);
                            return session == null
                                    ? person("guest")
                                    : session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
                        });
        final PersonService personService = mock(PersonService.class);
        when(personService.getPerson(anyString())).thenAnswer(call -> person(call.getArgument(0)));
        final PortalPreAuthenticatedProcessingFilter filter =
                new PortalPreAuthenticatedProcessingFilter();
        filter.setAuthenticationManager(authentication -> authentication);
        filter.setPersonManager(personManager);
        filter.setPersonService(personService);
        filter.setIdentitySwapperManager(mock(IdentitySwapperManager.class));
        filter.setIdTokenFactory(server.idTokens);
        filter.setSignIns(server.signIns);
        filter.setReplacedSessionIds(new ReplacedSessionIds());
        filter.setApplicationEventPublisher(mock(ApplicationEventPublisher.class));
        filter.afterPropertiesSet();
        return filter;
    }

    private static IPerson person(String username) {
        final IPerson person = mock(IPerson.class);
        when(person.getName()).thenReturn(username);
        when(person.isGuest()).thenReturn("guest".equals(username));
        when(person.getSecurityContext()).thenReturn(mock(ISecurityContext.class));
        return person;
    }

    /**
     * Asks for an ID token through the security filter of a server.
     *
     * @return null if the request has no signed-in user
     */
    private static String askForIdToken(Server server, HttpSession session, String bearerToken)
            throws Exception {
        final MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/uPortal/api/v5-1/userinfo");
        request.setServletPath("/api");
        request.setSession(session);
        if (bearerToken != null) {
            request.addHeader("Authorization", "Bearer " + bearerToken);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        final AtomicReference<String> result = new AtomicReference<>();
        filter(server)
                .doFilter(
                        request,
                        new MockHttpServletResponse(),
                        (servletRequest, response) -> {
                            if (SecurityContextHolder.getContext().getAuthentication() != null) {
                                result.set(server.idToken((HttpServletRequest) servletRequest));
                            }
                        });
        SecurityContextHolder.clearContext();
        return result.get();
    }

    /** With the token of a page, and with one that a script of this page got with it. */
    @Test
    public void aRequestAfterTheSignOutHasNoUser() throws Exception {
        session.setAttribute(IPersonManager.PERSON_SESSION_KEY, person(STUDENT));
        final String ofThePage = askForIdToken(a, session, null);
        assertNotNull(ofThePage);
        final String ofTheScript = askForIdToken(b, null, ofThePage);
        assertNotNull(ofTheScript);

        a.signIns.end(session);
        session.invalidate();
        servers.deliver();

        for (Server server : new Server[] {a, b}) {
            for (String token : new String[] {ofThePage, ofTheScript}) {
                assertNull(askForIdToken(server, session, token));
                assertNull(askForIdToken(server, null, token));
            }
        }
    }
}
