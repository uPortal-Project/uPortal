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
package org.apereo.portal.layout.dlm;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.cache.RegionTaggedCacheEntryPurger;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Behaviour of the layout cache with the tags cache-regions.properties gives it: hits keyed by
 * username and profile, eviction when a layout changes, and the logout purge.
 */
public class LayoutCachingServiceTest {

    private InvalidatingCacheManager cacheManager;
    private InvalidatingCache cache;
    private final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
    private LayoutCachingService service;

    @BeforeEach
    public void setUp() {
        cacheManager =
                new InvalidatingCacheManager(
                        Arrays.asList(
                                region(LayoutCachingService.LAYOUT_CACHE_NAME),
                                region(LayoutCachingService.INCOMPLETE_LAYOUT_CACHE_NAME)),
                        null);
        cache = cacheManager.getCache(LayoutCachingService.LAYOUT_CACHE_NAME);
        purger.setCacheManager(cacheManager);

        service = new LayoutCachingService();
        service.setCacheManager(cacheManager);
    }

    private static CacheRegion region(String name) {
        return CacheRegion.named(name)
                .maximumSize(100)
                .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                .build();
    }

    @AfterEach
    public void tearDown() {
        cacheManager.close();
    }

    private static IPerson person(String userName) {
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn(userName);
        return person;
    }

    private static IUserProfile profile(int id) {
        final IUserProfile profile = mock(IUserProfile.class);
        when(profile.getProfileId()).thenReturn(id);
        return profile;
    }

    @Test
    public void cachedLayoutIsFoundForAnEqualUserAndProfile() {
        final DistributedUserLayout layout = new DistributedUserLayout(null);
        service.cacheLayout(person("student"), profile(1), layout);

        assertSame(layout, service.getCachedLayout(person("student"), profile(1)));
        assertNull(service.getCachedLayout(person("student"), profile(2)));
        assertNull(service.getCachedLayout(person("staff"), profile(1)));
    }

    /** In a cache with a shorter time to live. */
    @Test
    public void incompleteLayoutReplacesAndIsReplaced() {
        final DistributedUserLayout complete = new DistributedUserLayout(null);
        final DistributedUserLayout incomplete =
                new DistributedUserLayout(null, null, null, false, true);
        service.cacheLayout(person("student"), profile(1), complete);

        service.cacheLayout(person("student"), profile(1), incomplete);
        assertSame(incomplete, service.getCachedLayout(person("student"), profile(1)));
        assertEquals(0, cache.getNativeCache().asMap().size());

        service.cacheLayout(person("student"), profile(1), complete);
        assertSame(complete, service.getCachedLayout(person("student"), profile(1)));

        service.cacheLayout(person("student"), profile(1), incomplete);
        service.removeCachedLayout(person("student"), profile(1));
        assertNull(service.getCachedLayout(person("student"), profile(1)));
    }

    @Test
    public void removeCachedLayoutEvictsOnlyThatLayout() {
        service.cacheLayout(person("student"), profile(1), new DistributedUserLayout(null));
        service.cacheLayout(person("student"), profile(2), new DistributedUserLayout(null));

        service.removeCachedLayout(person("student"), profile(1));

        assertNull(service.getCachedLayout(person("student"), profile(1)));
        assertEquals(1, cache.getNativeCache().asMap().size());
    }

    @Test
    public void logoutPurgeEvictsTheUsersLayouts() {
        service.cacheLayout(person("student"), profile(1), new DistributedUserLayout(null));
        service.cacheLayout(person("student"), profile(2), new DistributedUserLayout(null));
        final DistributedUserLayout staffLayout = new DistributedUserLayout(null);
        service.cacheLayout(person("staff"), profile(1), staffLayout);

        final int purged =
                purger.purgeCacheEntries(
                        UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));

        assertEquals(2, purged);
        assertNull(service.getCachedLayout(person("student"), profile(1)));
        assertSame(staffLayout, service.getCachedLayout(person("staff"), profile(1)));
    }

    @Test
    public void missingLayoutCacheFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new LayoutCachingService()
                                .setCacheManager(
                                        new InvalidatingCacheManager(
                                                Collections.emptyList(), null)));
    }
}
