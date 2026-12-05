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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import net.sf.ehcache.CacheException;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.SearchAttribute;
import net.sf.ehcache.config.Searchable;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.security.IPerson;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.ehcache.EhCacheCache;

/**
 * After a person signs in, their cached PAGS membership decisions are gone and other people's stay.
 * The test goes through {@link PagsMembershipCachePurger}, so it carries over to another
 * implementation of the purge.
 */
public class PagsMembershipCachePurgeTest {

    private static final String CACHE_NAME =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.membership";

    private CacheManager ehcacheManager;
    private Cache membershipCache;
    private final PagsMembershipCacheAuthenticationListener listener =
            new PagsMembershipCacheAuthenticationListener();

    @Before
    public void setUp() {
        ehcacheManager =
                new CacheManager(
                        new Configuration()
                                .name("PagsMembershipCachePurgeTest")
                                .defaultCache(new CacheConfiguration("default", 10)));
        // As in ehcache.xml: searchable by the member's key
        ehcacheManager.addCache(
                new net.sf.ehcache.Cache(
                        new CacheConfiguration(CACHE_NAME, 100)
                                .searchable(
                                        new Searchable()
                                                .searchAttribute(
                                                        new SearchAttribute()
                                                                .name("memberId")
                                                                .className(
                                                                        EhcacheMemberIdAttributeExtractor
                                                                                .class
                                                                                .getName())))));
        final net.sf.ehcache.Cache nativeCache = ehcacheManager.getCache(CACHE_NAME);
        // The store writes through Spring's cache API
        membershipCache = new EhCacheCache(nativeCache);

        final EhcacheSearchMembershipCachePurger purger = new EhcacheSearchMembershipCachePurger();
        purger.setMembershipCache(nativeCache);
        purger.init();
        listener.setMembershipCachePurger(purger);
    }

    @After
    public void tearDown() {
        ehcacheManager.shutdown();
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
        assertEquals(1, ehcacheManager.getCache(CACHE_NAME).getSize());
    }

    @Test
    public void signInWithNothingCachedIsHarmless() {
        listener.userAuthenticated(person("guest"));
        assertEquals(0, ehcacheManager.getCache(CACHE_NAME).getSize());
    }

    @Test(expected = CacheException.class)
    public void cacheWithoutSearchFailsAtStartup() {
        // Without <searchable> in ehcache.xml the portal stops at startup, not at each sign-in
        ehcacheManager.addCache("plain");
        final EhcacheSearchMembershipCachePurger purger = new EhcacheSearchMembershipCachePurger();
        purger.setMembershipCache(ehcacheManager.getCache("plain"));
        purger.init();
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
