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
package org.apereo.portal.utils.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.util.Set;
import org.apereo.portal.rest.RemoteCookieCheckController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

public class RemoteCookieCheckFilterTest {

    RemoteCookieCheckFilter remoteCookieCheckFilter;
    private MockHttpServletRequest req;
    private MockHttpServletResponse res;

    @BeforeEach
    public void setup() {
        res = new MockHttpServletResponse();
        req = new MockHttpServletRequest();
        remoteCookieCheckFilter = new RemoteCookieCheckFilter();
    }

    @Test
    public void testDoFilter() throws IOException, ServletException {
        req.setMethod("POST");
        MockFilterChain chain = new MockFilterChain();
        req.setCookies(new Cookie[] {new Cookie("JSESSIONID", "test5")});
        remoteCookieCheckFilter.doFilter(req, res, chain);
        Assertions.assertNull(res.getRedirectedUrl());
        Assertions.assertNotNull(chain.getRequest());
    }

    /** Its user name and password must not get into an address */
    @Test
    public void aPostedSignInWithoutACookieGoesOnToLogin() throws Exception {
        login(null);
        req.setMethod("POST");
        req.addParameter("userName", "student");
        req.addParameter("password", "secret");
        final MockFilterChain chain = new MockFilterChain();

        remoteCookieCheckFilter.doFilter(req, res, chain);

        Assertions.assertNotNull(chain.getRequest());
        Assertions.assertNull(res.getRedirectedUrl());
    }

    @Test
    public void testDoFilterNullUserAgent() throws IOException, ServletException {
        remoteCookieCheckFilter.setRegexIgnoredUserAgents(Set.of(""));
        login("refUrl=%2FuPortal%2Fp%2Fcalendar");

        remoteCookieCheckFilter.doFilter(req, res, new MockFilterChain());

        Assertions.assertEquals(
                "/uPortal/api/cookiecheck?refUrl=%2FuPortal%2Fp%2Fcalendar",
                res.getRedirectedUrl());
    }

    /** Two tabs without a cookie each start a session, and the browser keeps one of them */
    @Test
    public void aTabComesBackToItsOwnAddressWithTheSessionOfAnother() throws Exception {
        final String query = "refUrl=%2FuPortal%2Fp%2Fcalendar%3FpP_a%3D1%252B1&profile=respondr";
        login(query);
        remoteCookieCheckFilter.doFilter(req, res, new MockFilterChain());

        Assertions.assertEquals("/uPortal/Login?" + query, check(res.getRedirectedUrl()));
    }

    @Test
    public void aSignInWithoutAnAddressComesBackToLogin() throws Exception {
        login(null);
        remoteCookieCheckFilter.doFilter(req, res, new MockFilterChain());

        Assertions.assertEquals("/uPortal/Login", check(res.getRedirectedUrl()));
    }

    @Test
    public void theCheckNeverLeavesThePortal() throws Exception {
        for (final String query :
                new String[] {
                    "//elsewhere.example/",
                    "https://elsewhere.example/",
                    "refUrl=https://elsewhere.example/",
                    "@elsewhere.example/",
                    "\\\\elsewhere.example"
                }) {
            Assertions.assertEquals(
                    "/uPortal/Login?" + query, check("/uPortal/api/cookiecheck?" + query));
        }
    }

    @Test
    public void aBrowserWithoutCookiesIsTold() throws Exception {
        final ModelAndView page =
                new RemoteCookieCheckController()
                        .verifyCookiesEnabled(new MockHttpServletRequest(), res);

        Assertions.assertEquals("/jsp/PortletError/cookies", page.getViewName());
        Assertions.assertNull(res.getRedirectedUrl());
    }

    private void login(String query) {
        req.setMethod("GET");
        req.setContextPath("/uPortal");
        req.setRequestURI("/uPortal/Login");
        req.setQueryString(query);
    }

    /** Where the cookie check sends the browser, with a session that another request started */
    private static String check(String address) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/uPortal");
        final int query = address.indexOf('?');
        request.setQueryString(query < 0 ? null : address.substring(query + 1));
        request.setCookies(new Cookie("JSESSIONID", "another"));
        final MockHttpServletResponse response = new MockHttpServletResponse();

        Assertions.assertNull(
                new RemoteCookieCheckController().verifyCookiesEnabled(request, response));
        return response.getRedirectedUrl();
    }

    /** With sessions in Redis, the session cookie is Spring Session's SESSION. */
    @Test
    public void aSessionCookieOfAnotherNameIsEnough() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/uPortal/Login");
        request.setContextPath("/uPortal");
        request.setQueryString("a=b");
        request.setCookies(new Cookie("SESSION", "MTIz"));
        request.setRequestedSessionId("123");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockFilterChain chain = new MockFilterChain();

        new RemoteCookieCheckFilter().doFilter(request, response, chain);

        Assertions.assertNull(response.getRedirectedUrl());
        Assertions.assertSame(request, chain.getRequest());

        // The page that the check sends the browser to
        new RemoteCookieCheckController().verifyCookiesEnabled(request, response);
        Assertions.assertEquals("/uPortal/Login?a=b", response.getRedirectedUrl());
    }
}
