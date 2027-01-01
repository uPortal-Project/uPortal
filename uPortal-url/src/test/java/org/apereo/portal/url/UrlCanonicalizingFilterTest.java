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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Each portal page has one address, and a browser that asks for another one is sent there. */
public class UrlCanonicalizingFilterTest {

    private static final String CANONICAL = "/uPortal/f/home/normal/render.uP";
    private static final String OTHER = "/uPortal/f/home";
    private static final String COUNT = "UrlCanonicalizingFilter.REDIRECT_COUNT";

    private final IUrlSyntaxProvider urls = mock(IUrlSyntaxProvider.class);
    private final IPerson person = mock(IPerson.class);
    private final PortalHttpServletRequestWrapper wrappedRequest =
            mock(PortalHttpServletRequestWrapper.class);
    private final PortalHttpServletResponseWrapper wrappedResponse =
            mock(PortalHttpServletResponseWrapper.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();
    private UrlCanonicalizingFilter filter;

    @BeforeEach
    public void setUp() {
        filter = new UrlCanonicalizingFilter();
        filter.setUrlSyntaxProvider(urls);
        when(urls.getCanonicalUrl(any())).thenReturn(CANONICAL + "?pP_a=1");
        final IPersonManager people = mock(IPersonManager.class);
        when(people.getPerson(any(HttpServletRequest.class))).thenReturn(person);
        filter.setPersonManager(people);
        final PortalHttpServletFactoryService wrappers =
                mock(PortalHttpServletFactoryService.class);
        when(wrappers.createRequestAndResponseWrapper(any(), any()))
                .thenReturn(
                        new PortalHttpServletFactoryService.RequestAndResponseWrapper(
                                wrappedRequest, wrappedResponse));
        filter.setServletFactoryService(wrappers);
    }

    private MockHttpServletRequest get(String uri) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setContextPath("/uPortal");
        return request;
    }

    private void send(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, response, chain);
    }

    private void assertRendered() {
        assertSame(wrappedRequest, chain.getRequest(), "the portal's own request goes on");
        assertSame(wrappedResponse, chain.getResponse());
        assertNull(response.getRedirectedUrl());
    }

    private void assertSentTo(String url) {
        assertNull(chain.getRequest(), "nothing is rendered");
        assertEquals(url, response.getRedirectedUrl());
    }

    @Test
    public void theCanonicalAddressIsRendered() throws Exception {
        send(get(CANONICAL));
        assertRendered();
        assertNull(response.getCookie(COUNT));
    }

    @Test
    public void anotherAddressLeadsToTheCanonicalOneWithItsParameters() throws Exception {
        send(get(OTHER));
        assertSentTo(CANONICAL + "?pP_a=1");
    }

    @Test
    public void onlyThePathDecides() throws Exception {
        final MockHttpServletRequest request = get(CANONICAL);
        request.setQueryString("pP_a=2");
        send(request);
        assertRendered();
    }

    /** A redirect would lose what the form sends. */
    @Test
    public void aFormIsLeftAlone() throws Exception {
        final MockHttpServletRequest request = get(OTHER);
        request.setMethod("POST");
        send(request);
        assertRendered();
    }

    @Test
    public void theSessionIdInTheAddressIsNoDifference() throws Exception {
        send(get(CANONICAL + ";jsessionid=0123456789"));
        assertRendered();
    }

    @Test
    public void redirectsAreCountedInACookieThatScriptsCannotRead() throws Exception {
        send(get(OTHER));
        final Cookie count = response.getCookie(COUNT);
        assertEquals("1", count.getValue());
        assertEquals("/uPortal", count.getPath());
        assertEquals(30, count.getMaxAge());
        assertTrue(count.isHttpOnly());
        assertTrue(count.getSecure());
    }

    @Test
    public void aPageIsRenderedInsteadOfASixthRedirect() throws Exception {
        final MockHttpServletRequest fifth = get(OTHER);
        fifth.setCookies(new Cookie(COUNT, "4"));
        send(fifth);
        assertSentTo(CANONICAL + "?pP_a=1");
        assertEquals("5", response.getCookie(COUNT).getValue());

        final MockHttpServletResponse last = new MockHttpServletResponse();
        final MockHttpServletRequest sixth = get(OTHER);
        sixth.setCookies(new Cookie(COUNT, "5"));
        filter.doFilter(sixth, last, chain);
        assertRenderedAndCountRemoved(last);
    }

    @Test
    public void theCountIsRemovedAtTheCanonicalAddress() throws Exception {
        final MockHttpServletRequest request = get(CANONICAL);
        request.setCookies(new Cookie("other", "x"), new Cookie(COUNT, "2"));
        send(request);
        assertRenderedAndCountRemoved(response);
    }

    private void assertRenderedAndCountRemoved(MockHttpServletResponse answer) {
        assertSame(wrappedRequest, chain.getRequest());
        assertNull(answer.getRedirectedUrl());
        assertNotNull(answer.getCookie(COUNT));
        assertEquals(0, answer.getCookie(COUNT).getMaxAge());
        assertEquals("/uPortal", answer.getCookie(COUNT).getPath());
    }

    @Test
    public void aCountThatIsNoNumberIsZero() throws Exception {
        final MockHttpServletRequest request = get(OTHER);
        request.setCookies(new Cookie(COUNT, "many"));
        send(request);
        assertSentTo(CANONICAL + "?pP_a=1");
        assertEquals("1", response.getCookie(COUNT).getValue());
    }

    @Test
    public void theNumberOfRedirectsCanBeChanged() throws Exception {
        filter.setMaximumRedirects(0);
        send(get(OTHER));
        assertRendered();
    }

    private void aGuestNeedsToSignInFor(boolean otherPage) throws Exception {
        when(person.isGuest()).thenReturn(true);
        when(urls.doesRequestPathReferToSpecificAndDifferentContentVsCanonicalPath(
                        anyString(), anyString()))
                .thenReturn(otherPage);
        final LoginRefUrlEncoder encoder = mock(LoginRefUrlEncoder.class);
        when(encoder.encodeLoginAndRefUrl(any())).thenReturn("/uPortal/Login?refUrl=page");
        filter.setLoginRefUrlEncoder(encoder);
    }

    @Test
    public void aGuestWhoAsksForAPageThatNeedsASignInIsSentThere() throws Exception {
        aGuestNeedsToSignInFor(true);
        send(get(OTHER));
        assertSentTo("/uPortal/Login?refUrl=page");
    }

    @Test
    public void aGuestWhoAsksForTheSamePageIsSentToItsAddress() throws Exception {
        aGuestNeedsToSignInFor(false);
        send(get(OTHER));
        assertSentTo(CANONICAL + "?pP_a=1");
    }

    @Test
    public void aSignedInUserIsNotSentToTheSignIn() throws Exception {
        aGuestNeedsToSignInFor(true);
        when(person.isGuest()).thenReturn(false);
        send(get(OTHER));
        assertSentTo(CANONICAL + "?pP_a=1");
    }

    @Test
    public void withoutASignInPageAGuestIsSentToTheCanonicalAddress() throws Exception {
        aGuestNeedsToSignInFor(true);
        filter.setLoginRefUrlEncoder(null);
        send(get(OTHER));
        assertSentTo(CANONICAL + "?pP_a=1");
    }
}
