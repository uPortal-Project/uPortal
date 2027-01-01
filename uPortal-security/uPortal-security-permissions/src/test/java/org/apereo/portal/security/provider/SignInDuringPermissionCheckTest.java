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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.ParentGroupsCacheGuard;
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
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * After a sign-in, a permission of the person is worked out from the groups that they have now,
 * also with another check under way.
 */
public class SignInDuringPermissionCheckTest {

    private final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
    private final IPermissionTargetProviderRegistry providers =
            mock(IPermissionTargetProviderRegistry.class);
    private final IPermissionOwner owner = mock(IPermissionOwner.class);
    private final IPermissionActivity activity = mock(IPermissionActivity.class);
    private final IPermissionTarget target = mock(IPermissionTarget.class);
    private final IAuthorizationPrincipal amy = mock(IAuthorizationPrincipal.class);
    private final ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager();

    @BeforeEach
    public void setUp() {
        when(owner.getFname()).thenReturn("UP_SYSTEM");
        when(activity.getFname()).thenReturn("ALL_PERMISSIONS");
        when(activity.getTargetProviderKey()).thenReturn("targets");
        when(target.getKey()).thenReturn("ALL");
        when(target.getTargetType()).thenReturn(IPermissionTarget.TargetType.PORTLET);
        when(owners.getPermissionOwner(any())).thenReturn(owner);
        when(owners.getPermissionActivity(any(String.class), any())).thenReturn(activity);
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget(any())).thenReturn(target);
        when(providers.getTargetProvider(any())).thenReturn(provider);
        when(amy.getKey()).thenReturn("amy");
        when(amy.getPrincipalString()).thenReturn("2.amy");
        when(amy.getType()).thenReturn((Class) IPerson.class);
    }

    /** What the listeners do, and then the purge of the entries with the user's name. */
    private void signIn() {
        ParentGroupsCacheGuard.memberChanged("amy", () -> {});
        caches.getCache(AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME).clear();
        caches.getCache(AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME).clear();
    }

    @Test
    public void thePolicyDoesntStoreAnAnswerFromBefore() {
        final IEntityGroup payroll = mock(IEntityGroup.class);
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getParentGroups())
                .thenAnswer(
                        call -> {
                            signIn();
                            return Collections.singleton(payroll);
                        })
                .thenReturn(Collections.emptySet());
        final IAuthorizationPrincipal group = mock(IAuthorizationPrincipal.class);
        when(group.getKey()).thenReturn("pags.Payroll");
        when(group.getPrincipalString()).thenReturn("3.pags.Payroll");
        when(group.getType()).thenReturn((Class) IEntityGroup.class);
        when(group.isGroup()).thenReturn(true);
        final IPermission grant = mock(IPermission.class);
        when(grant.getType()).thenReturn(IPermission.PERMISSION_TYPE_GRANT);
        final IAuthorizationService service = mock(IAuthorizationService.class);
        when(service.getGroupMember(amy)).thenReturn(member);
        when(service.newPrincipal(payroll)).thenReturn(group);
        when(service.getPermissionsForPrincipal(any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        when(service.getPermissionsForPrincipal(eq(group), any(), any(), any()))
                .thenReturn(new IPermission[] {grant});
        final AnyUnblockedGrantPermissionPolicy policy = new AnyUnblockedGrantPermissionPolicy();
        policy.setCacheManager(caches);
        ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(policy, "targetProviderRegistry", providers);

        assertTrue(policy.doesPrincipalHavePermission(service, amy, owner, activity, target));
        assertFalse(policy.doesPrincipalHavePermission(service, amy, owner, activity, target));
    }

    @Test
    public void theServiceDoesntStoreAnAnswerFromBefore() {
        final IPermissionPolicy policy = mock(IPermissionPolicy.class);
        when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenAnswer(
                        call -> {
                            signIn();
                            return true;
                        })
                .thenReturn(false);
        final AuthorizationImpl service = new AuthorizationImpl();
        service.setCacheManager(caches);
        ReflectionTestUtils.setField(service, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(service, "targetProviderRegistry", providers);

        assertTrue(service.doesPrincipalHavePermission(amy, "UP_SYSTEM", "VIEW", "ALL", policy));
        assertFalse(service.doesPrincipalHavePermission(amy, "UP_SYSTEM", "VIEW", "ALL", policy));
    }
}
