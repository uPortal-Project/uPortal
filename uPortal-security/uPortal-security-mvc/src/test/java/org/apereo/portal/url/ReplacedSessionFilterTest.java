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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * A request with the id of a session that a sign-in has just replaced must not start a session
 * (MOD-I439), and must never get the session that replaced its own.
 */
public class ReplacedSessionFilterTest {

    private static final String OLD = "OLD-SESSION-ID";

    private ReplacedSessionIds replacedSessionIds;
    private ReplacedSessionFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @Before
    public void setUp() {
        replacedSessionIds = new ReplacedSessionIds();
        filter = new ReplacedSessionFilter(replacedSessionIds);
        request = new MockHttpServletRequest("GET", "/uPortal/api/v4-3/dlm/layout.json");
        request.setContextPath("/uPortal");
        request.setServletPath("/api");
        response = new MockHttpServletResponse();
    }

    /** The browser's cookie still has the old id: the session is gone. */
    private void withReplacedSession() {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(false);
        replacedSessionIds.add(OLD);
    }

    @Test
    public void refusesARequestWithAReplacedId() throws Exception {
        withReplacedSession();

        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(409, response.getStatus());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertNull(request.getSession(false));
    }

    @Test
    public void refusesAPageRequestWithAReplacedId() throws Exception {
        // Without the filter, RequireValidSessionFilter sends it to /Login, which would end the
        // session that the sign-in has just started
        withReplacedSession();
        request.setRequestURI("/uPortal/f/welcome/normal/render.uP");
        request.setServletPath("/f");

        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(409, response.getStatus());
        assertNull(request.getSession(false));
    }

    @Test
    public void sendsAPageLoadBackOnceWithAMarker() throws Exception {
        withReplacedSession();
        request.setRequestURI("/uPortal/f/welcome/normal/render.uP");
        request.setServletPath("/f");
        request.setQueryString("a=1");
        request.addHeader("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");

        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(302, response.getStatus());
        assertEquals("/uPortal/f/welcome/normal/render.uP?a=1", response.getRedirectedUrl());
        final Cookie marker = response.getCookie(ReplacedSessionFilter.RETRY_COOKIE);
        assertNotNull(marker);
        assertEquals("/uPortal", marker.getPath());
        assertEquals(10, marker.getMaxAge());
        assertTrue(marker.isHttpOnly());
        assertNull(response.getCookie("JSESSIONID"));
        assertNull(request.getSession(false));
    }

    /** A page load that has been sent back, as the marker says, and still has the old id. */
    private void withPageLoadThatCameBack(String marker) {
        withReplacedSession();
        request.setRequestURI("/uPortal/f/welcome/normal/render.uP");
        request.setServletPath("/f");
        request.setQueryString("a=\"><script>1</script>");
        request.addHeader("Accept", "text/html");
        request.setCookies(new Cookie(ReplacedSessionFilter.RETRY_COOKIE, marker));
    }

    private void assertLoadsItselfAgain(String nextMarker) throws Exception {
        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(200, response.getStatus());
        assertEquals("text/html;charset=UTF-8", response.getContentType());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertEquals("DENY", response.getHeader("X-Frame-Options"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        final String page = response.getContentAsString();
        assertTrue(page, page.contains("<meta http-equiv=\"refresh\" content=\"1;url=&#1;\">"));
        assertFalse("nothing of the request is in the page", page.contains("script"));
        assertFalse("nothing of the request is in the page", page.contains("render.uP"));
        final Cookie marker = response.getCookie(ReplacedSessionFilter.RETRY_COOKIE);
        assertNotNull(marker);
        assertEquals(nextMarker, marker.getValue());
        assertEquals(10, marker.getMaxAge());
        assertEquals("no other cookie", 1, response.getCookies().length);
        assertNull(request.getSession(false));
    }

    private void assertRefused() throws Exception {
        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(409, response.getStatus());
        assertEquals(0, response.getCookies().length);
        assertNull(request.getSession(false));
    }

    @Test
    public void letsAPageLoadThatCameBackLoadItselfAgain() throws Exception {
        withPageLoadThatCameBack("1");
        assertLoadsItselfAgain("2");
    }

    @Test
    public void letsAPageLoadLoadItselfAgainTwice() throws Exception {
        withPageLoadThatCameBack("2");
        assertLoadsItselfAgain("3");
    }

    @Test
    public void refusesAPageLoadAfterItsLastTry() throws Exception {
        withPageLoadThatCameBack("3");
        assertRefused();
    }

    @Test
    public void refusesAPageLoadWithAMarkerItDidNotWrite() throws Exception {
        for (String marker : new String[] {"", "0", "-1", "4", "01", "x"}) {
            setUp();
            withPageLoadThatCameBack(marker);
            assertRefused();
        }
    }

    @Test
    public void countsTheHighestOfSeveralMarkers() throws Exception {
        withPageLoadThatCameBack("1");
        request.setCookies(
                new Cookie(ReplacedSessionFilter.RETRY_COOKIE, "3"),
                new Cookie(ReplacedSessionFilter.RETRY_COOKIE, "1"));
        assertRefused();
    }

    @Test
    public void refusesAPartOfAPageThatCameBack() throws Exception {
        // jQuery's load() accepts HTML, and would put the page that loads itself again into the
        // portal's page
        withPageLoadThatCameBack("1");
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        assertRefused();
    }

    @Test
    public void refusesAFetchOfAPageThatCameBack() throws Exception {
        withPageLoadThatCameBack("1");
        request.addHeader("Sec-Fetch-Mode", "cors");
        assertRefused();
    }

    @Test
    public void letsANavigationThatCameBackLoadItselfAgain() throws Exception {
        withPageLoadThatCameBack("1");
        request.addHeader("Sec-Fetch-Mode", "navigate");
        assertLoadsItselfAgain("2");
    }

    @Test
    public void ignoresTheMarkerOfAnUnknownId() throws Exception {
        // The page has loaded with its new session, and the marker is still there
        withPageLoadThatCameBack("2");
        request.setRequestedSessionId("UNKNOWN");

        filter.doFilter(
                request, response, (req, res) -> ((HttpServletRequest) req).getSession(true));

        assertEquals(200, response.getStatus());
        assertEquals("", response.getContentAsString());
        assertNotNull(request.getSession(false));
    }

    @Test
    public void letsARunningPageLoadThatCameBackLoadItselfAgain() throws Exception {
        withPageLoadThatCameBack("1");
        replacedSessionIds = new ReplacedSessionIds();
        filter = new ReplacedSessionFilter(replacedSessionIds);
        request.setRequestedSessionIdValid(true);

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    res.getWriter().write("half a page");
                    replacedSessionIds.add(OLD);
                    request.setRequestedSessionIdValid(false);
                    ((HttpServletRequest) req).getSession(true);
                });

        assertEquals(200, response.getStatus());
        assertFalse(response.getContentAsString().contains("half a page"));
        assertTrue(response.getContentAsString().contains("http-equiv=\"refresh\""));
        assertNull(request.getSession(false));
    }

    @Test
    public void neverSendsAPageLoadToAnotherHost() throws Exception {
        // On a portal at the root context, a path with two leading slashes would be read as
        // another host
        withReplacedSession();
        request.setContextPath("");
        request.setRequestURI("//evil.example/f/welcome");
        request.addHeader("Accept", "text/html");

        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(409, response.getStatus());
        assertNull(response.getRedirectedUrl());
    }

    @Test
    public void refusesAPostThatAcceptsHtml() throws Exception {
        withReplacedSession();
        request.setMethod("POST");
        request.addHeader("Accept", "text/html");

        filter.doFilter(request, response, (req, res) -> fail("the request went on"));

        assertEquals(409, response.getStatus());
    }

    @Test
    public void sendsARunningPageLoadBackOnce() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);
        request.addHeader("Accept", "text/html");

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    replacedSessionIds.add(OLD);
                    request.setRequestedSessionIdValid(false);
                    ((HttpServletRequest) req).getSession(true);
                });

        assertEquals(302, response.getStatus());
        assertNotNull(response.getCookie(ReplacedSessionFilter.RETRY_COOKIE));
        assertNull(request.getSession(false));
    }

    @Test
    public void letsTheSignInThrough() throws Exception {
        withReplacedSession();
        request.setServletPath("/Login");
        final Chain chain = new Chain();

        filter.doFilter(request, response, chain);

        assertSame(request, chain.request);
        assertEquals(200, response.getStatus());
    }

    @Test
    public void startsASessionForAnUnknownId() throws Exception {
        // An id the portal never replaced, such as an expired one or one an attacker made up,
        // gets a new session of its own as before, with a new id
        request.setRequestedSessionId("UNKNOWN");
        request.setRequestedSessionIdValid(false);

        filter.doFilter(
                request, response, (req, res) -> ((HttpServletRequest) req).getSession(true));

        assertEquals(200, response.getStatus());
        assertNotNull(request.getSession(false));
    }

    @Test
    public void refusesARequestWhoseSessionASignInEndsWhileItRuns() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    // A sign-in in another request replaces the session
                    replacedSessionIds.add(OLD);
                    request.setRequestedSessionIdValid(false);
                    ((HttpServletRequest) req).getSession(true);
                    fail("the request got a new session");
                });

        assertEquals(409, response.getStatus());
        assertNull(request.getSession(false));
    }

    @Test
    public void refusesWhenTheNewSessionIsWrappedInAServletException() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    replacedSessionIds.add(OLD);
                    try {
                        ((HttpServletRequest) req).getSession();
                    } catch (IllegalStateException e) {
                        throw new ServletException("Request processing failed", e);
                    }
                });

        assertEquals(409, response.getStatus());
        assertNull(request.getSession(false));
    }

    @Test
    public void leavesAnAnswerAlone() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);

        filter.doFilter(
                request,
                response,
                (req, res) -> {
                    res.getWriter().write("guest data");
                    res.flushBuffer();
                    replacedSessionIds.add(OLD);
                    ((HttpServletRequest) req).getSession(true);
                });

        assertEquals(200, response.getStatus());
        assertEquals("guest data", response.getContentAsString());
        assertNull(request.getSession(false));
    }

    @Test
    public void passesOtherFailuresOn() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);
        final ServletException failure = new ServletException("other");

        try {
            filter.doFilter(
                    request,
                    response,
                    (req, res) -> {
                        throw failure;
                    });
            fail("the failure was swallowed");
        } catch (ServletException e) {
            assertSame(failure, e);
        }
    }

    @Test
    public void keepsTheSessionOfAValidId() throws Exception {
        request.setRequestedSessionId(OLD);
        request.setRequestedSessionIdValid(true);
        final Object session = request.getSession(true);
        final Chain chain = new Chain();

        filter.doFilter(request, response, chain);

        assertSame(session, chain.request.getSession());
        assertEquals(200, response.getStatus());
    }

    private static final class Chain implements FilterChain {
        private HttpServletRequest request;

        @Override
        public void doFilter(ServletRequest req, ServletResponse res)
                throws IOException, ServletException {
            request = (HttpServletRequest) req;
        }
    }
}
