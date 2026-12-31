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
package org.apereo.portal.portlets.portletadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.io.xml.portlet.IPortletPublishingService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IUpdatingPermissionManager;
import org.apereo.portal.security.provider.PermissionImpl;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/** What happens to a portlet's permissions when its form is opened and saved. */
public class PortletAdministrationHelperPermissionsTest {

    private static final String SUBSCRIBE = IPermission.PORTLET_SUBSCRIBER_ACTIVITY;
    private static final String BROWSE = IPermission.PORTLET_BROWSE_ACTIVITY;
    private static final String CONFIG = IPermission.PORTLET_MODE_CONFIG;
    private static final Date YEAR_2199 = new Date(7_226_582_400_000L);

    private final PortletAdministrationHelper helper = new PortletAdministrationHelper();
    private final IPerson admin = mock(IPerson.class);
    private final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
    private final Map<String, IAuthorizationPrincipal> principals = new HashMap<>();
    private final List<IPermission> stored = new ArrayList<>();
    private MockedStatic<GroupService> groups;

    @BeforeEach
    public void setUp() {
        groups = mockStatic(GroupService.class);
        when(GroupService.getGroupMember(anyString(), eq(IPerson.class)))
                .thenAnswer(call -> person(call.getArgument(0)));
        when(authorizationService.newPrincipal(anyString(), any()))
                .thenAnswer(call -> principal(call.getArgument(0), call.getArgument(1)));
        when(authorizationService.newPrincipal(any(IGroupMember.class)))
                .thenAnswer(
                        call -> {
                            final IGroupMember member = call.getArgument(0);
                            return principal(member.getKey(), member.getType());
                        });
        when(authorizationService.getGroupMember(any()))
                .thenAnswer(
                        call -> {
                            final IAuthorizationPrincipal principal = call.getArgument(0);
                            return IPerson.class.equals(principal.getType())
                                    ? person(principal.getKey())
                                    : GroupService.findGroup(principal.getKey());
                        });
        final IUpdatingPermissionManager subscribe = manager(IPermission.PORTAL_SUBSCRIBE);
        final IUpdatingPermissionManager publish = manager(IPermission.PORTAL_PUBLISH);
        for (IUpdatingPermissionManager manager : Arrays.asList(subscribe, publish)) {
            final String owner = manager.getOwner();
            when(authorizationService.newPermissionManager(owner)).thenReturn(manager);
            when(authorizationService.newUpdatingPermissionManager(owner)).thenReturn(manager);
        }

        when(admin.getEntityIdentifier()).thenReturn(new EntityIdentifier("admin", IPerson.class));
        when(principal("admin", IPerson.class)
                        .hasPermission(
                                eq(IPermission.PORTAL_PUBLISH),
                                anyString(),
                                eq(IPermission.ALL_PORTLETS_TARGET)))
                .thenReturn(true);

        final IPortletType type = new PortletTypeImpl("Portlet", "portlet.cpd.xml");
        final PortletDefinitionImpl definition =
                new PortletDefinitionImpl(type, "news", "News", "News", "/news", "news", false) {
                    @Override
                    public IPortletDefinitionId getPortletDefinitionId() {
                        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
                        when(id.getStringId()).thenReturn("12");
                        return id;
                    }
                };
        definition.updateLifecycleState(PortletLifecycleState.PUBLISHED, admin, new Date(0));
        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getPortletDefinition("12")).thenReturn(definition);
        final IPortletCategoryRegistry categories = mock(IPortletCategoryRegistry.class);
        when(categories.getParentCategories(any(PortletDefinitionImpl.class)))
                .thenReturn(Collections.emptySet());
        final IPortletTypeRegistry types = mock(IPortletTypeRegistry.class);
        when(types.getPortletType(type.getId())).thenReturn(type);
        final IPortletPublishingService publishing = mock(IPortletPublishingService.class);
        doAnswer(
                        call -> {
                            // As the service does: the members replace every SUBSCRIBE permission
                            stored.removeIf(
                                    permission -> SUBSCRIBE.equals(permission.getActivity()));
                            for (IGroupMember member : call.<List<IGroupMember>>getArgument(3)) {
                                grant(SUBSCRIBE, principal(member.getKey(), member.getType()));
                            }
                            return definition;
                        })
                .when(publishing)
                .savePortletDefinition(any(), any(), anyList(), anyList());

        ReflectionTestUtils.setField(helper, "authorizationService", authorizationService);
        ReflectionTestUtils.setField(helper, "groupListHelper", mock(IGroupListHelper.class));
        ReflectionTestUtils.setField(helper, "portletDefinitionRegistry", definitions);
        ReflectionTestUtils.setField(helper, "portletCategoryRegistry", categories);
        ReflectionTestUtils.setField(helper, "portletTypeRegistry", types);
        ReflectionTestUtils.setField(helper, "portletPublishingService", publishing);
    }

    @AfterEach
    public void closeGroups() {
        groups.close();
    }

    private IAuthorizationPrincipal principal(String key, Class<?> type) {
        final String string = (IPerson.class.equals(type) ? "2." : "3.") + key;
        IAuthorizationPrincipal principal = principals.get(string);
        if (principal == null) {
            principal = mock(IAuthorizationPrincipal.class);
            when(principal.getKey()).thenReturn(key);
            when(principal.getType()).thenAnswer(call -> type);
            when(principal.getPrincipalString()).thenReturn(string);
            principals.put(string, principal);
        }
        return principal;
    }

    private IAuthorizationPrincipal group(String key) {
        return principal(key, IEntityGroup.class);
    }

    /** Works on the list of what is stored. */
    private IUpdatingPermissionManager manager(String owner) {
        final IUpdatingPermissionManager manager = mock(IUpdatingPermissionManager.class);
        when(manager.getOwner()).thenReturn(owner);
        when(manager.getPermissions(anyString(), anyString()))
                .thenAnswer(
                        call ->
                                stored.stream()
                                        .filter(p -> p.getActivity().equals(call.getArgument(0)))
                                        .toArray(IPermission[]::new));
        when(manager.getAuthorizedPrincipals(anyString(), anyString()))
                .thenAnswer(
                        call ->
                                stored.stream()
                                        .filter(p -> p.getActivity().equals(call.getArgument(0)))
                                        .map(p -> principals.get(p.getPrincipal()))
                                        .distinct()
                                        .toArray(IAuthorizationPrincipal[]::new));
        when(manager.newPermission(any()))
                .thenAnswer(
                        call -> {
                            final IPermission permission = new PermissionImpl(owner);
                            permission.setPrincipal(
                                    call.<IAuthorizationPrincipal>getArgument(0)
                                            .getPrincipalString());
                            return permission;
                        });
        doAnswer(call -> stored.addAll(Arrays.asList(call.<IPermission[]>getArgument(0))))
                .when(manager)
                .addPermissions(any());
        doAnswer(call -> stored.removeAll(Arrays.asList(call.<IPermission[]>getArgument(0))))
                .when(manager)
                .removePermissions(any());
        return manager;
    }

    private IPermission grant(String activity, IAuthorizationPrincipal principal) {
        final IPermission permission =
                new PermissionImpl(
                        CONFIG.equals(activity)
                                ? IPermission.PORTAL_PUBLISH
                                : IPermission.PORTAL_SUBSCRIBE);
        permission.setPrincipal(principal.getPrincipalString());
        permission.setActivity(activity);
        permission.setTarget("PORTLET_ID.12");
        permission.setType(IPermission.PERMISSION_TYPE_GRANT);
        stored.add(permission);
        return permission;
    }

    private static IGroupMember person(String key) {
        final IGroupMember person = mock(IGroupMember.class);
        when(person.getKey()).thenReturn(key);
        when(person.getType()).thenAnswer(call -> IPerson.class);
        return person;
    }

    private static IEntityGroup groupIsThere(String key) {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getKey()).thenReturn(key);
        when(group.getName()).thenReturn(key);
        when(group.getType()).thenAnswer(call -> IEntityGroup.class);
        when(GroupService.findGroup(key)).thenReturn(group);
        return group;
    }

    private static void groupIsGone(String key) {
        when(GroupService.findGroup(key)).thenReturn(null);
    }

    private Set<String> stored() {
        final List<String> rows =
                stored.stream()
                        .map(
                                p ->
                                        String.join(
                                                " ",
                                                p.getActivity(),
                                                p.getPrincipal(),
                                                p.getType(),
                                                p.getExpires() == null ? "" : "until 2199"))
                        .map(String::trim)
                        .collect(Collectors.toList());
        final Set<String> different = new TreeSet<>(rows);
        assertEquals(rows.size(), different.size(), "No permission twice");
        return different;
    }

    private PortletDefinitionForm open() {
        final PortletDefinitionForm form = helper.createPortletDefinitionForm(admin, "12");
        form.setLifecycleState(PortletLifecycleState.PUBLISHED);
        return form;
    }

    private static Set<String> namesOn(PortletDefinitionForm form) {
        return form.getPrincipals().stream()
                .map(JsonEntityBean::getId)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    public void keepsThePermissionsOfAGroupThatIsGone() {
        groupIsThere("local.1");
        grant(SUBSCRIBE, group("local.1"));
        grant(SUBSCRIBE, group("local.9"));
        grant(BROWSE, group("local.9")).setType(IPermission.PERMISSION_TYPE_DENY);
        grant(CONFIG, group("local.9")).setExpires(YEAR_2199);
        final Set<String> before = stored();

        for (int i = 0; i < 2; i++) {
            final PortletDefinitionForm form = open();
            assertEquals(Set.of("local.1"), namesOn(form));
            helper.savePortletRegistration(admin, form);
            assertEquals(before, stored());
        }
    }

    @Test
    public void removesThePermissionsThatWereTakenOffTheForm() {
        groupIsThere("local.1");
        groupIsThere("local.2");
        for (String activity : Arrays.asList(SUBSCRIBE, BROWSE, CONFIG)) {
            grant(activity, group("local.1"));
            grant(activity, group("local.2"));
            grant(activity, principal("jane", IPerson.class));
        }
        final PortletDefinitionForm form = open();
        form.setPrincipals(
                form.getPrincipals().stream()
                        .filter(bean -> !bean.getId().equals("local.2"))
                        .collect(Collectors.toSet()),
                false);
        form.setPermissions(
                form.getPermissions().stream()
                        .filter(permission -> !permission.endsWith(CONFIG))
                        .collect(Collectors.toSet()));

        helper.savePortletRegistration(admin, form);

        assertEquals(
                Set.of(
                        "BROWSE 2.jane GRANT",
                        "BROWSE 3.local.1 GRANT",
                        "SUBSCRIBE 2.jane GRANT",
                        "SUBSCRIBE 3.local.1 GRANT"),
                stored());
    }

    /** The form didn't show the group, so the user can't have removed it. */
    @Test
    public void keepsThePermissionsOfAGroupThatComesBackBeforeTheSave() {
        grant(SUBSCRIBE, group("grouper.staff"));
        grant(BROWSE, group("grouper.staff"));
        final Set<String> before = stored();
        final PortletDefinitionForm form = open();
        groupIsThere("grouper.staff");

        helper.savePortletRegistration(admin, form);

        assertEquals(before, stored());
    }

    @Test
    public void storesWhatTheFormSaysAboutAGroupThatGoesAwayBeforeTheSave() {
        groupIsThere("grouper.staff");
        grant(SUBSCRIBE, group("grouper.staff"));
        grant(BROWSE, group("grouper.staff"));
        grant(CONFIG, group("grouper.staff"));
        final PortletDefinitionForm form = open();
        form.setPermissions(
                form.getPermissions().stream()
                        .filter(permission -> !permission.endsWith(BROWSE))
                        .collect(Collectors.toSet()));
        groupIsGone("grouper.staff");

        helper.savePortletRegistration(admin, form);

        assertEquals(
                Set.of(CONFIG + " 3.grouper.staff GRANT", "SUBSCRIBE 3.grouper.staff GRANT"),
                stored());
    }

    /** From then on the form shows the group, so what it says counts. */
    @Test
    public void takesTheFormsWordForAGroupThatCameBackAndWasAdded() {
        grant(SUBSCRIBE, group("grouper.staff"));
        grant(BROWSE, group("grouper.staff"));
        final PortletDefinitionForm form = open();
        final JsonEntityBean staff =
                new JsonEntityBean(groupIsThere("grouper.staff"), EntityEnum.GROUP);
        form.setPrincipals(Set.of(staff), false);
        form.addPermission(staff.getTypeAndIdHash() + "_" + SUBSCRIBE);

        helper.savePortletRegistration(admin, form);

        assertEquals(Set.of("SUBSCRIBE 3.grouper.staff GRANT"), stored());
    }
}
