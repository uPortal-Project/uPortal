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
package org.apereo.portal.persondir;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.utils.SourceFailures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * When collecting attributes for the current logged in user, indicates whether the user is
 * impersonating or not. Provides no information about users other than the current logged in user,
 * and none without a request. The answer belongs to the session, so it must not go through a cache
 * that other requests read.
 */
public class ImpersonationStatusPersonAttributeDao implements PersonAttributeSource {

    private static final String IMPERSONATING_ATTRIBUTE_NAME = "impersonating";

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Autowired() private IPortalRequestUtils portalRequestUtils;

    @Autowired() private IPersonManager personManager;

    // Lazy, because it needs the authorization service, and that needs the portal's attribute
    // source
    @Autowired() @Lazy private IdentitySwapperManager identitySwapperManager;

    @Override
    public PersonAttributes getPerson(String username) {
        try {
            return getStatus(username);
        } catch (RuntimeException e) {
            if (RequestContextHolder.getRequestAttributes() == null) {
                logger.debug("No request, so there is no current user");
                return null;
            }
            // The other sources are asked without this one. Nobody may cache what follows from that
            SourceFailures.add(IMPERSONATING_ATTRIBUTE_NAME, e);
            throw e;
        }
    }

    private PersonAttributes getStatus(String username) {
        final HttpServletRequest req = portalRequestUtils.getCurrentPortalRequest();
        final IPerson person = personManager.getPerson(req);
        if (person == null) {
            throw new IllegalStateException("The request has no user");
        }
        if (!username.equals(person.getUserName())) {
            return null;
        }
        final String value = identitySwapperManager.isImpersonating(req) ? "true" : "false";
        logger.debug("The current user '{}' has impersonating={}", username, value);
        return new SimplePersonAttributes(
                username, Map.of(IMPERSONATING_ATTRIBUTE_NAME, List.of(value)));
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return PeopleFound.nobody();
    }

    @Override
    public Set<String> getAttributeNames() {
        return Collections.emptySet();
    }

    @Override
    public Set<String> getSearchableNames() {
        return Collections.emptySet();
    }
}
