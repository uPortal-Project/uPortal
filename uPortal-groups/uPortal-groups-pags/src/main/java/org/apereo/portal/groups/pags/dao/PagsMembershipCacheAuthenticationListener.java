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
package org.apereo.portal.groups.pags.dao;

import org.apereo.portal.groups.ParentGroupsCacheGuard;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.IAuthenticationListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Responsible for flushing PAGS membership-related cache entries when a user authenticates so they
 * can be evaluated afresh. Users may have different attributes -- and therefore different PAGS
 * affiliations -- based on information passed to the authentication process.
 *
 * @since 5.0
 */
@Component
@Order(0)
public class PagsMembershipCacheAuthenticationListener implements IAuthenticationListener {

    private PagsMembershipCachePurger membershipCachePurger;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Autowired
    public void setMembershipCachePurger(PagsMembershipCachePurger membershipCachePurger) {
        this.membershipCachePurger = membershipCachePurger;
    }

    @Override
    public void userAuthenticated(IPerson user) {

        /*
         * Used to log the time it takes to complete this operation;  the author
         * has some anxiety about running time with large numbers of elements in
         * the cache.
         */
        final long timestamp = System.currentTimeMillis();

        ParentGroupsCacheGuard.memberChanged(user.getEntityIdentifier().getKey(), () -> {});
        final int purged =
                membershipCachePurger.purgeMemberships(user.getEntityIdentifier().getKey());

        logger.debug(
                "Purged {} PAGS membership cache entries for authenticated user '{}' in {}ms",
                purged,
                user.getUserName(),
                Long.toBinaryString(System.currentTimeMillis() - timestamp));
    }
}
