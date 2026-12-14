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

import java.util.List;
import javax.annotation.PostConstruct;
import net.sf.ehcache.Cache;
import net.sf.ehcache.search.Attribute;
import net.sf.ehcache.search.Query;
import net.sf.ehcache.search.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Finds a person's membership entries with Ehcache 2's search API, through the {@code memberId}
 * attribute that {@link EhcacheMemberIdAttributeExtractor} provides ({@code <searchable>} in
 * ehcache.xml). It goes when the cache provider changes.
 *
 * @since 6.0
 */
@Component
public class EhcacheSearchMembershipCachePurger implements PagsMembershipCachePurger {

    private static final String SEARCH_ATTRIBUTE_NAME = "memberId";

    private Cache membershipCache;

    private Attribute<String> memberIdSearchAttribute;

    @Autowired
    public void setMembershipCache(
            @Qualifier(
                            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.membership")
                    Cache membershipCache) {
        this.membershipCache = membershipCache;
    }

    /**
     * Reads the search attribute once, at startup, as the listener did before. Ehcache throws here
     * when the cache isn't searchable, which stops the portal instead of failing each sign-in.
     */
    @PostConstruct
    public void init() {
        memberIdSearchAttribute = membershipCache.getSearchAttribute(SEARCH_ATTRIBUTE_NAME);
    }

    @Override
    public int purgeMemberships(String personKey) {
        final Query query =
                membershipCache
                        .createQuery()
                        .includeKeys()
                        .addCriteria(memberIdSearchAttribute.eq(personKey))
                        .end();
        final List<Result> queryResults = query.execute().all();
        for (Result r : queryResults) {
            membershipCache.remove(r.getKey());
        }
        return queryResults.size();
    }
}
