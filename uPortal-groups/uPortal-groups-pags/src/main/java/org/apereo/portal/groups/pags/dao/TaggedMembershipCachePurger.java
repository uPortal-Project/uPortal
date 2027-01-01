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

import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.utils.cache.CacheLookup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Finds a person's membership entries by the tag that {@link MembershipCacheKey} gives them.
 *
 * @since 6.0
 */
@Component
public class TaggedMembershipCachePurger implements PagsMembershipCachePurger {

    static final String MEMBERSHIP_CACHE_NAME =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.membership";

    private InvalidatingCache membershipCache;

    @Autowired
    public void setCacheManager(InvalidatingCacheManager cacheManager) {
        membershipCache =
                (InvalidatingCache) CacheLookup.requireCache(cacheManager, MEMBERSHIP_CACHE_NAME);
        if (membershipCache.getRegion().getTagger() == null) {
            throw new IllegalStateException(
                    "Cache '" + MEMBERSHIP_CACHE_NAME + "' needs the setting 'tagged'");
        }
    }

    @Override
    public int purgeMemberships(String personKey) {
        return membershipCache.evictTagged(MembershipCacheKey.memberTag(personKey));
    }
}
