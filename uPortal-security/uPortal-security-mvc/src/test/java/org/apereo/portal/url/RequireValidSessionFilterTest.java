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

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/** Who is sent to the sign-in first, and how they get back to the page they asked for. */
public class RequireValidSessionFilterTest {

    private static final String LOGIN = "/uPortal/Login?refUrl=";

    private final RequireValidSessionFilter filter = new RequireValidSessionFilter();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();
    private MockHttpServletRequest request;

    @BeforeEach
    public void askForAPage() {
        request = request("/f", "/home/normal/render.uP");
    }

    private static MockHttpServletRequest request(String servletPath, String pathInfo) {
        final MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/uPortal" + servletPath + pathInfo);
        request.setContextPath("/uPortal");
        request.setServletPath(servletPath);
        request.setPathInfo(pathInfo);
        // CharacterEncodingFilter does this in the portal
        request.setCharacterEncoding("UTF-8");
        return request;
    }

    private void assertSentToSignIn(String page) throws Exception {
        assertNull(chain.getRequest(), "the page isn't rendered");
        final String target = response.getRedirectedUrl();
        assertNotNull(target, "redirected");
        assertEquals(LOGIN, target.substring(0, LOGIN.length()));
        final String refUrl = target.substring(LOGIN.length());
        assertEquals(-1, refUrl.indexOf('&'), "one parameter");
        assertEquals(page, URLDecoder.decode(refUrl, StandardCharsets.UTF_8));
    }

    @Test
    public void aPageWithoutASessionLeadsToTheSignIn() throws Exception {
        filter.doFilter(request, response, chain);
        assertSentToSignIn("/uPortal/f/home/normal/render.uP");
        assertNull(request.getSession(false), "no session is started");
    }

    @Test
    public void theParametersOfThePageAreKept() throws Exception {
        request.setQueryString("pP_a=1&pP_b=x%26y%3D%C3%B1&refUrl=https://other.example.org/");
        filter.doFilter(request, response, chain);
        assertSentToSignIn(
                "/uPortal/f/home/normal/render.uP"
                        + "?pP_a=1&pP_b=x%26y%3D%C3%B1&refUrl=https://other.example.org/");
    }

    @Test
    public void aSessionIsEnoughToGoOn() throws Exception {
        request.setSession(new MockHttpSession());
        filter.doFilter(request, response, chain);
        assertNotNull(chain.getRequest());
        assertNull(response.getRedirectedUrl());
    }

    /** The container gives no session for the cookie of one that expired. */
    @Test
    public void anExpiredSessionLeadsToTheSignIn() throws Exception {
        final MockHttpSession expired = new MockHttpSession();
        request.setSession(expired);
        request.setRequestedSessionId(expired.getId());
        expired.invalidate();
        filter.doFilter(request, response, chain);
        assertSentToSignIn("/uPortal/f/home/normal/render.uP");
    }

    @Test
    public void aFormWithoutASessionLeadsToTheSignInToo() throws Exception {
        request.setMethod("POST");
        filter.doFilter(request, response, chain);
        assertSentToSignIn("/uPortal/f/home/normal/render.uP");
    }

    /** A REST client can't follow a redirect to a form, so the API answers it itself. */
    @Test
    public void theApiNeedsNoSession() throws Exception {
        filter.doFilter(request("/api", "/v5-1/userinfo"), response, chain);
        assertNotNull(chain.getRequest());
        assertNull(response.getRedirectedUrl());
    }

    @Test
    public void onlyTheApiItselfNeedsNoSession() throws Exception {
        filter.doFilter(request("/p", "/api/max/render.uP"), response, chain);
        assertSentToSignIn("/uPortal/p/api/max/render.uP");
    }

    @Test
    public void anAddressThatStartsLikeTheApiNeedsASession() throws Exception {
        filter.doFilter(request("/apis", "/x"), response, chain);
        assertSentToSignIn("/uPortal/apis/x");
    }
}
