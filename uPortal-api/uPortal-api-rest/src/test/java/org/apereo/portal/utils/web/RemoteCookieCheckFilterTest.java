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

import java.io.IOException;
import java.util.Set;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.Cookie;
import org.apereo.portal.rest.RemoteCookieCheckController;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class RemoteCookieCheckFilterTest {

    RemoteCookieCheckFilter remoteCookieCheckFilter;
    private MockHttpServletRequest req;
    private MockHttpServletResponse res;

    @Before
    public void setup() {
        res = new MockHttpServletResponse();
        req = new MockHttpServletRequest();
        remoteCookieCheckFilter = new RemoteCookieCheckFilter();
    }

    @Test
    public void testDoFilter() throws IOException, ServletException {
        req.setMethod("POST");
        FilterChain chain = new MockFilterChain();
        req.setCookies(new Cookie[] {new Cookie("JSESSIONID", "test5")});
        remoteCookieCheckFilter.doFilter(req, res, chain);
        String attribute = (String) req.getSession().getAttribute("COOKIE_CHECK_REFERER");
        Assert.assertNull(attribute);
    }

    /** With sessions in Redis, the session cookie is Spring Session's SESSION. */
    @Test
    public void aSessionCookieOfAnotherNameIsEnough() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/uPortal/Login");
        request.setCookies(new Cookie("SESSION", "123"));
        request.setRequestedSessionId("123");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockFilterChain chain = new MockFilterChain();

        new RemoteCookieCheckFilter().doFilter(request, response, chain);

        Assert.assertNull(response.getRedirectedUrl());
        Assert.assertSame(request, chain.getRequest());

        // The page that the check sends the browser to
        request.getSession().setAttribute("COOKIE_CHECK_REFERER", "/uPortal/Login?a=b");
        new RemoteCookieCheckController().verifyCookiesEnabled(request, response);
        Assert.assertEquals("/uPortal/Login?a=b", response.getRedirectedUrl());
    }

    @Test
    public void testDoFilterNullUserAgent() throws IOException, ServletException {
        var requestURI = "requestURI";
        remoteCookieCheckFilter.setRegexIgnoredUserAgents(Set.of(""));
        req.setMethod("GET");
        req.setRequestURI(requestURI);

        remoteCookieCheckFilter.doFilter(req, res, new MockFilterChain());

        Assert.assertEquals(requestURI, req.getSession().getAttribute("COOKIE_CHECK_REFERER"));
    }
}
