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
package org.apereo.portal.web;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/**
 * {@link SignOutDuringRenderFilter} must redirect a portal page request to the portal home if its
 * session is signed out while the URL is canonicalized or the page is rendered (MOD-I553). Every
 * other failure must surface as the error it is.
 */
public class SignOutDuringRenderFilterTest {

    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;
    @Mock private HttpSession session;
    @Mock private FilterChain chain;

    private SignOutDuringRenderFilter filter;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        filter = new SignOutDuringRenderFilter();
        when(request.getContextPath()).thenReturn("/uPortal");
    }

    private RuntimeException chainThrows(RuntimeException boom) throws Exception {
        doThrow(boom).when(chain).doFilter(request, response);
        return boom;
    }

    private void endedSessionOnAnUncommittedResponse() {
        when(request.getSession(false)).thenReturn(session);
        when(session.getCreationTime()).thenThrow(new IllegalStateException("invalidated"));
        when(response.isCommitted()).thenReturn(false);
    }

    /** The canonicalization face: UrlCanonicalizingFilter throws before the render runs. */
    @Test
    public void aSignOutDuringCanonicalizationSendsTheUserHome() throws Exception {
        endedSessionOnAnUncommittedResponse();
        chainThrows(new IllegalArgumentException("No layout node exists for id: u19l1s7"));

        filter.doFilterInternal(request, response, chain);

        verify(response).sendRedirect("/uPortal/");
    }

    /** The render face: the theme's XSLT fails with no portlet entity. */
    @Test
    public void aSignOutDuringRenderSendsTheUserHome() throws Exception {
        endedSessionOnAnUncommittedResponse();
        chainThrows(new RuntimeException("Failed to transform document"));

        filter.doFilterInternal(request, response, chain);

        verify(response).sendRedirect("/uPortal/");
    }

    /** A POST aborted by the sign-out is redirected too; the browser then GETs the home page. */
    @Test
    public void aPostAbortedBySignOutIsRedirectedHome() throws Exception {
        endedSessionOnAnUncommittedResponse();
        when(request.getMethod()).thenReturn("POST");
        chainThrows(new IllegalArgumentException("No layout node exists for id: u19l1s7"));

        filter.doFilterInternal(request, response, chain);

        verify(response).sendRedirect("/uPortal/");
    }

    @Test
    public void aFailureInALiveSessionIsRethrown() throws Exception {
        when(request.getSession(false)).thenReturn(session);
        when(session.getCreationTime()).thenReturn(123L);
        final RuntimeException boom = chainThrows(new RuntimeException("a real fault"));

        try {
            filter.doFilterInternal(request, response, chain);
            fail("the failure should have propagated");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
        verify(response, never()).sendRedirect(anyString());
    }

    @Test
    public void aFailureWithNoSessionBeforeTheRequestIsRethrown() throws Exception {
        when(request.getSession(false)).thenReturn(null);
        final RuntimeException boom =
                chainThrows(new IllegalArgumentException("No layout node exists for id: u19l1s7"));

        try {
            filter.doFilterInternal(request, response, chain);
            fail("the failure should have propagated");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
        verify(response, never()).sendRedirect(anyString());
    }

    @Test
    public void aFailureAfterTheResponseIsCommittedIsRethrown() throws Exception {
        when(request.getSession(false)).thenReturn(session);
        when(session.getCreationTime()).thenThrow(new IllegalStateException("invalidated"));
        when(response.isCommitted()).thenReturn(true);
        final RuntimeException boom =
                chainThrows(new RuntimeException("Failed to transform document"));

        try {
            filter.doFilterInternal(request, response, chain);
            fail("the failure should have propagated");
        } catch (RuntimeException e) {
            assertSame(boom, e);
        }
        verify(response, never()).sendRedirect(anyString());
    }
}
