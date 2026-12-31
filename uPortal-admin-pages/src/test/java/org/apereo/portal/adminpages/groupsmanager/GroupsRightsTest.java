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
package org.apereo.portal.adminpages.groupsmanager;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Set;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.EntityTargetProviderImpl;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.provider.AnyUnblockedGrantPermissionPolicy;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The page with the portal's own permission policy, and rights on all targets of one type. */
public class GroupsRightsTest {

    private static final String GROUP = "local.14";
    private static final String CATEGORY = "local.25";
    private static final String URL = "/uPortal/admin/groups-manager/group";

    private final IAuthorizationService service = mock(IAuthorizationService.class);
    private final AnyUnblockedGrantPermissionPolicy policy =
            new AnyUnblockedGrantPermissionPolicy();
    private final EntityTargetProviderImpl targets =
            new EntityTargetProviderImpl(Set.of("group", "category"));
    private final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
    private GroupsManagerTestSupport groups;
    private MockedStatic<GroupService> groupService;

    @BeforeEach
    public void setUp() throws Exception {
        groups = new GroupsManagerTestSupport();
        final JsonEntityBean category =
                GroupsManagerTestSupport.entity(EntityEnum.CATEGORY, CATEGORY, "News");
        groups.publish(category);
        when(groups.groupListHelper.getRootEntity("category")).thenReturn(category);

        groupService = mockStatic(GroupService.class);
        type(GROUP, EntityEnum.GROUP, groups.staff);
        type(CATEGORY, EntityEnum.CATEGORY, category);
        targets.setGroupListHelper(groups.groupListHelper);
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        when(providers.getTargetProvider(any())).thenReturn(targets);
        policy.setCacheManager(new ConcurrentMapCacheManager());
        ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(policy, "targetProviderRegistry", providers);

        when(groups.helper.canViewGroup(any(), anyString()))
                .thenAnswer(call -> isGranted("VIEW_GROUP", call.getArgument(1)));
        when(groups.helper.canEditGroup(any(), anyString()))
                .thenAnswer(call -> isGranted("EDIT_GROUP", call.getArgument(1)));
        when(groups.helper.canDeleteGroup(any(), anyString()))
                .thenAnswer(call -> isGranted("DELETE_GROUP", call.getArgument(1)));
        when(groups.helper.canCreateMemberGroup(any(), anyString()))
                .thenAnswer(call -> isGranted("CREATE_GROUP", call.getArgument(1)));
    }

    @AfterEach
    public void tearDown() {
        groupService.close();
    }

    /** The lookup finds the bean for both types, as the group service does. */
    private void type(String key, EntityEnum type, JsonEntityBean bean) {
        final IEntityGroup group = mock(IEntityGroup.class);
        groupService.when(() -> GroupService.findGroup(key)).thenReturn(group);
        when(groups.groupListHelper.getEntityType(group)).thenReturn(type);
        for (final String asked : List.of("group", "category")) {
            when(groups.groupListHelper.getEntity(eq(asked), eq(key), any(Boolean.class)))
                    .thenReturn(bean);
        }
    }

    private boolean isGranted(String fname, String key) {
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getFname()).thenReturn(fname);
        // The same activity, so that the policy doesn't ask for all permissions first
        when(owners.getPermissionActivity(any(), any())).thenReturn(activity);
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn(IPermission.PORTAL_GROUPS);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getKey()).thenReturn(ADMIN);
        when(principal.getPrincipalString()).thenReturn("2." + ADMIN);
        final IGroupMember member = mock(IGroupMember.class);
        when(service.getGroupMember(principal)).thenReturn(member);
        return policy.doesPrincipalHavePermission(
                service, principal, owner, activity, targets.getTarget(key));
    }

    /** Has every right on this target, and none on others. */
    private void grant(String target) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getType()).thenReturn(IPermission.PERMISSION_TYPE_GRANT);
        when(service.getPermissionsForPrincipal(any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        when(service.getPermissionsForPrincipal(any(), any(), any(), eq(target)))
                .thenReturn(new IPermission[] {permission});
    }

    private void assertStatus(int shown, int changed, String key) throws Exception {
        for (final String step :
                List.of("?key=", "/details?key=", "/delete?key=", "/new?parent=")) {
            assertEquals(shown, status(get(URL + step + key)), step);
        }
        assertEquals(changed, status(get(URL + "/members?key=" + key)));
        for (final String step : List.of("/details?key=", "/new?parent=", "/delete?key=")) {
            assertEquals(changed, status(post(URL + step + key).param("name", "Name")), step);
        }
    }

    private int status(MockHttpServletRequestBuilder request) throws Exception {
        return groups.mvc.performWithCsrf(ADMIN, request).andReturn().getResponse().getStatus();
    }

    @Test
    public void rightsOnAllCategoriesAreForCategories() throws Exception {
        grant(IPermission.ALL_CATEGORIES_TARGET);

        assertStatus(200, 302, CATEGORY);
        assertStatus(403, 403, GROUP);
    }

    @Test
    public void rightsOnAllGroupsAreForGroupsOfPeople() throws Exception {
        grant(IPermission.ALL_GROUPS_TARGET);

        assertStatus(200, 302, GROUP);
        assertStatus(403, 403, CATEGORY);
    }
}
