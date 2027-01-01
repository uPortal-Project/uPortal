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
package org.apereo.portal.spring.security.preauth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.provider.BasePersonManager;
import org.jspecify.annotations.Nullable;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

/**
 * A request whose user comes from a bearer token. Its session lasts for this request only: the
 * servlet container doesn't know it, and the browser gets no cookie for it. The session that the
 * browser has, if any, stays as it is.
 */
final class TokenRequest extends HttpServletRequestWrapper {

    private static final Set<String> USER_ATTRIBUTES =
            Collections.unmodifiableSet(
                    new HashSet<>(
                            Arrays.asList(
                                    BasePersonManager.TOKEN_USERNAME_ATTRIBUTE,
                                    IPersonManager.PERSON_SESSION_KEY,
                                    HttpSessionSecurityContextRepository
                                            .SPRING_SECURITY_CONTEXT_KEY)));

    private final String username;
    private final HttpSession session;

    /**
     * @param username the user that the token names
     * @param secondsLeft how long the token is valid
     */
    TokenRequest(HttpServletRequest request, String username, int secondsLeft) {
        super(request);
        this.username = username;
        this.session = new RequestSession(secondsLeft);
        this.session.setAttribute(BasePersonManager.TOKEN_USERNAME_ATTRIBUTE, username);
    }

    String getUsername() {
        return username;
    }

    /**
     * Whether the session has more than its user. Each part of the portal that keeps something for
     * a session, such as the content of a portlet, stores at least the user's layout in it.
     */
    boolean isSessionUsed() {
        for (String name : Collections.list(session.getAttributeNames())) {
            if (!USER_ATTRIBUTES.contains(name)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public HttpSession getSession() {
        return session;
    }

    @Override
    public HttpSession getSession(boolean create) {
        return session;
    }

    @Override
    public String changeSessionId() {
        return session.getId();
    }

    @Override
    public @Nullable String getRequestedSessionId() {
        return null;
    }

    @Override
    public boolean isRequestedSessionIdValid() {
        return false;
    }

    @Override
    public boolean isRequestedSessionIdFromCookie() {
        return false;
    }

    @Override
    public boolean isRequestedSessionIdFromURL() {
        return false;
    }

    /** Threads that render portlets use it at the same time. */
    private final class RequestSession implements HttpSession {

        private final String id = UUID.randomUUID().toString();
        private final long creationTime = System.currentTimeMillis();
        private final Map<String, Object> attributes = new ConcurrentHashMap<>();
        private volatile int maxInactiveInterval;

        RequestSession(int maxInactiveInterval) {
            this.maxInactiveInterval = maxInactiveInterval;
        }

        @Override
        public long getCreationTime() {
            return creationTime;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public long getLastAccessedTime() {
            return creationTime;
        }

        @Override
        public jakarta.servlet.ServletContext getServletContext() {
            return TokenRequest.this.getServletContext();
        }

        @Override
        public void setMaxInactiveInterval(int interval) {
            maxInactiveInterval = interval;
        }

        @Override
        public int getMaxInactiveInterval() {
            return maxInactiveInterval;
        }

        @Override
        public @Nullable Object getAttribute(String name) {
            return attributes.get(name);
        }

        @Override
        public Enumeration<String> getAttributeNames() {
            return Collections.enumeration(attributes.keySet());
        }

        @Override
        public void setAttribute(String name, @Nullable Object value) {
            if (value == null) {
                removeAttribute(name);
                return;
            }
            final Object before = attributes.put(name, value);
            if (before != value) {
                if (value instanceof HttpSessionBindingListener) {
                    ((HttpSessionBindingListener) value)
                            .valueBound(new HttpSessionBindingEvent(this, name, value));
                }
                unbound(name, before);
            }
        }

        @Override
        public void removeAttribute(String name) {
            unbound(name, attributes.remove(name));
        }

        private void unbound(String name, @Nullable Object value) {
            if (value instanceof HttpSessionBindingListener) {
                ((HttpSessionBindingListener) value)
                        .valueUnbound(new HttpSessionBindingEvent(this, name, value));
            }
        }

        @Override
        public void invalidate() {
            attributes.keySet().forEach(this::removeAttribute);
        }

        @Override
        public boolean isNew() {
            return true;
        }
    }
}
