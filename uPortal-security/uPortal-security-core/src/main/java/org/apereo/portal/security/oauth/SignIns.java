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
package org.apereo.portal.security.oauth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;
import org.apereo.portal.url.IPortalRequestUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationListener;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * The sign-ins that the portal's ID tokens belong to. Each session of a signed-in user has a random
 * id, which isn't the session id. The portal puts it into the ID tokens that it issues in the
 * session. They end with it, by a sign-out or a timeout.
 *
 * <p>The ids of ended sign-ins are in a cache region that sends each entry to the other servers of
 * the cluster.
 *
 * @since 6.0
 */
@Component
public final class SignIns implements ApplicationListener<HttpSessionDestroyedEvent> {

    /** The cache region with the ids of the sign-ins that have ended. */
    static final String ENDED_CACHE = SignIns.class.getName() + ".ended";

    private static final String ID_ATTRIBUTE = SignIns.class.getName() + ".id";
    private static final String CURRENT_ATTRIBUTE = SignIns.class.getName() + ".current";

    /** Whose request this is. */
    private record SignIn(@Nullable String id, String username) {}

    private final Cache ended;
    private final IPortalRequestUtils portalRequestUtils;

    @Autowired
    public SignIns(CacheManager cacheManager, IPortalRequestUtils portalRequestUtils) {
        final Cache cache = cacheManager.getCache(ENDED_CACHE);
        if (cache == null) {
            throw new IllegalStateException("There is no cache region " + ENDED_CACHE);
        }
        this.ended = cache;
        this.portalRequestUtils = portalRequestUtils;
    }

    /**
     * Gives a session its id when a user signs in, so that all requests of the session find the
     * same one.
     */
    public void start(HttpSession session) {
        getOrCreateId(session);
    }

    /** Says that the user of this session sent the request. */
    public void setCurrent(HttpServletRequest request, HttpSession session, String username) {
        request.setAttribute(CURRENT_ATTRIBUTE, new SignIn(getOrCreateId(session), username));
    }

    private static String getOrCreateId(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            final String existing = (String) session.getAttribute(ID_ATTRIBUTE);
            if (existing != null) {
                return existing;
            }
            final String id = UUID.randomUUID().toString();
            session.setAttribute(ID_ATTRIBUTE, id);
            return id;
        }
    }

    /**
     * Says that a request has only a token.
     *
     * @param id the sign-in that the token belongs to, or null if there is none
     */
    public void setCurrent(HttpServletRequest request, @Nullable String id, String username) {
        request.setAttribute(CURRENT_ATTRIBUTE, new SignIn(id, username));
    }

    /**
     * The sign-in that a token for this user belongs to. It is known from the start of the request.
     *
     * @return null if the request isn't one of this user, as for a token of an {@link OAuthClient}
     */
    @Nullable String getCurrentId(String username) {
        final SignIn current = getCurrent(username);
        return current == null ? null : current.id();
    }

    private @Nullable SignIn getCurrent(String username) {
        final HttpServletRequest request;
        try {
            request = portalRequestUtils.getCurrentPortalRequest();
        } catch (IllegalStateException e) {
            return null; // Not in a request
        }
        final SignIn current = (SignIn) request.getAttribute(CURRENT_ATTRIBUTE);
        return current != null && current.username().equals(username) ? current : null;
    }

    /** Ends the sign-in of a session, and sends its id to the other servers of the cluster. */
    public void end(HttpSession session) {
        final String id = (String) session.getAttribute(ID_ATTRIBUTE);
        if (id != null) {
            ended.put(id, Boolean.TRUE);
        }
    }

    boolean hasEnded(String id) {
        return ended.get(id) != null;
    }

    @Override
    public void onApplicationEvent(HttpSessionDestroyedEvent event) {
        end(event.getSession());
    }
}
