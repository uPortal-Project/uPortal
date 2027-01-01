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

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.apereo.portal.UserRemovedEvent;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.utils.cache.CacheLookup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.event.EventListener;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends the sessions of a user who was removed from the portal, at the next request of each. The
 * portal can't render a page for such a session, because the layout has no user. The request goes
 * on without a session, as a guest's.
 *
 * <p>The cache holds the ids of the removed users and copies them to the other servers that run
 * then. A person who comes back under the same name gets a new id, so their new session stays.
 */
@Slf4j
public class RemovedUserSessionFilter extends OncePerRequestFilter {

    static final String CACHE_NAME =
            "org.apereo.portal.url.RemovedUserSessionFilter.removedUserIds";

    private Cache removedUserIds;
    private IdentitySwapperManager identitySwapperManager;

    @Autowired
    public void setIdentitySwapperManager(IdentitySwapperManager identitySwapperManager) {
        this.identitySwapperManager = identitySwapperManager;
    }

    @Autowired
    public void setCacheManager(CacheManager cacheManager) {
        this.removedUserIds = CacheLookup.requireCache(cacheManager, CACHE_NAME);
    }

    @EventListener
    public void onUserRemoved(UserRemovedEvent event) {
        final Integer userId = event.getUserId();
        if (userId != null) {
            removedUserIds.put(userId, Boolean.TRUE);
        }
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        final HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                if (isOfRemovedUser(session)) {
                    log.info("Ended the session of a user who was removed");
                    session.invalidate();
                }
            } catch (IllegalStateException e) {
                log.debug("Another request has ended the session", e);
            }
        }
        chain.doFilter(request, response);
    }

    private boolean isOfRemovedUser(HttpSession session) {
        if (session.getAttribute(IPersonManager.PERSON_SESSION_KEY) instanceof IPerson person
                && removedUserIds.get(person.getID()) != null) {
            return true;
        }
        // Someone who acts as another user
        final Integer originalUserId = identitySwapperManager.getOriginalUserId(session);
        return originalUserId != null && removedUserIds.get(originalUserId) != null;
    }
}
