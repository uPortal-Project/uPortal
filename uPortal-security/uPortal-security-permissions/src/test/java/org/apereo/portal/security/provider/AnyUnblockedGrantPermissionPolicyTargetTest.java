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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.EntityTargetProviderImpl;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;

/** Which target stands for all targets of a type, with the types that the provider gives. */
public class AnyUnblockedGrantPermissionPolicyTargetTest {

    private static final String GROUP = "local.35";
    private static final String CATEGORY = "local.25";

    @Test
    public void aCategoryIsOneOfAllCategories() {
        for (final String[] types : new String[][] {{"group", "category"}, {"category", "group"}}) {
            assertTrue(isGranted(CATEGORY, IPermission.ALL_CATEGORIES_TARGET, types));
            assertFalse(isGranted(CATEGORY, IPermission.ALL_GROUPS_TARGET, types));
            assertTrue(isGranted(GROUP, IPermission.ALL_GROUPS_TARGET, types));
            assertFalse(isGranted(GROUP, IPermission.ALL_CATEGORIES_TARGET, types));
        }
    }

    /** Whoever asks again after a source of groups is back gets the right answer. */
    @Test
    public void anAnswerWithoutAFailedSourceIsNotCached() {
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn("UP_PORTLET_SUBSCRIBE");
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getFname()).thenReturn("SUBSCRIBE");
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        when(owners.getPermissionActivity(any(), any())).thenReturn(activity);
        final IAuthorizationPrincipal amy = mock(IAuthorizationPrincipal.class);
        when(amy.getKey()).thenReturn("amy");
        when(amy.getPrincipalString()).thenReturn("2.amy");
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getParentGroups())
                .thenAnswer(
                        i -> {
                            SourceFailures.add("ldap", new IllegalStateException("refused"));
                            return Set.of();
                        });
        final IAuthorizationService service = mock(IAuthorizationService.class);
        when(service.getGroupMember(amy)).thenReturn(member);
        when(service.getPermissionsForPrincipal(any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        final IPermissionTarget target = mock(IPermissionTarget.class);
        when(target.getKey()).thenReturn("PORTLET_ID.42");
        when(target.getTargetType()).thenReturn(IPermissionTarget.TargetType.PORTLET);
        final AnyUnblockedGrantPermissionPolicy policy = new AnyUnblockedGrantPermissionPolicy();
        policy.setCacheManager(new ConcurrentMapCacheManager());
        final ConcurrentMapCache grants = new ConcurrentMapCache("grants");
        policy.setHasUnblockedGrantCache(grants);
        ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget(any())).thenReturn(target);
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        when(providers.getTargetProvider(any())).thenReturn(provider);
        ReflectionTestUtils.setField(policy, "targetProviderRegistry", providers);

        assertFalse(policy.doesPrincipalHavePermission(service, amy, owner, activity, target));
        assertTrue(grants.getNativeCache().isEmpty());
    }

    /** Whether someone with a permission on {@code granted} only has it on {@code key}. */
    private static boolean isGranted(String key, String granted, String... types) {
        final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
        final IEntityGroup group = mock(IEntityGroup.class);
        when(groupListHelper.getEntityType(group))
                .thenReturn(key.equals(CATEGORY) ? EntityEnum.CATEGORY : EntityEnum.GROUP);
        final JsonEntityBean bean = new JsonEntityBean();
        bean.setId(key);
        when(groupListHelper.getEntity(anyString(), eq(key), anyBoolean())).thenReturn(bean);
        final EntityTargetProviderImpl provider =
                new EntityTargetProviderImpl(new LinkedHashSet<>(Arrays.asList(types)));
        provider.setGroupListHelper(groupListHelper);
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        when(providers.getTargetProvider(any())).thenReturn(provider);

        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn("UP_GROUPS");
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getFname()).thenReturn("VIEW_GROUP");
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        // The same activity, so that the policy doesn't ask for all permissions first
        when(owners.getPermissionActivity(any(), any())).thenReturn(activity);

        final IAuthorizationPrincipal amy = mock(IAuthorizationPrincipal.class);
        when(amy.getKey()).thenReturn("amy");
        when(amy.getPrincipalString()).thenReturn("2.amy");
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getParentGroups()).thenReturn(Set.of());
        final IPermission permission = mock(IPermission.class);
        when(permission.getType()).thenReturn(IPermission.PERMISSION_TYPE_GRANT);
        final IAuthorizationService service = mock(IAuthorizationService.class);
        when(service.getGroupMember(amy)).thenReturn(member);
        when(service.getPermissionsForPrincipal(any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        when(service.getPermissionsForPrincipal(any(), any(), any(), eq(granted)))
                .thenReturn(new IPermission[] {permission});

        final AnyUnblockedGrantPermissionPolicy policy = new AnyUnblockedGrantPermissionPolicy();
        policy.setCacheManager(new ConcurrentMapCacheManager());
        ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(policy, "targetProviderRegistry", providers);
        try (MockedStatic<GroupService> groupService = mockStatic(GroupService.class)) {
            groupService.when(() -> GroupService.findGroup(key)).thenReturn(group);
            return policy.doesPrincipalHavePermission(
                    service, amy, owner, activity, provider.getTarget(key));
        }
    }
}
