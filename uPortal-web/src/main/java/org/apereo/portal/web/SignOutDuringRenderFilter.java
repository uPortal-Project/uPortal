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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sends a portal page request to the portal home when a sign-out of its own session lands while the
 * request is still being served, instead of letting it answer 500 (MOD-I553).
 *
 * <p>A sign-out in one tab invalidates the session its other tabs share. A page request already in
 * flight on that session then fails once the layout is gone, either while the URL is canonicalized
 * ({@code UrlCanonicalizingFilter}: "No layout node exists for id ...") or while the page is
 * rendered (the theme's XSLT: "No parent IPortletEntity found ..."). Mapped directly before {@code
 * urlCanonicalizingFilter} on the rendering servlet, this filter wraps both, so either failure ends
 * where a request made just after the sign-out ends: the portal home. A GET and a POST are both
 * redirected to the home page; after a POST the browser then loads the home page with a GET.
 *
 * <p>Only a request that held a session before it ran, and whose same session has since ended, is
 * redirected, and only while the response is uncommitted. A request with no prior session (a
 * guest's first visit makes a new one during the request) or with a session that is still live has
 * its failure rethrown unchanged, so a real fault still surfaces and is logged once by {@code
 * ExceptionLoggingFilter} outside this filter. The redirected request's successor carries no
 * session or a new one, so this cannot fire twice for the same ended session.
 *
 * <p>Limitation: with a distributed session store (Spring Session) a sign-out that arrives on
 * another request or node is not seen by this request's own copy of the session, so the failure
 * there is still a 500.
 */
public class SignOutDuringRenderFilter extends OncePerRequestFilter {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Override
    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "The target is the context path, which the deployment sets")
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        final HttpSession session = request.getSession(false);
        try {
            chain.doFilter(request, response);
        } catch (Exception e) {
            if (!response.isCommitted() && sessionEnded(session)) {
                logger.info(
                        "A sign-out ended the session while its page was being served; sending the user to the portal home. The failure is logged at DEBUG.");
                logger.debug("The failure that followed the sign-out", e);
                response.sendRedirect(request.getContextPath() + "/");
                return;
            }
            if (e instanceof RuntimeException) {
                throw (RuntimeException) e;
            }
            if (e instanceof ServletException) {
                throw (ServletException) e;
            }
            if (e instanceof IOException) {
                throw (IOException) e;
            }
            throw new ServletException(e);
        }
    }

    /**
     * Whether {@code session} was a live session that has since ended. A null session (no session
     * before the request) is not the sign-out race; a session that still answers {@code
     * getCreationTime()} is live.
     */
    private static boolean sessionEnded(HttpSession session) {
        if (session == null) {
            return false;
        }
        try {
            session.getCreationTime();
            return false;
        } catch (IllegalStateException alreadyInvalidated) {
            return true;
        }
    }
}
