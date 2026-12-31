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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/** Two people with the same name are in Students, which is in Everyone. */
public class PermissionAssignmentTreeTest {

    private static final String OWNER = "UP_USERS";
    private static final String ACTIVITY = "VIEW_USER";
    private static final String TARGET = "amy";

    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    private final IPermissionStore permissionStore = mock(IPermissionStore.class);
    private final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
    private final ICompositeGroupService groups = mock(ICompositeGroupService.class);
    private final IPermission[] none = {};
    private MockedStatic<GroupService> groupService;
    private PermissionAssignmentTree tree;

    @BeforeEach
    public void setUp() {
        groupService = mockStatic(GroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(groups);
        final IEntityGroup everyone = group("Everyone");
        final IEntityGroup students = group("Students");
        parentsOf(everyone);
        parentsOf(students, everyone);
        person("kim1", students);
        person("kim2", students);
        when(permissionStore.select(any(), any(), any(), any(), any())).thenReturn(none);
        tree = new PermissionAssignmentTree(groupListHelper, permissionStore, authorizationService);
    }

    @AfterEach
    public void tearDown() {
        groupService.close();
    }

    private void parentsOf(IGroupMember member, IEntityGroup... parents) {
        when(groups.findParentGroups(member)).thenAnswer(call -> List.of(parents).iterator());
    }

    private IEntityGroup group(String name) {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getLocalKey()).thenReturn(name);
        when(group.getKey()).thenReturn(name);
        when(group.getName()).thenReturn(name);
        when(group.getLeafType()).thenAnswer(call -> IPerson.class);
        groupService.when(() -> GroupService.findGroup(name)).thenReturn(group);
        final JsonEntityBean bean = new JsonEntityBean(group, EntityEnum.GROUP);
        when(groupListHelper.getEntityForPrincipal("3." + name)).thenReturn(bean);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn("3." + name);
        when(authorizationService.newPrincipal(group)).thenReturn(principal);
        when(groupListHelper.getPrincipalForEntity(bean)).thenReturn(principal);
        return group;
    }

    private void person(String userName, IEntityGroup... parents) {
        final IGroupMember member = mock(IGroupMember.class);
        groupService
                .when(() -> GroupService.getGroupMember(userName, IPerson.class))
                .thenReturn(member);
        parentsOf(member, parents);
        final JsonEntityBean bean = new JsonEntityBean();
        bean.setEntityType(EntityEnum.PERSON);
        bean.setId(userName);
        bean.setName("Kim Lee");
        bean.setPrincipalString("2." + userName);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn("2." + userName);
        when(groupListHelper.getEntityForPrincipal("2." + userName)).thenReturn(bean);
        when(groupListHelper.getPrincipalForEntity(bean)).thenReturn(principal);
    }

    private static IPermission permission(String type) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getType()).thenReturn(type);
        return permission;
    }

    @Test
    public void nestsThePrincipalsInTheirGroups() {
        final IPermission grant = permission(IPermission.PERMISSION_TYPE_GRANT);
        when(permissionStore.select(OWNER, "3.Students", ACTIVITY, TARGET, null))
                .thenReturn(new IPermission[] {grant});

        final List<Assignment> roots =
                tree.getAssignments(List.of("2.kim1", "2.kim2", "2.gone"), OWNER, ACTIVITY, TARGET);

        assertEquals(1, roots.size());
        assertEquals("3.Everyone", roots.get(0).getPrincipalId());
        assertEquals(Assignment.Type.INHERIT_DENY, roots.get(0).getType());
        final Assignment students = roots.get(0).getChildren().iterator().next();
        assertEquals("3.Students", students.getPrincipalId());
        assertEquals(Assignment.Type.GRANT, students.getType());
        assertEquals(
                Set.of("2.kim1", "2.kim2"),
                students.getChildren().stream()
                        .map(Assignment::getPrincipalId)
                        .collect(Collectors.toSet()));
    }

    /** Each group is in all groups above it, as a source of groups can list them. */
    @Test
    public void nestedGroupsHaveTheirMembersOnce() {
        final IPermission grant = permission(IPermission.PERMISSION_TYPE_GRANT);
        when(permissionStore.select(OWNER, "3.G05", ACTIVITY, TARGET, null))
                .thenReturn(new IPermission[] {grant});
        final IEntityGroup[] nested = new IEntityGroup[20];
        for (int i = 0; i < nested.length; i++) {
            nested[i] = group(String.format("G%02d", i));
        }
        for (int i = 0; i < nested.length; i++) {
            parentsOf(nested[i], Arrays.copyOfRange(nested, i + 1, nested.length));
        }
        person("kim3", nested[0], nested[5]);

        final List<Assignment> roots =
                tree.getAssignments(List.of("2.kim3"), OWNER, ACTIVITY, TARGET);

        final List<String> rows = new ArrayList<>();
        addRows(roots, "nobody", rows);
        final List<String> expected = new ArrayList<>();
        expected.add("3.G19 INHERIT_DENY below nobody");
        for (int i = 0; i < nested.length; i++) {
            for (int above = i + 1; above < nested.length; above++) {
                // All of them come first below G19
                expected.add(
                        String.format(
                                "3.G%02d %s below 3.G%02d%s",
                                i,
                                i == 5 ? "GRANT" : "INHERIT_DENY",
                                above,
                                above == nested.length - 1 ? "" : ", members above"));
            }
        }
        expected.add("2.kim3 INHERIT_DENY below 3.G00");
        expected.add("2.kim3 INHERIT_DENY below 3.G05");
        Collections.sort(expected);
        Collections.sort(rows);
        assertEquals(193, rows.size());
        assertEquals(expected, rows);
    }

    private static void addRows(
            Collection<Assignment> assignments, String above, List<String> rows) {
        for (Assignment assignment : assignments) {
            rows.add(
                    assignment.getPrincipalId()
                            + " "
                            + assignment.getType()
                            + " below "
                            + above
                            + (assignment.isMembersAbove() ? ", members above" : ""));
            addRows(assignment.getChildren(), assignment.getPrincipalId(), rows);
        }
    }

    /** The page sorts by name, and a source can list the groups in another order each time. */
    @Test
    public void theFirstPlaceOnThePageHasTheMembers() {
        final IEntityGroup staff = group("Staff");
        final IEntityGroup athletics = group("Athletics");
        final IEntityGroup team = group("Team");
        parentsOf(staff);
        parentsOf(athletics);
        person("kim3", team);
        person("kim4", team);
        final List<String> principals = Arrays.asList("3.Team", "2.kim3", "2.kim4");

        for (int i = 0; i < 6; i++) {
            if (i % 2 == 0) {
                parentsOf(team, staff, athletics);
            } else {
                parentsOf(team, athletics, staff);
            }
            Collections.rotate(principals, i / 2);
            final List<String> rows = new ArrayList<>();
            addRows(tree.getAssignments(principals, OWNER, ACTIVITY, TARGET), "nobody", rows);

            assertEquals(
                    List.of(
                            "3.Athletics INHERIT_DENY below nobody",
                            "3.Team INHERIT_DENY below 3.Athletics",
                            "2.kim3 INHERIT_DENY below 3.Team",
                            "2.kim4 INHERIT_DENY below 3.Team",
                            "3.Staff INHERIT_DENY below nobody",
                            "3.Team INHERIT_DENY below 3.Staff, members above"),
                    rows);
        }
    }

    /** The person directory gives the names. Without it the page still shows the assignments. */
    @Test
    public void peopleWithoutANameComeLast() {
        person("kim3");
        person("kim4");
        person("kim5");
        groupListHelper.getEntityForPrincipal("2.kim3").setName(null);
        groupListHelper.getEntityForPrincipal("2.kim4").setName(null);

        final List<Assignment> roots =
                tree.getAssignments(List.of("2.kim4", "2.kim3", "2.kim5"), OWNER, ACTIVITY, TARGET);

        assertEquals(
                List.of("2.kim5", "2.kim3", "2.kim4"),
                roots.stream().map(Assignment::getPrincipalId).collect(Collectors.toList()));
    }

    @Test
    public void replacesTheAssignmentOfAPrincipal() {
        final IPermission[] before = {permission(IPermission.PERMISSION_TYPE_GRANT)};
        when(permissionStore.select(OWNER, "2.kim1", ACTIVITY, TARGET, null)).thenReturn(before);

        assertTrue(tree.assign("2.kim1", OWNER, ACTIVITY, TARGET, Assignment.Type.DENY));

        verify(authorizationService).removePermissions(before);
        final ArgumentCaptor<IPermission[]> added = ArgumentCaptor.forClass(IPermission[].class);
        verify(authorizationService).addPermissions(added.capture());
        final IPermission permission = added.getValue()[0];
        assertEquals(OWNER, permission.getOwner());
        assertEquals("2.kim1", permission.getPrincipal());
        assertEquals(ACTIVITY, permission.getActivity());
        assertEquals(TARGET, permission.getTarget());
        assertEquals("DENY", permission.getType());
    }

    @Test
    public void onlyRemovesTheAssignmentForInherit() {
        assertTrue(tree.assign("2.kim1", OWNER, ACTIVITY, TARGET, Assignment.Type.INHERIT_GRANT));

        verify(authorizationService).removePermissions(none);
        verify(authorizationService, never()).addPermissions(any());
    }

    @Test
    public void changesNothingForAnUnknownPrincipal() {
        assertFalse(tree.assign("2.gone", OWNER, ACTIVITY, TARGET, Assignment.Type.GRANT));

        verifyNoInteractions(authorizationService);
        assertEquals(
                Collections.emptyList(),
                tree.getAssignments(List.of("2.gone"), OWNER, ACTIVITY, TARGET));
    }
}
