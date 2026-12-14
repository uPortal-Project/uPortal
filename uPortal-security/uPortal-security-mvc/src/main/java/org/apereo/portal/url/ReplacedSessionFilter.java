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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Answers a request whose session a sign-in has just replaced, without starting a new session.
 *
 * <p>A sign-in ends the browser's session and sends the cookie of a new one. A request the browser
 * sent before that answer arrived still has the old id. Without this filter the portal starts a
 * guest session for it, and that answer carries a cookie too. The browser keeps the cookie that
 * arrives last, so the user could end up a guest right after signing in, or lose the message of a
 * refused sign-in.
 *
 * <p>This filter answers such a request without a session cookie, so the browser keeps the session
 * of the sign-in:
 *
 * <ul>
 *   <li>A page load (a GET that accepts HTML) is sent once to the same URL, with a marker cookie
 *       that lasts as long as the window. The browser loads the page again with the cookie it has
 *       by then, the one from the sign-in. If the marker is already there, the browser had no newer
 *       cookie the first time either, and the load gets 409, so it can't loop.
 *   <li>Any other request, such as a script's background request, gets 409.
 * </ul>
 *
 * <p>A request that was still running when the sign-in ended its session gets the same answer, at
 * the moment it would start a new session. The request never joins the new session, so whoever knew
 * the old id gains nothing (session fixation).
 *
 * <p>The sign-in records the ids it replaces in {@link ReplacedSessionIds}. The sign-in request
 * itself isn't filtered: it replaces the session on purpose.
 */
@Slf4j
public class ReplacedSessionFilter extends OncePerRequestFilter {

    /** Marks a page load that this filter has already sent back once. */
    static final String RETRY_COOKIE = "org.apereo.portal.SESSION_REPLACED_RETRY";

    private final ReplacedSessionIds replacedSessionIds;

    private String loginPath = "/Login";

    public ReplacedSessionFilter(ReplacedSessionIds replacedSessionIds) {
        this.replacedSessionIds = replacedSessionIds;
    }

    /** The path of the portal's sign-in, which this filter lets through. */
    public void setLoginPath(String loginPath) {
        this.loginPath = loginPath;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestedSessionId() == null
                || loginPath.equals(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        final String requestedSessionId = request.getRequestedSessionId();
        if (!request.isRequestedSessionIdValid()
                && replacedSessionIds.contains(requestedSessionId)) {
            answer(request, response);
            return;
        }
        try {
            filterChain.doFilter(
                    new NoSessionAfterReplacement(request, requestedSessionId), response);
        } catch (ServletException | RuntimeException e) {
            if (!causedBySessionReplaced(e)) {
                throw e;
            }
            if (response.isCommitted()) {
                log.debug("A sign-in replaced the session of a request that has begun its answer");
            } else {
                response.reset();
                answer(request, response);
            }
        }
    }

    private void answer(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        final String samePage = samePage(request);
        if (samePage != null && isPageLoad(request) && !hasRetryCookie(request)) {
            log.debug("Sent a page load with the session id that a sign-in replaced back once");
            response.addCookie(retryCookie(request));
            response.setHeader("Cache-Control", "no-store");
            sendBack(response, samePage);
            return;
        }
        log.debug("Refused a request with the session id that a sign-in replaced");
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write("A sign-in replaced this session. Send the request again.");
    }

    /**
     * The path and query of the request, to load the same page again, or null when that isn't a
     * path on this server: a path that starts with two slashes would leave it.
     */
    private static String samePage(HttpServletRequest request) {
        final String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith("/") || uri.startsWith("//") || uri.startsWith("/\\")) {
            return null;
        }
        final String query = request.getQueryString();
        return query == null ? uri : uri + "?" + query;
    }

    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "The target is the request's own path on this server (samePage)")
    private static void sendBack(HttpServletResponse response, String samePage) throws IOException {
        response.sendRedirect(samePage);
    }

    @SuppressFBWarnings(
            value = "INSECURE_COOKIE",
            justification =
                    "The marker holds no secret: it only stops a second redirect. It must also"
                            + " reach a portal behind a proxy that ends TLS, where the request"
                            + " isn't secure")
    private Cookie retryCookie(HttpServletRequest request) {
        final String contextPath = request.getContextPath();
        final Cookie retry = new Cookie(RETRY_COOKIE, "1");
        retry.setPath(contextPath.isEmpty() ? "/" : contextPath);
        retry.setMaxAge((int) Math.max(1, replacedSessionIds.getWindow().toSeconds()));
        retry.setHttpOnly(true);
        retry.setSecure(request.isSecure());
        return retry;
    }

    private static boolean isPageLoad(HttpServletRequest request) {
        final String accept = request.getHeader("Accept");
        return "GET".equals(request.getMethod()) && accept != null && accept.contains("text/html");
    }

    private static boolean hasRetryCookie(HttpServletRequest request) {
        final Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (RETRY_COOKIE.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean causedBySessionReplaced(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SessionReplacedException) {
                return true;
            }
        }
        return false;
    }

    /** Thrown where a request would start a new session after a sign-in replaced its own. */
    static final class SessionReplacedException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        SessionReplacedException() {
            super("A sign-in replaced the session of this request");
        }
    }

    /** Refuses to start a session for a request whose session a sign-in replaced while it ran. */
    private final class NoSessionAfterReplacement extends HttpServletRequestWrapper {

        private final String requestedSessionId;

        NoSessionAfterReplacement(HttpServletRequest request, String requestedSessionId) {
            super(request);
            this.requestedSessionId = requestedSessionId;
        }

        @Override
        public HttpSession getSession() {
            return getSession(true);
        }

        @Override
        public HttpSession getSession(boolean create) {
            final HttpSession session = super.getSession(false);
            if (session != null || !create) {
                return session;
            }
            if (replacedSessionIds.contains(requestedSessionId)) {
                throw new SessionReplacedException();
            }
            return super.getSession(true);
        }
    }
}
