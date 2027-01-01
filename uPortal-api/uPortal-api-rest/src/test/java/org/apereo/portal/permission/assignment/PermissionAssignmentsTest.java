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
package org.apereo.portal.permission.assignment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.utils.ReadAhead;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PermissionAssignmentsTest {

    private static final String TARGET = "12.local.1";

    private final IPermissionStore permissionStore = mock(IPermissionStore.class);
    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    private final IAuthorizationPrincipal staff = mock(IAuthorizationPrincipal.class);
    private final IAuthorizationPrincipal target = mock(IAuthorizationPrincipal.class);
    private PermissionAssignments assignments;

    @BeforeEach
    public void setUp() {
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("local.1", IEntityGroup.class)).thenReturn(target);
        when(authorizationService.newPrincipal("local.14", IEntityGroup.class)).thenReturn(staff);
        when(target.getKey()).thenReturn("local.1");
        when(target.getPrincipalString()).thenReturn(TARGET);
        final JsonEntityBean targetGroup = group("local.1", "Everyone");
        final JsonEntityBean staffGroup = group("local.14", "Staff");
        when(groupListHelper.getEntityForPrincipal(TARGET)).thenReturn(targetGroup);
        when(groupListHelper.getEntityForPrincipal("12.local.14")).thenReturn(staffGroup);
        assignments =
                new PermissionAssignments(
                        mock(IPermissionOwnerDao.class),
                        mock(IPermissionTargetProviderRegistry.class),
                        permissionStore,
                        groupListHelper,
                        authorizationService);
    }

    private static JsonEntityBean group(String id, String name) {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType(EntityEnum.GROUP);
        group.setId(id);
        group.setName(name);
        return group;
    }

    private static IPermission permission(String activity, String principal, String target) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getOwner()).thenReturn("UP_GROUPS");
        when(permission.getActivity()).thenReturn(activity);
        when(permission.getPrincipal()).thenReturn(principal);
        when(permission.getTarget()).thenReturn(target);
        return permission;
    }

    @Test
    public void listsWhoHasAPermissionOnTheTarget() {
        // A record can also deny, so only the answer of the authorization service counts
        final IPermission[] stored = {
            permission("VIEW_GROUP", "12.local.14", "local.1"),
            permission("EDIT_GROUP", "12.local.14", "local.1")
        };
        when(permissionStore.select(null, null, null, "local.1", null)).thenReturn(stored);
        when(staff.hasPermission("UP_GROUPS", "VIEW_GROUP", "local.1")).thenReturn(true);

        final List<JsonPermission> result = assignments.getAssignmentsOnTarget(TARGET, false);

        assertEquals(1, result.size());
        assertEquals("VIEW_GROUP", result.get(0).getActivityKey());
        assertEquals("Staff", result.get(0).getPrincipalName());
        assertEquals("Everyone", result.get(0).getTargetName());
        assertFalse(result.get(0).isInherited());
    }

    /** A group that was deleted can leave permissions behind. */
    @Test
    public void skipsAHolderThatIsGone() {
        final IPermission[] stored = {
            permission("VIEW_GROUP", "12.local.99", "local.1"),
            permission("VIEW_GROUP", "12.local.14", "local.1")
        };
        when(permissionStore.select(null, null, null, "local.1", null)).thenReturn(stored);
        when(staff.hasPermission("UP_GROUPS", "VIEW_GROUP", "local.1")).thenReturn(true);

        final List<JsonPermission> result = assignments.getAssignmentsOnTarget(TARGET, false);

        assertEquals(1, result.size());
        assertEquals("Staff", result.get(0).getPrincipalName());
    }

    @Test
    public void listsWhatAGroupMayDo() {
        final IPermission[] stored = {
            permission("VIEW_GROUP", TARGET, "local.5"), permission("EDIT_GROUP", TARGET, "local.5")
        };
        when(permissionStore.select(null, TARGET, null, null, null)).thenReturn(stored);
        when(target.hasPermission("UP_GROUPS", "EDIT_GROUP", "local.5")).thenReturn(true);

        final List<JsonPermission> result =
                assignments.getAssignmentsForEntity(group("local.1", "Everyone"), false);

        assertEquals(1, result.size());
        assertEquals("EDIT_GROUP", result.get(0).getActivityKey());
        assertEquals("local.5", result.get(0).getTargetKey());
    }

    /** The group store then reads the targets and their groups together. */
    @Test
    public void saysWhichTargetsItIsGoingToAskFor() {
        final IPermission[] stored = {
            permission("VIEW_GROUP", TARGET, "local.5"),
            permission("BROWSE", TARGET, "PORTLET_ID.82"),
            permission("BROWSE", TARGET, null)
        };
        when(permissionStore.select(null, TARGET, null, null, null)).thenReturn(stored);
        final List<Boolean> covered = new ArrayList<>();
        when(target.hasPermission(any(), any(), any()))
                .thenAnswer(
                        call -> {
                            covered.add(ReadAhead.covers("5") && ReadAhead.covers("82"));
                            return true;
                        });

        final List<JsonPermission> result =
                assignments.getAssignmentsForEntity(group("local.1", "Everyone"), false);

        assertEquals(3, result.size());
        assertEquals(List.of(true, true, true), covered);
        assertFalse(ReadAhead.covers("5"));
    }

    /** Their names, attributes and groups are then read together. */
    @Test
    public void saysWhichHoldersItIsGoingToAskFor() {
        final IPermission[] stored = {
            permission("VIEW_GROUP", "12.local.14", "local.1"),
            permission("VIEW_GROUP", "2.zo.lee", "local.1")
        };
        when(permissionStore.select(null, null, null, "local.1", null)).thenReturn(stored);
        final List<Boolean> covered = new ArrayList<>();
        when(staff.hasPermission("UP_GROUPS", "VIEW_GROUP", "local.1"))
                .thenAnswer(
                        call -> covered.add(ReadAhead.covers("14") && ReadAhead.covers("zo.lee")));

        assertEquals(1, assignments.getAssignmentsOnTarget(TARGET, false).size());
        assertEquals(List.of(true), covered);
        assertFalse(ReadAhead.covers("14"));
    }
}
