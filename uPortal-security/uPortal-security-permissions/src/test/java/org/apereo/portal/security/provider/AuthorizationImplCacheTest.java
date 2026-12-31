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
package org.apereo.portal.security.provider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionPolicy;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.portal.utils.cache.CacheFactory;
import org.apereo.portal.utils.cache.RegionTaggedCacheEntryPurger;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Behaviour of AuthorizationImpl's caches: permission checks are cached per principal, owner,
 * activity and target, purged with the user's other entries at logout, and forgotten when a
 * permission is added, removed or updated. (The principal cache is not covered here: creating an
 * AuthorizationPrincipalImpl needs the portal's application context.)
 */
public class AuthorizationImplCacheTest {

    private InvalidatingCacheManager cacheManager;
    private InvalidatingCache permissionCache;
    private InvalidatingCache unblockedGrantCache;
    private InvalidatingCache markerCache;
    private final RegionTaggedCacheEntryPurger purger = new RegionTaggedCacheEntryPurger();
    private AuthorizationImpl authorization;
    private IPermissionStore store;
    private IPermissionPolicy policy;
    private IAuthorizationPrincipal student;

    @BeforeEach
    public void setUp() {
        final List<CacheRegion> regions = new ArrayList<>();
        for (String name :
                new String[] {
                    CacheFactory.PRINCIPAL_CACHE,
                    CacheFactory.ENTITY_PARENTS_CACHE,
                    AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME,
                    AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME,
                    DecisionCacheMarker.CACHE_NAME
                }) {
            regions.add(
                    CacheRegion.named(name)
                            .maximumSize(100)
                            .taggedBy(RegionTaggedCacheEntryPurger::tagsOf)
                            .build());
        }
        cacheManager = new InvalidatingCacheManager(regions, null);
        permissionCache =
                cacheManager.getCache(AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME);
        unblockedGrantCache =
                cacheManager.getCache(
                        AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME);
        markerCache = cacheManager.getCache(DecisionCacheMarker.CACHE_NAME);
        purger.setCacheManager(cacheManager);

        authorization = new AuthorizationImpl();
        authorization.setCacheManager(cacheManager);
        store = mock(IPermissionStore.class);
        authorization.setPermissionStore(store);
        // The permission-set cache needs the portal's entity caching service
        authorization.setCachePermissions(false);

        final IPermissionOwnerDao ownerDao = mock(IPermissionOwnerDao.class);
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getTargetProviderKey()).thenReturn("targets");
        when(ownerDao.getPermissionOwner(anyString())).thenReturn(mock(IPermissionOwner.class));
        when(ownerDao.getPermissionActivity(anyString(), anyString())).thenReturn(activity);
        final IPermissionTargetProvider targetProvider = mock(IPermissionTargetProvider.class);
        when(targetProvider.getTarget(anyString())).thenReturn(mock(IPermissionTarget.class));
        final IPermissionTargetProviderRegistry registry =
                mock(IPermissionTargetProviderRegistry.class);
        when(registry.getTargetProvider("targets")).thenReturn(targetProvider);
        ReflectionTestUtils.setField(authorization, "permissionOwnerDao", ownerDao);
        ReflectionTestUtils.setField(authorization, "targetProviderRegistry", registry);

        policy = mock(IPermissionPolicy.class);
        when(policy.doesPrincipalHavePermission(
                        any(IAuthorizationService.class),
                        any(IAuthorizationPrincipal.class),
                        any(),
                        any(),
                        any()))
                .thenReturn(true);
        student = principal("student");
    }

    @AfterEach
    public void tearDown() {
        cacheManager.close();
    }

    private static IAuthorizationPrincipal principal(String key) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getKey()).thenReturn(key);
        when(principal.getType()).thenReturn((Class) IPerson.class);
        return principal;
    }

    private boolean check(IAuthorizationPrincipal principal, String target) {
        return authorization.doesPrincipalHavePermission(
                principal, "UP_SYSTEM", "VIEW", target, policy);
    }

    private void verifyPolicyCalls(int count) {
        verify(policy, times(count)).doesPrincipalHavePermission(any(), any(), any(), any(), any());
    }

    @Test
    public void permissionChecksAreCached() {
        assertTrue(check(student, "target1"));
        assertTrue(check(principal("student"), "target1"));

        verifyPolicyCalls(1);
        assertEquals(1, permissionCache.getNativeCache().asMap().size());
    }

    /** The old "no" would hide a portlet, and nobody could tell that it isn't certain. */
    @Test
    public void checkWithoutAFailedSourceIsNotCached() {
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenAnswer(
                        i -> {
                            SourceFailures.add("ldap", new IllegalStateException("refused"));
                            return false;
                        })
                .thenReturn(true);

        assertFalse(check(student, "target1"));
        assertEquals(0, permissionCache.getNativeCache().asMap().size());
        assertTrue(check(student, "target1"));
        assertTrue(check(student, "target1"));
        verifyPolicyCalls(2);
    }

    @Test
    public void eachTargetAndPrincipalHasItsOwnEntry() {
        check(student, "target1");
        check(student, "target2");
        check(principal("staff"), "target1");

        verifyPolicyCalls(3);
        assertEquals(3, permissionCache.getNativeCache().asMap().size());
    }

    @Test
    public void logoutPurgeEvictsOnlyThatUsersChecks() {
        check(student, "target1");
        check(principal("staff"), "target1");

        purger.purgeCacheEntries(UsernameTaggedCacheEntryPurger.createCacheEntryTag("student"));
        check(student, "target1");
        check(principal("staff"), "target1");

        verifyPolicyCalls(3);
    }

    private static IPermission[] changed() {
        return new IPermission[] {mock(IPermission.class)};
    }

    @Test
    public void grantIsSeenByTheNextCheck() {
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenReturn(false, true);
        assertFalse(check(student, "target1"));

        authorization.addPermissions(changed());

        assertTrue(check(student, "target1"));
        // The change removed the marker: the next decision is cached again all the same
        assertTrue(check(student, "target1"));
        verifyPolicyCalls(2);
    }

    @Test
    public void revocationIsSeenByTheNextCheck() {
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenReturn(true, false);
        assertTrue(check(student, "target1"));

        authorization.removePermissions(changed());

        assertFalse(check(student, "target1"));
        assertFalse(check(student, "target1"));
        verifyPolicyCalls(2);
    }

    @Test
    public void updateIsSeenByTheNextCheck() {
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenReturn(true, false);
        assertTrue(check(student, "target1"));

        authorization.updatePermissions(changed());

        assertFalse(check(student, "target1"));
        assertFalse(check(student, "target1"));
        verifyPolicyCalls(2);
    }

    @Test
    public void checksAreCachedAgainOnceTheMarkerIsGone() {
        check(student, "target1");
        // As when the cache pushed the marker out
        markerCache.evict(DecisionCacheMarker.KEY);

        check(student, "target1");
        check(student, "target1");

        verifyPolicyCalls(2);
    }

    @Test
    public void removingTheMarkerIsEnoughToForgetADecision() {
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenReturn(true, false);
        assertTrue(check(student, "target1"));

        // All that another node has to receive of a change
        markerCache.evict(DecisionCacheMarker.KEY);

        assertEquals(
                1, permissionCache.getNativeCache().asMap().size(), "the old entry is still there");
        assertFalse(check(student, "target1"));
    }

    @Test
    public void aChangeThatFailsInTheStoreForgetsTheDecisionsToo() {
        // The store may have written some of the permissions before it failed
        final IPermission[] permissions = changed();
        final RuntimeException failure = new IllegalStateException("the store failed");
        doThrow(failure).when(store).add(permissions);
        doThrow(failure).when(store).delete(permissions);
        doThrow(failure).when(store).update(permissions);
        final List<Runnable> changes =
                Arrays.asList(
                        () -> authorization.addPermissions(permissions),
                        () -> authorization.removePermissions(permissions),
                        () -> authorization.updatePermissions(permissions));
        int policyCalls = 0;
        for (Runnable change : changes) {
            check(student, "target1");
            verifyPolicyCalls(++policyCalls);

            assertSame(failure, assertThrows(IllegalStateException.class, change::run));

            assertNull(markerCache.get(DecisionCacheMarker.KEY));
        }
    }

    @Test
    public void aChangeForgetsTheChecksOfEveryPrincipal() {
        // A grant to a group reaches its members: their cached checks must go too
        check(student, "target1");
        check(principal("staff"), "target1");
        unblockedGrantCache.put("unblocked-grant", Boolean.FALSE);

        authorization.addPermissions(changed());

        assertEquals(0, permissionCache.getNativeCache().asMap().size());
        assertEquals(0, unblockedGrantCache.getNativeCache().asMap().size());
    }
}
