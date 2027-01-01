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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.cache.RegionTaggedCacheEntryPurger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * After a person signs in, their cached PAGS membership decisions are gone and other people's stay.
 * The test goes through {@link PagsMembershipCachePurger}, so it carries over to another
 * implementation of the purge.
 */
public class PagsMembershipCachePurgeTest {

    private static final String CACHE_NAME =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.membership";

    private InvalidatingCacheManager cacheManager;
    private InvalidatingCache membershipCache;
    private final PagsMembershipCacheAuthenticationListener listener =
            new PagsMembershipCacheAuthenticationListener();

    @BeforeEach
    public void setUp() {
        cacheManager =
                new InvalidatingCacheManager(
                        Collections.singletonList(
                                CacheRegion.named(CACHE_NAME)
                                        .maximumSize(100)
                                        .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                                        .build()),
                        null);
        membershipCache = cacheManager.getCache(CACHE_NAME);

        final TaggedMembershipCachePurger purger = new TaggedMembershipCachePurger();
        purger.setCacheManager(cacheManager);
        listener.setMembershipCachePurger(purger);
    }

    @AfterEach
    public void tearDown() {
        cacheManager.close();
    }

    @Test
    public void signInPurgesOnlyThatPersonsMemberships() {
        final MembershipCacheKey studentInA = key("pags.A", "student");
        final MembershipCacheKey studentInB = key("pags.B", "student");
        final MembershipCacheKey facultyInA = key("pags.A", "faculty");
        membershipCache.put(studentInA, Boolean.TRUE);
        membershipCache.put(studentInB, Boolean.FALSE);
        membershipCache.put(facultyInA, Boolean.TRUE);

        listener.userAuthenticated(person("student"));

        assertNull(membershipCache.get(studentInA));
        assertNull(membershipCache.get(studentInB));
        assertNotNull(membershipCache.get(facultyInA));
        assertEquals(1, membershipCache.getNativeCache().asMap().size());
    }

    @Test
    public void signInWithNothingCachedIsHarmless() {
        listener.userAuthenticated(person("guest"));
        assertEquals(0, membershipCache.getNativeCache().asMap().size());
    }

    @Test
    public void cacheWithoutTagsFailsAtStartup() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        // Without "tagged" the portal stops at startup, not at each sign-in
                        new TaggedMembershipCachePurger()
                                .setCacheManager(
                                        new InvalidatingCacheManager(
                                                Collections.singletonList(
                                                        CacheRegion.named(CACHE_NAME)
                                                                .maximumSize(100)
                                                                .build()),
                                                null)));
    }

    private static MembershipCacheKey key(String groupKey, String personKey) {
        return new MembershipCacheKey(
                new EntityIdentifier(groupKey, IEntityGroup.class),
                new EntityIdentifier(personKey, IPerson.class));
    }

    private static IPerson person(String userName) {
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn(userName);
        when(person.getEntityIdentifier())
                .thenReturn(new EntityIdentifier(userName, IPerson.class));
        return person;
    }
}
