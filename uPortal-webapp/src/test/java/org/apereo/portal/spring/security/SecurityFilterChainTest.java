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
package org.apereo.portal.spring.security;

import static java.util.stream.Collectors.toList;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.MappingMatch;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSession;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.ISecurityContextFactory;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.IdentitySwapperManagerImpl;
import org.apereo.portal.security.csrf.PortalCsrfSecurityRequestMatcher;
import org.apereo.portal.security.oauth.IdTokenFactory;
import org.apereo.portal.services.PersonService;
import org.apereo.portal.spring.security.preauth.PortalPreAuthenticatedUserDetailsService;
import org.apereo.portal.url.ReplacedSessionIds;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.mock.web.MockHttpServletMapping;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.web.HttpRequestHandler;

/**
 * Requests through the Spring Security filter chain that {@code securityContext.xml} sets up, with
 * the portal's own filter in it and stand-ins for the services that the filter calls.
 */
public class SecurityFilterChainTest {

    private static final String ADMIN = "admin";
    private static final String STUDENT = "student";
    private static final String TOKEN = "a.bearer.token";
    private static final String CSRF_TOKEN_KEY =
            HttpSessionCsrfTokenRepository.class.getName() + ".CSRF_TOKEN";

    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private final IPersonManager personManager = mock(IPersonManager.class);
    private final IdTokenFactory idTokenFactory = mock(IdTokenFactory.class);
    private final PersonService personService = mock(PersonService.class);
    private final IdentitySwapperManager swapper = new IdentitySwapperManagerImpl();
    private GenericXmlApplicationContext context;
    private Filter chain;

    /** What the request after the chain saw. */
    private final AtomicReference<Authentication> seen = new AtomicReference<>();

    @Before
    public void createChain() {
        when(personManager.getPerson(any())).thenAnswer(call -> personOf(call.getArgument(0)));
        context = new GenericXmlApplicationContext();
        // As singletons, because Spring would inject the real dependencies into a mock it creates
        singleton(personManager);
        singleton(idTokenFactory);
        singleton(personService);
        context.registerBean(IdentitySwapperManager.class, () -> swapper);
        final IAuthorizationPrincipal allowed = mock(IAuthorizationPrincipal.class);
        when(allowed.hasPermission(any(), any(), any())).thenReturn(true);
        final IAuthorizationService authorization = mock(IAuthorizationService.class);
        when(authorization.newPrincipal(any(), any())).thenReturn(allowed);
        singleton(authorization);
        context.registerBean(ReplacedSessionIds.class, () -> new ReplacedSessionIds());
        singleton(new SignInByParameter());
        singleton(mock(ISecurityContextFactory.class));
        context.registerBean(
                "portalCsrfSecurityRequestMatcher", PortalCsrfSecurityRequestMatcher.class);
        context.registerBean(
                "portalPreAuthenticatedUserDetailsService",
                PortalPreAuthenticatedUserDetailsService.class);
        context.registerBean(
                PropertySourcesPlaceholderConfigurer.class,
                () -> {
                    final PropertySourcesPlaceholderConfigurer placeholders =
                            new PropertySourcesPlaceholderConfigurer();
                    placeholders.setIgnoreUnresolvablePlaceholders(true);
                    return placeholders;
                });
        // Leave out the CAS, CORS and encryption beans of the same file
        context.registerBean(
                "lazyBeans",
                BeanFactoryPostProcessor.class,
                () ->
                        factory -> {
                            for (final String name : factory.getBeanDefinitionNames()) {
                                factory.getBeanDefinition(name).setLazyInit(true);
                            }
                        });
        context.load("classpath:/properties/contexts/securityContext.xml");
        org.springframework.context.annotation.AnnotationConfigUtils
                .registerAnnotationConfigProcessors(context);
        context.refresh();
        chain = context.getBean("springSecurityFilterChain", Filter.class);
    }

    private void singleton(Object mock) {
        context.getBeanFactory().registerSingleton(mock.getClass().getName(), mock);
    }

    @After
    public void closeContext() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    public void theFirstRequestAfterASignInKeepsTheSessionId() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String id = session.getId();

        final MockHttpServletRequest page = get("/f/welcome/normal/render.uP", session);
        send(page);

        assertEquals(STUDENT, seen.get().getName());
        assertEquals(id, page.getSession(false).getId());
    }

    @Test
    public void aBearerTokenThatSignsAUserInToASessionChangesTheSessionId() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), null);
        final String id = session.getId();
        final MockHttpServletRequest call = get("/api/v5-1/userinfo", session);
        signInByBearerToken(STUDENT);

        send(call);

        assertEquals(STUDENT, seen.get().getName());
        assertNotEquals(id, call.getSession(false).getId());
    }

    @Test
    public void aBearerTokenForTheFirstUserOfASessionChangesTheCsrfToken() throws Exception {
        final MockHttpServletRequest page = get("/f/welcome/normal/render.uP", null);
        final AtomicReference<String> token = new AtomicReference<>();
        send(
                page,
                (request, response) ->
                        token.set(((CsrfToken) request.getAttribute("_csrf")).getToken()));
        final HttpSession session = page.getSession(false);
        assertEquals(200, post(session, token.get()));
        session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        signInByBearerToken(STUDENT);

        final String next = tokenOnAPageOf(session);

        when(idTokenFactory.getBearerToken(any())).thenReturn(null);
        assertEquals(403, post(session, token.get()));
        assertEquals(200, post(session, next));
    }

    @Test
    public void theSignedInUserIsInTheSessionBeforeTheResponseIsWritten() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);

        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) -> assertEquals(STUDENT, savedIn(session).getName()));

        assertSame(savedIn(session), seenBy(get("/api/session.json", session)));
    }

    /** Nothing but the code that authenticates a user writes to the session. */
    @Test
    public void aContextChangedByAPortletIsNotSaved() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);

        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) -> {
                    SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
                    ((HttpServletResponse) response).sendRedirect("/uPortal/");
                });

        assertEquals(STUDENT, savedIn(session).getName());
    }

    /** The swapped session keeps the administrator's authentication, and the return restores it. */
    @Test
    public void aReturnFromASwappedIdentityRestoresTheOriginalAuthentication() throws Exception {
        final HttpSession adminSession = signIn(new MockHttpSession(), ADMIN);
        final Authentication admin = seenBy(get("/f/welcome/normal/render.uP", adminSession));
        targetOfSwap(adminSession, STUDENT);

        final HttpSession swapped = signIn(adminSession, null);
        assertEquals(STUDENT, seenBy(get("/f/welcome/normal/render.uP", swapped)).getName());
        assertSame(admin, swapper.getOriginalAuthentication(swapped));

        send(get("/Logout", swapped));
        assertNull("The swapped identity is still in the session", savedIn(swapped));
        final HttpSession restored = signIn(swapped, null);

        assertSame(admin, savedIn(restored));
        assertSame(admin, seenBy(get("/f/welcome/normal/render.uP", restored)));
    }

    @Test
    public void aRequestThatNeedsNoCsrfTokenDoesNotReadItFromTheSession() throws Exception {
        final AtomicInteger reads = new AtomicInteger();

        send(get("/api/session.json", sessionThatCounts(reads, CSRF_TOKEN_KEY)));

        assertEquals("reads of the token", 0, reads.get());
    }

    @Test
    public void theSecurityHeadersKeepTheirValues() throws Exception {
        final MockHttpServletResponse response = send(get("/index.jsp", null));

        assertEquals("1; mode=block", response.getHeader("X-XSS-Protection"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", response.getHeader("X-Frame-Options"));
        assertEquals(
                "no-cache, no-store, max-age=0, must-revalidate",
                response.getHeader("Cache-Control"));
    }

    /** Tomcat finds the servlet of /%61pi/groups, but Spring can't tell the servlet's part. */
    @Test
    public void anAddressWithAnEncodedLetterInTheServletsPartIsABadRequest() throws Exception {
        for (final String servlet : List.of("/f", "/p", "/admin", "/s", "/api")) {
            final String encoded = String.format("/%%%02X", (int) servlet.charAt(1));
            final String rest = servlet.substring(2);

            assertEquals(400, statusOf(servlet, encoded + rest + "/groups"));
            assertEquals(200, statusOf(servlet, servlet + "/%67roups"));
            assertEquals(200, statusOf(servlet, servlet + "/groups"));
        }
    }

    /** Spring doesn't look for the servlet's part when all of the address leads to the servlet. */
    @Test
    public void anEncodedLetterInAnAddressWithoutAServletsPartIsAccepted() throws Exception {
        final MockHttpServletRequest request = get("/Login", null);
        request.setRequestURI("/uPortal/%4Cogin");
        request.setHttpServletMapping(
                new MockHttpServletMapping("Login", "/Login", "Login", MappingMatch.EXACT));

        assertEquals(200, send(request).getStatus());
    }

    private int statusOf(String servlet, String address) throws Exception {
        final MockHttpServletRequest request = get(servlet, null);
        request.setRequestURI("/uPortal" + address);
        request.setPathInfo("/groups");
        request.setHttpServletMapping(
                new MockHttpServletMapping("groups", servlet + "/*", "servlet", MappingMatch.PATH));
        return send(request).getStatus();
    }

    /** In place of FilterSecurityInterceptor, which Spring Security 7 removes. */
    @Test
    public void authorizationFilterLetsEveryRequestThrough() throws Exception {
        final List<Class<?>> filters =
                ((FilterChainProxy) chain)
                        .getFilters("/").stream().map(Object::getClass).collect(toList());
        assertTrue(filters.toString(), filters.contains(AuthorizationFilter.class));
        assertFalse(
                filters.toString(),
                filters.stream()
                        .anyMatch(f -> f.getSimpleName().equals("FilterSecurityInterceptor")));

        assertEquals("without a session", 200, send(get("/index.jsp", null)).getStatus());
        for (final DispatcherType type : DispatcherType.values()) {
            final MockHttpServletRequest request = get("/f/welcome/normal/render.uP", null);
            request.setDispatcherType(type);
            assertEquals(type.name(), 200, send(request).getStatus());
        }
    }

    /** The portal's own permissions decide, so the one rule is for every address. */
    @Test
    public void aGuestGetsThroughAtEveryAddress() throws Exception {
        for (final MockHttpServletRequest request : addresses("GET")) {
            assertEquals(request.getRequestURI(), 200, send(request).getStatus());
        }
    }

    /** A request that needs a sign-in is repeated afterwards, if it only reads. */
    @Test
    public void onlyAGetRequestIsKeptForTheTimeAfterASignIn() throws Exception {
        for (final String method : List.of("GET", "HEAD", "POST")) {
            for (final MockHttpServletRequest request : addresses(method)) {
                final String name = method + " " + request.getRequestURI();
                if ("POST".equals(method)) {
                    final HttpSession session = signIn(new MockHttpSession(), null);
                    request.setSession(session);
                    request.addHeader("X-CSRF-TOKEN", tokenOnAPageOf(session));
                }
                final MockHttpServletResponse response =
                        send(
                                request,
                                (servletRequest, servletResponse) -> {
                                    throw new InsufficientAuthenticationException("no sign-in");
                                });

                assertEquals(name, 302, response.getStatus());
                final SavedRequest kept =
                        request.getSession(false) == null
                                ? null
                                : (SavedRequest)
                                        request.getSession(false)
                                                .getAttribute("SPRING_SECURITY_SAVED_REQUEST");
                if ("GET".equals(method)) {
                    assertNotNull(name, kept);
                    assertEquals(
                            "http://localhost" + request.getRequestURI() + "?a=b%0Ac&continue",
                            kept.getRedirectUrl());
                } else {
                    assertNull(name, kept);
                }
            }
        }
    }

    @Test
    public void theRedirectToTheSignInHasNoHostInItsAddress() throws Exception {
        final MockHttpServletResponse response =
                send(
                        get("/api/groups", null),
                        (request, servletResponse) -> {
                            throw new InsufficientAuthenticationException("no sign-in");
                        });

        assertEquals("/uPortal/login", response.getRedirectedUrl());
    }

    /** Requests as Tomcat makes them, for the kinds of address that the portal has. */
    private static List<MockHttpServletRequest> addresses(String method) {
        final List<MockHttpServletRequest> requests = new ArrayList<>();
        for (final String[] address :
                new String[][] {
                    // As sent, the servlet, and the rest of the address decoded
                    {"/", "/", null},
                    {"/index.jsp", "/index.jsp", null},
                    {"/api/groups", "/api", "/groups"},
                    {"/api/groups/", "/api", "/groups/"},
                    {"/api/%67roups", "/api", "/groups"},
                    {"/api/v5-0/people/j%C3%B6rg", "/api", "/v5-0/people/j\u00f6rg"},
                    {"/api/people/a%20b.json", "/api", "/people/a b.json"},
                    {"/f/welcome/normal/render.uP", "/f", "/welcome/normal/render.uP"},
                    {"/p/what-is-uportal/max/render.uP", "/p", "/what-is-uportal/max/render.uP"},
                }) {
            final MockHttpServletRequest request = get(address[1], null);
            request.setMethod(method);
            request.setRequestURI("/uPortal" + address[0]);
            request.setPathInfo(address[2]);
            request.setQueryString("a=b%0Ac");
            if (address[2] != null) {
                request.setHttpServletMapping(
                        new MockHttpServletMapping(
                                address[2].substring(1),
                                address[1] + "/*",
                                "servlet",
                                MappingMatch.PATH));
            }
            requests.add(request);
        }
        return requests;
    }

    @Test
    public void aRequestDoesNotLookForARequestKeptBeforeASignIn() throws Exception {
        final AtomicInteger reads = new AtomicInteger();

        send(get("/api/session.json", sessionThatCounts(reads, "SPRING_SECURITY_SAVED_REQUEST")));

        assertEquals("reads of the kept request", 0, reads.get());
    }

    private static HttpSession sessionThatCounts(AtomicInteger reads, String attribute) {
        return new MockHttpSession() {
            @Override
            public Object getAttribute(String name) {
                if (name.equals(attribute)) {
                    reads.incrementAndGet();
                }
                return super.getAttribute(name);
            }
        };
    }

    @Test
    public void aProtectedRequestNeedsTheTokenOfItsSession() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String token = tokenOnAPageOf(session);

        assertEquals(200, post(session, token));
        assertEquals(403, post(session, null));
        assertEquals(403, post(session, tokenOnAPageOf(signIn(new MockHttpSession(), ADMIN))));
    }

    /** These controllers answer 405, but the chain comes first. */
    @Test
    public void aPostToAnAddressThatOnlyReadsNeedsTheTokenToo() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String token = tokenOnAPageOf(session);
        for (final String path :
                List.of(
                        "/api/ajax-success",
                        "/api/marketplace/entry/news.json",
                        "/api/assignments/person/jdoe.json",
                        "/api/v5-5/permissions/assignments/users/jdoe",
                        "/s/person/jdoe")) {
            assertEquals(path, 403, post(path, session, null));
            assertEquals(path, 200, post(path, session, token));
        }
    }

    /** Hides the token from an attack on the size of compressed pages (BREACH). */
    @Test
    public void theTokenHasAnotherTextOnEachPageAndEachTextIsAccepted() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String first = tokenOnAPageOf(session);
        final String second = tokenOnAPageOf(session);

        assertNotEquals(first, second);
        assertEquals(200, post(session, first));
        assertEquals(200, post(session, second));
        assertEquals(200, post(session, first));
    }

    @Test
    public void theTokenAsTheSessionHasItIsRefused() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        tokenOnAPageOf(session);

        final CsrfToken inTheSession = (CsrfToken) session.getAttribute(CSRF_TOKEN_KEY);
        assertEquals(403, post(session, inTheSession.getToken()));
    }

    /** The token as a page of the session has it. */
    private String tokenOnAPageOf(HttpSession session) throws Exception {
        final AtomicReference<String> token = new AtomicReference<>();
        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) ->
                        token.set(((CsrfToken) request.getAttribute("_csrf")).getToken()));
        return token.get();
    }

    private int post(HttpSession session, String token) throws Exception {
        return post("/api/favorites", session, token);
    }

    private int post(String path, HttpSession session, String token) throws Exception {
        final MockHttpServletRequest request = get(path, session);
        request.setMethod("POST");
        if (token != null) {
            request.addHeader("X-CSRF-TOKEN", token);
        }
        return send(request).getStatus();
    }

    /**
     * Another web application on the same Tomcat has a session, and the browser sends its id to the
     * portal. The portal's session cookie is for all applications, as in uPortal-start.
     */
    @Test
    public void aSignInGetsASessionIdOfItsOwn() throws Exception {
        try (Server server = new Server()) {
            final String other = server.get("/other/", null, "");
            assertNotNull(other);

            final String signedIn = server.get("/uPortal/Login?userName=" + STUDENT, other, null);

            assertNotNull("a new session cookie", signedIn);
            assertNotEquals(other, signedIn);
            server.get("/uPortal/page", signedIn, STUDENT);
            server.get("/uPortal/page", other, "anonymousUser");
        }
    }

    @Test
    public void aSignInWithABearerTokenGetsASessionIdOfItsOwn() throws Exception {
        try (Server server = new Server()) {
            final String other = server.get("/other/", null, "");
            signInByBearerToken(STUDENT);

            final String signedIn = server.get("/uPortal/api/v5-1/userinfo", other, STUDENT);

            assertNotNull("a new session cookie", signedIn);
            assertNotEquals(other, signedIn);
            when(idTokenFactory.getBearerToken(any())).thenReturn(null);
            when(idTokenFactory.getUserInfo(any())).thenReturn(null);
            server.get("/uPortal/page", other, "anonymousUser");
        }
    }

    /** The other application's session has the id of the portal's, as a portlet's does. */
    @Test
    public void aSwapOfTheIdentityGetsASessionIdOfItsOwn() throws Exception {
        try (Server server = new Server()) {
            final String admin = server.get("/uPortal/Login?userName=" + ADMIN, null, null);
            assertEquals("the same id", admin, server.get("/other/", admin, ""));
            server.get("/uPortal/page?swapTo=" + STUDENT, admin, ADMIN);

            final String swapped = server.get("/uPortal/Login", admin, null);

            assertNotNull("a new session cookie", swapped);
            assertNotEquals(admin, swapped);
            server.get("/uPortal/page", swapped, STUDENT);
            server.get("/uPortal/page", admin, "anonymousUser");
        }
    }

    /** The filter chain in Tomcat, next to an application that starts a session. */
    private final class Server implements AutoCloseable {
        private final Tomcat tomcat = new Tomcat();

        Server() throws Exception {
            tomcat.setBaseDir(temp.newFolder().getPath());
            tomcat.setPort(0);
            tomcat.getConnector();
            final Context portal = application("/uPortal", this::page);
            final FilterDef filter = new FilterDef();
            filter.setFilterName("springSecurityFilterChain");
            filter.setFilter(chain);
            portal.addFilterDef(filter);
            final FilterMap mapping = new FilterMap();
            mapping.setFilterName(filter.getFilterName());
            mapping.addURLPattern("/*");
            portal.addFilterMap(mapping);
            application("/other", (request, response) -> request.getSession(true));
            tomcat.start();
        }

        @Override
        public void close() throws Exception {
            tomcat.stop();
            tomcat.destroy();
        }

        private Context application(String path, HttpRequestHandler handler) throws Exception {
            final Context application = tomcat.addContext(path, temp.newFolder().getPath());
            application.setSessionCookiePath("/");
            Tomcat.addServlet(application, "handler", new HandlerServlet(handler));
            application.addServletMappingDecoded("/", "handler");
            return application;
        }

        private void page(HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            if (request.getParameter("swapTo") != null) {
                targetOfSwap(request.getSession(false), request.getParameter("swapTo"));
            }
            final Authentication user = SecurityContextHolder.getContext().getAuthentication();
            response.getWriter().print(user.getName());
        }

        /**
         * Sends a request with the session id and checks which user it has.
         *
         * @return the session id in the answer's cookie, or null
         */
        String get(String path, String sessionId, String user) throws IOException {
            final HttpURLConnection connection =
                    (HttpURLConnection)
                            new URL(
                                            "http://localhost:"
                                                    + tomcat.getConnector().getLocalPort()
                                                    + path)
                                    .openConnection(Proxy.NO_PROXY);
            if (sessionId != null) {
                connection.setRequestProperty("Cookie", "JSESSIONID=" + sessionId);
            }
            assertEquals(200, connection.getResponseCode());
            final String body =
                    new String(connection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (user != null) {
                assertEquals(path, user, body);
            }
            // The last one counts for a browser
            String cookie = null;
            for (final Map.Entry<String, List<String>> header :
                    connection.getHeaderFields().entrySet()) {
                if ("Set-Cookie".equalsIgnoreCase(header.getKey())) {
                    for (final String value : header.getValue()) {
                        cookie = value.replaceFirst("^JSESSIONID=([^;]*).*", "$1");
                    }
                }
            }
            return cookie;
        }
    }

    private static final class HandlerServlet extends HttpServlet {
        private final transient HttpRequestHandler handler;

        HandlerServlet(HttpRequestHandler handler) {
            this.handler = handler;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            handler.handleRequest(request, response);
        }
    }

    private void targetOfSwap(HttpSession session, String username) {
        final PortletRequest portletRequest = mock(PortletRequest.class);
        final PortletSession portletSession = mock(PortletSession.class);
        when(portletRequest.getPortletSession()).thenReturn(portletSession);
        doAnswer(
                        call -> {
                            session.setAttribute(call.getArgument(0), call.getArgument(1));
                            return null;
                        })
                .when(portletSession)
                .setAttribute(any(), any(), anyInt());
        swapper.impersonateUser(portletRequest, ADMIN, username);
    }

    private static Authentication savedIn(HttpSession session) {
        final SecurityContext saved =
                (SecurityContext)
                        session.getAttribute(
                                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return saved == null ? null : saved.getAuthentication();
    }

    private Authentication seenBy(MockHttpServletRequest request) throws Exception {
        send(request);
        return seen.get();
    }

    private void signInByBearerToken(String username) {
        final Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn(username);
        @SuppressWarnings("unchecked")
        final Jws<Claims> token = mock(Jws.class);
        when(token.getPayload()).thenReturn(claims);
        when(idTokenFactory.getBearerToken(any())).thenReturn(TOKEN);
        when(idTokenFactory.getUserInfo(any())).thenReturn(token);
        final IPerson person = person(username);
        when(personService.getPerson(username)).thenReturn(person);
    }

    /** Signs in through {@code /Login}, or as a guest without a name, and returns the session. */
    private HttpSession signIn(HttpSession session, String username) throws Exception {
        final MockHttpServletRequest request = get("/Login", session);
        if (username != null) {
            request.addParameter("userName", username);
        }
        send(request);
        return request.getSession(false);
    }

    private static MockHttpServletRequest get(String path, HttpSession session) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/uPortal" + path);
        request.setContextPath("/uPortal");
        request.setServletPath(path);
        if (session != null) {
            request.setSession(session);
            request.setRequestedSessionId(session.getId());
            request.setRequestedSessionIdValid(!((MockHttpSession) session).isInvalid());
        }
        return request;
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        return send(
                request,
                (servletRequest, servletResponse) ->
                        seen.set(SecurityContextHolder.getContext().getAuthentication()));
    }

    private MockHttpServletResponse send(MockHttpServletRequest request, FilterChain portal)
            throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        seen.set(null);
        chain.doFilter(request, response, portal);
        return response;
    }

    private static IPerson personOf(HttpServletRequest request) {
        final HttpSession session = request.getSession(false);
        if (session == null) {
            return person("guest");
        }
        IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        if (person == null) {
            person = person("guest");
            session.setAttribute(IPersonManager.PERSON_SESSION_KEY, person);
        }
        return person;
    }

    private static IPerson person(String username) {
        final AtomicReference<String> name = new AtomicReference<>(username);
        final IPerson person = mock(IPerson.class);
        final ISecurityContext securityContext = mock(ISecurityContext.class);
        when(person.getSecurityContext()).thenReturn(securityContext);
        when(person.getName()).thenAnswer(call -> name.get());
        doAnswer(
                        call -> {
                            name.set(call.getArgument(0));
                            return null;
                        })
                .when(person)
                .setUserName(any());
        return person;
    }

    /** Signs in the user that the {@code userName} parameter names. */
    private static final class SignInByParameter extends org.apereo.portal.services.Authentication {
        @Override
        public void authenticate(
                HttpServletRequest request,
                Map<String, String> principals,
                Map<String, String> credentials,
                IPerson person) {
            if (request.getParameter("userName") != null) {
                person.setUserName(request.getParameter("userName"));
            }
        }
    }
}
