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
package org.apereo.portal.security.filter;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.ServletException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Which requests of another origin reach the portal, and what a browser is told about them. The
 * portal is at https://portal.example.edu and one other site may read it.
 */
public class CorsFilterTest {

    private static final String PORTAL = "https://portal.example.edu";
    private static final String ALLOWED = "https://library.example.edu";
    private static final String OTHER = "https://other.example.org";

    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();
    private CorsFilter filter;

    @BeforeEach
    public void allowOneSite() throws ServletException {
        filter = new CorsFilter();
        filter.setAllowedOrigins(ALLOWED + ", https://Catalog.example.edu:8443");
        filter.setAllowedHttpMethods("GET,HEAD");
        filter.setAllowedHttpHeaders("Accept, Authorization");
    }

    private static MockHttpServletRequest request(String method, String origin) {
        final MockHttpServletRequest request = new MockHttpServletRequest(method, "/uPortal/api/x");
        request.setScheme("https");
        request.setServerName("portal.example.edu");
        request.setServerPort(443);
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        return request;
    }

    private static MockHttpServletRequest preflight(String origin, String method, String headers) {
        final MockHttpServletRequest request = request("OPTIONS", origin);
        request.addHeader("Access-Control-Request-Method", method);
        if (headers != null) {
            request.addHeader("Access-Control-Request-Headers", headers);
        }
        return request;
    }

    private void send(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, response, chain);
    }

    private void assertPassedWithoutCorsHeaders() {
        assertNotNull(chain.getRequest(), "the request goes on");
        assertEquals(200, response.getStatus());
        assertNoCorsHeaders();
    }

    private void assertRefused() {
        assertNull(chain.getRequest(), "the request stops");
        assertEquals(403, response.getStatus());
        assertNoCorsHeaders();
    }

    private void assertNoCorsHeaders() {
        assertTrue(
                response.getHeaderNames().stream()
                        .noneMatch(name -> name.startsWith("Access-Control-")),
                response.getHeaderNames().toString());
    }

    @Test
    public void aRequestWithoutAnOriginPasses() throws Exception {
        send(request("GET", null));
        assertPassedWithoutCorsHeaders();
    }

    @Test
    public void aFormOfThePortalItselfPasses() throws Exception {
        // POST isn't in the list of methods, which is only for other origins
        send(request("POST", PORTAL));
        assertPassedWithoutCorsHeaders();
    }

    @Test
    public void thePortalsOwnOriginIsComparedWithoutCase() throws Exception {
        send(request("GET", "HTTPS://Portal.Example.EDU"));
        assertPassedWithoutCorsHeaders();
    }

    @Test
    public void thePortalsOwnOriginHasAPortUnlessItIsTheUsualOne() throws Exception {
        final MockHttpServletRequest request = request("GET", "http://portal.example.edu:8080");
        request.setScheme("http");
        request.setServerPort(8080);
        send(request);
        assertPassedWithoutCorsHeaders();
    }

    @Test
    public void theSameHostWithAnotherSchemeOrPortIsAnotherOrigin() throws Exception {
        for (String origin :
                Arrays.asList(
                        "http://portal.example.edu",
                        PORTAL + ":8443",
                        PORTAL + ".example.org",
                        "https://portal.example.edu.")) {
            final MockHttpServletResponse refused = new MockHttpServletResponse();
            filter.doFilter(request("GET", origin), refused, chain);
            assertEquals(403, refused.getStatus(), origin);
            assertNull(chain.getRequest(), origin);
        }
    }

    @Test
    public void anAllowedOriginMayReadTheAnswer() throws Exception {
        send(request("GET", ALLOWED));

        assertNotNull(chain.getRequest());
        assertEquals(
                Collections.singletonList(ALLOWED),
                response.getHeaders("Access-Control-Allow-Origin"));
        assertEquals("true", response.getHeader("Access-Control-Allow-Credentials"));
        assertNull(response.getHeader("Access-Control-Expose-Headers"));
        // A cache must not give this answer to another origin
        assertEquals("Origin", response.getHeader("Vary"));
    }

    @Test
    public void anAllowedOriginIsConfiguredInAnyCase() throws Exception {
        send(request("GET", "https://catalog.example.edu:8443"));
        assertEquals(
                "https://catalog.example.edu:8443",
                response.getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    public void anotherOriginIsRefused() throws Exception {
        send(request("GET", OTHER));
        assertRefused();
    }

    @Test
    public void anOriginThatOnlyLooksLikeAnAllowedOneIsRefused() throws Exception {
        for (String origin :
                Arrays.asList(
                        ALLOWED + ".example.org",
                        ALLOWED + ":444",
                        ALLOWED + "/",
                        "http://library.example.edu",
                        "https://x.library.example.edu",
                        "https://example.edu")) {
            final MockHttpServletResponse refused = new MockHttpServletResponse();
            filter.doFilter(request("GET", origin), refused, chain);
            assertEquals(403, refused.getStatus(), origin);
            assertNull(refused.getHeader("Access-Control-Allow-Origin"), origin);
            assertNull(chain.getRequest(), origin);
        }
    }

    @Test
    public void aMalformedOriginIsRefusedAlsoIfEveryOriginIsAllowed() throws Exception {
        filter.setAllowedOrigins("*");
        filter.setSupportsCredentials("false");
        for (String origin :
                Arrays.asList(
                        "",
                        " ",
                        "library.example.edu",
                        "https://library example.edu",
                        "https://library.example.edu%0d%0aSet-Cookie:x",
                        "https://library.example.edu\r\nSet-Cookie: x")) {
            final MockHttpServletResponse refused = new MockHttpServletResponse();
            filter.doFilter(request("GET", origin), refused, chain);
            assertEquals(403, refused.getStatus(), "'" + origin + "'");
            assertNull(chain.getRequest(), "'" + origin + "'");
        }
    }

    /** A sandboxed frame or a local file has the origin "null". */
    @Test
    public void theOriginNullIsRefusedUnlessItIsAllowed() throws Exception {
        send(request("GET", "null"));
        assertRefused();
    }

    @Test
    public void aMethodThatIsNotAllowedIsRefused() throws Exception {
        for (String method : Arrays.asList("POST", "PUT", "DELETE", "PATCH", "OPTIONS")) {
            final MockHttpServletResponse refused = new MockHttpServletResponse();
            filter.doFilter(request(method, ALLOWED), refused, chain);
            assertEquals(403, refused.getStatus(), method);
            assertNull(chain.getRequest(), method);
        }
    }

    @Test
    public void anotherMethodCanBeAllowed() throws Exception {
        filter.setAllowedHttpMethods("get, post");
        send(request("POST", ALLOWED));
        assertNotNull(chain.getRequest());
        assertEquals(ALLOWED, response.getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    public void withoutCredentialsTheHeaderForThemIsMissing() throws Exception {
        filter.setSupportsCredentials("false");
        send(request("GET", ALLOWED));
        assertEquals(ALLOWED, response.getHeader("Access-Control-Allow-Origin"));
        assertNull(response.getHeader("Access-Control-Allow-Credentials"));
    }

    @Test
    public void everyOriginMayReadWithoutCredentials() throws Exception {
        filter.setAllowedOrigins("*");
        filter.setSupportsCredentials("false");
        send(request("GET", OTHER));
        assertEquals("*", response.getHeader("Access-Control-Allow-Origin"));
        assertNull(response.getHeader("Access-Control-Allow-Credentials"));
    }

    @Test
    public void aListReplacesTheOneBefore() throws Exception {
        filter.setAllowedOrigins("*");
        filter.setAllowedOrigins(OTHER);
        send(request("GET", ALLOWED));
        assertRefused();
    }

    @Test
    public void headersCanBeExposed() throws Exception {
        filter.setExposedHeaders("X-Total, X-Page");
        send(request("GET", ALLOWED));
        assertEquals(
                new HashSet<>(Arrays.asList("X-Total", "X-Page")),
                new HashSet<>(
                        Arrays.asList(
                                response.getHeader("Access-Control-Expose-Headers").split(","))));
    }

    @Test
    public void aPreflightIsAnsweredWithoutThePortal() throws Exception {
        send(preflight(ALLOWED, "GET", "authorization, ACCEPT"));

        assertNull(chain.getRequest(), "a preflight doesn't run the request");
        assertEquals(200, response.getStatus());
        assertEquals(ALLOWED, response.getHeader("Access-Control-Allow-Origin"));
        assertEquals("true", response.getHeader("Access-Control-Allow-Credentials"));
        assertEquals("GET", response.getHeader("Access-Control-Allow-Methods"));
        assertEquals("1800", response.getHeader("Access-Control-Max-Age"));
        assertEquals(
                new HashSet<>(Arrays.asList("accept", "authorization")),
                new HashSet<>(
                        Arrays.asList(
                                response.getHeader("Access-Control-Allow-Headers").split(","))));
    }

    @Test
    public void aPreflightOfAnotherOriginIsRefused() throws Exception {
        send(preflight(OTHER, "GET", null));
        assertRefused();
    }

    @Test
    public void aPreflightForAnotherMethodIsRefused() throws Exception {
        send(preflight(ALLOWED, "DELETE", null));
        assertRefused();
    }

    @Test
    public void aPreflightForAnotherHeaderIsRefused() throws Exception {
        send(preflight(ALLOWED, "GET", "accept, x-other"));
        assertRefused();
    }

    @Test
    public void aPreflightWithAnEmptyMethodIsRefused() throws Exception {
        send(preflight(ALLOWED, "", null));
        assertRefused();
    }

    @Test
    public void aPreflightAnswerIsKeptAsLongAsConfigured() throws Exception {
        filter.setPreflightMaxAge("60");
        send(preflight(ALLOWED, "GET", null));
        assertEquals("60", response.getHeader("Access-Control-Max-Age"));
    }

    @Test
    public void withoutAnAgeTheBrowserDecidesHowLongAPreflightIsKept() throws Exception {
        for (String age : Arrays.asList("", "0", "-1")) {
            final MockHttpServletResponse answer = new MockHttpServletResponse();
            filter.setPreflightMaxAge(age);
            filter.doFilter(preflight(ALLOWED, "GET", null), answer, chain);
            assertEquals(200, answer.getStatus(), age);
            assertNull(answer.getHeader("Access-Control-Max-Age"), age);
        }
    }

    @Test
    public void anAgeThatIsNoNumberStopsTheStart() {
        assertThrows(ServletException.class, () -> filter.setPreflightMaxAge("an hour"));
    }

    @Test
    public void theRequestSaysWhatKindItIs() throws Exception {
        final MockHttpServletRequest same = request("GET", null);
        filter.doFilter(same, new MockHttpServletResponse(), new MockFilterChain());
        assertEquals(false, same.getAttribute("cors.isCorsRequest"));

        final MockHttpServletRequest cross = request("GET", ALLOWED);
        filter.doFilter(cross, new MockHttpServletResponse(), new MockFilterChain());
        assertEquals(true, cross.getAttribute("cors.isCorsRequest"));
        assertEquals("simple", cross.getAttribute("cors.request.type"));
        assertEquals(ALLOWED, cross.getAttribute("cors.request.origin"));

        filter.setDecorateRequest("false");
        final MockHttpServletRequest plain = request("GET", ALLOWED);
        filter.doFilter(plain, new MockHttpServletResponse(), new MockFilterChain());
        assertNull(plain.getAttribute("cors.isCorsRequest"));
    }

    @Test
    public void aFilterInWebXmlReadsItsParameters() throws Exception {
        final MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("cors.allowed.origins", OTHER);
        config.addInitParameter("cors.support.credentials", "false");
        filter.init(config);

        send(request("GET", OTHER));

        assertEquals(OTHER, response.getHeader("Access-Control-Allow-Origin"));
        assertNull(response.getHeader("Access-Control-Allow-Credentials"));
    }
}
