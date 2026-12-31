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
package org.apereo.portal.adminpages.permissionsadministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** One permission: the owner "Error & Co" has the activity VIEW, with the target DETAILS. */
public class PermissionsAdministrationTest {

    private static final String URL = "/uPortal/admin/permissions-administration";
    private static final String ACTIVITY = "?owner=UP_ERROR&activity=VIEW";
    private static final String ALL_LOST =
            "This permission includes every other one in the portal. Whoever loses it keeps only"
                    + " what is granted in another way.";
    private static final String STORED = ACTIVITY + "&principal=2.a%2Cb&target=DETAILS";

    private final IPermissionStore store = mock(IPermissionStore.class);
    private final IPermissionAdministrationHelper helper =
            mock(IPermissionAdministrationHelper.class);
    private final IGroupListHelper groups = mock(IGroupListHelper.class);
    private final PermissionAssignments assignments = mock(PermissionAssignments.class);
    private final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
    private final PermissionAssignmentTree tree = mock(PermissionAssignmentTree.class);
    private final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getName()).thenReturn("View <b>");
        when(activity.getFname()).thenReturn("VIEW");
        when(activity.getTargetProviderKey()).thenReturn("errors");
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn("UP_ERROR");
        when(owner.getName()).thenReturn("Error & Co");
        when(owner.getActivities()).thenReturn(Set.of(activity));
        when(owners.getAllPermissionOwners()).thenReturn(List.of(owner));
        when(owners.getPermissionOwner("UP_ERROR")).thenReturn(owner);
        when(owners.getPermissionActivity("UP_ERROR", "VIEW")).thenReturn(activity);

        final IPermissionTarget target = mock(IPermissionTarget.class);
        when(target.getKey()).thenReturn("DETAILS");
        when(target.getName()).thenReturn("Stack Trace");
        when(provider.getTarget("DETAILS")).thenReturn(target);
        when(provider.searchTargets("stack")).thenReturn(List.of(target));
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        when(providers.getTargetProvider("errors")).thenReturn(provider);

        entity(EntityEnum.PERSON, "a,b", "Amy", "2.a,b");
        stored(
                permission("2.a,b", "DETAILS", "GRANT"),
                // Both the person and the target were deleted
                permission("2.gone", "OLD", "DENY"));
        allow(true, true);
        mvc =
                new AdminPagesMvc("permissions-administration")
                        .withBean(IPermissionStore.class, store)
                        .withBean(IPermissionAdministrationHelper.class, helper)
                        .withBean(IGroupListHelper.class, groups)
                        .withBean(PermissionAssignments.class, assignments)
                        .withBean(IPermissionOwnerDao.class, owners)
                        .withBean(IPermissionTargetProviderRegistry.class, providers)
                        .withBean(PermissionAssignmentTree.class, tree)
                        .withBean(PagsService.class, mock(PagsService.class))
                        .withBean(
                                GroupAdministrationHelper.class,
                                mock(GroupAdministrationHelper.class));
    }

    private void allow(boolean view, boolean edit) {
        when(helper.canViewPermission(any(), anyString())).thenReturn(view);
        when(helper.canEditPermission(any(), anyString())).thenReturn(edit);
    }

    private JsonEntityBean entity(EntityEnum type, String id, String name, String principal) {
        final JsonEntityBean entity = new JsonEntityBean();
        entity.setEntityType(type);
        entity.setId(id);
        entity.setName(name);
        entity.setTargetString(id);
        entity.setPrincipalString(principal);
        when(groups.getEntity(eq(type.toString()), eq(id), anyBoolean())).thenReturn(entity);
        when(groups.getEntityForPrincipal(principal)).thenReturn(entity);
        return entity;
    }

    private static IPermission permission(String principal, String target, String type) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getPrincipal()).thenReturn(principal);
        when(permission.getTarget()).thenReturn(target);
        when(permission.getType()).thenReturn(type);
        return permission;
    }

    private void stored(IPermission... permissions) {
        when(store.select(any(), any(), any(), any(), any())).thenReturn(new IPermission[0]);
        when(store.select("UP_ERROR", null, "VIEW", null, null)).thenReturn(permissions);
        for (final IPermission permission : permissions) {
            when(store.select(
                            "UP_ERROR",
                            permission.getPrincipal(),
                            "VIEW",
                            permission.getTarget(),
                            null))
                    .thenReturn(new IPermission[] {permission});
        }
    }

    private Document show(String path) throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, get(URI.create(URL + path)))
                        .andExpect(status().isOk())
                        .andReturn());
    }

    @Test
    public void leadsFromTheCategoriesToTheAssignments() throws Exception {
        final Document owners = show("");
        assertEquals("Error & Co", owners.select("h4").text());
        assertEquals(
                URL + ACTIVITY.replace("?", "/activity?"),
                owners.select(".permission-activities a").attr("href"));

        final Document activities = show("/owner?owner=UP_ERROR");
        assertEquals("Permissions in Error & Co", activities.select("h3").text());
        assertEquals("View <b>", activities.select("tbody a").text());

        final Document list = show("/activity" + ACTIVITY);
        assertEquals("Assignments for View <b>", list.select("h3").text());
        assertEquals("2 assignments", list.select("[role=status]").text());
        assertEquals(
                List.of(
                        "2.gone",
                        "OLD",
                        "Deny",
                        "Edit 2.gone, OLD",
                        "Delete 2.gone, OLD",
                        "Amy",
                        "Stack Trace",
                        "Grant",
                        "Edit Amy, Stack Trace",
                        "Delete Amy, Stack Trace"),
                list.select("tbody td").eachText());
        assertEquals(
                URL + "/activity/delete" + STORED.replace("%2C", ","),
                list.select("tbody a:contains(Delete Amy)").attr("href"));
    }

    @Test
    public void tellsAPersonFromAGroupWithTheSameName() throws Exception {
        final JsonEntityBean group = entity(EntityEnum.GROUP, "local.1", "Amy", "3.local.1");
        stored(
                permission("2.a,b", "DETAILS", "GRANT"),
                permission("3.local.1", "DETAILS", "GRANT"));

        assertEquals(
                Set.of(
                        URL + "/activity/delete" + STORED.replace("%2C", ","),
                        URL
                                + "/activity/delete"
                                + ACTIVITY
                                + "&principal=3.local.1&target=DETAILS"),
                Set.copyOf(
                        show("/activity" + ACTIVITY)
                                .select("tbody a:contains(Delete Amy)")
                                .eachAttr("href")));

        // The group's own permissions, and not those of the person
        final JsonPermission permission = new JsonPermission();
        permission.setOwnerKey("UP_ERROR");
        permission.setActivityKey("VIEW");
        permission.setTargetKey("DETAILS");
        when(assignments.getAssignmentsForEntity(group, true)).thenReturn(List.of(permission));
        assertEquals(1, show("/lookup/answer?principal=group:local.1").select("tbody tr").size());
        assertTrue(show("/lookup/answer?principal=person:a%2Cb").select("tbody tr").isEmpty());
    }

    @Test
    public void filtersTheAssignmentsAndPagesThem() throws Exception {
        assertEquals(
                "Amy",
                show("/activity" + ACTIVITY + "&q=TRACE").select("tbody td:first-child").text());
        assertEquals(
                "No assignments",
                show("/activity" + ACTIVITY + "&q=x").select("[role=status]").text());

        final List<IPermission> many =
                IntStream.range(0, 120)
                        .mapToObj(i -> permission("2.p" + i, "DETAILS", "GRANT"))
                        .collect(Collectors.toList());
        stored(many.toArray(new IPermission[0]));
        final Document last = show("/activity" + ACTIVITY + "&q=p&number=99");
        assertEquals(20, last.select("tbody tr").size());
        assertEquals("Page 3 of 3", last.select("nav span").text());
        assertEquals(
                URL + "/activity" + ACTIVITY + "&q=p&number=2",
                last.select("nav a:contains(Previous)").attr("href"));
        assertEquals(50, show("/activity" + ACTIVITY + "&number=-1").select("tbody tr").size());
    }

    @Test
    public void findsATargetForTheEditor() throws Exception {
        assertTrue(show("/activity/target" + ACTIVITY).select(".permission-targets").isEmpty());
        assertEquals(
                URL
                        + "/permission"
                        + ACTIVITY
                        + "&target=DETAILS&back=/activity?owner%3DUP_ERROR%26activity%3DVIEW",
                show("/activity/target" + ACTIVITY + "&q=Stack")
                        .select(".permission-targets a")
                        .attr("href"));
    }

    @Test
    public void deletesAnAssignmentOnceConfirmed() throws Exception {
        assertEquals(
                "You are about to remove the Grant View <b> permission on Stack Trace for Amy."
                        + " Are you sure you want to do this?",
                show("/activity/delete" + STORED).select("h3 + p").text());
        verifyNothingWasDeleted();

        mvc.performWithCsrf(ADMIN, delete("2.a,b", "DETAILS").param("type", "GRANT"))
                .andExpect(redirectedUrl(URL + "/activity" + ACTIVITY));

        verify(mvc.authorizationService())
                .removePermissions(store.select("UP_ERROR", "2.a,b", "VIEW", "DETAILS", null));
        assertEquals(
                "The assignment for Amy was removed.",
                show("/activity" + ACTIVITY).select(".alert[role=status]").text());
        mvc.performWithCsrf(ADMIN, delete("2.gone", "OLD").param("type", "DENY"))
                .andExpect(status().isFound());
        verify(mvc.authorizationService(), times(2)).removePermissions(any());
    }

    @Test
    public void showsTheListWhenTheAssignmentHasChanged() throws Exception {
        final String message =
                "The assignment was changed or removed in the meantime. This is the current list.";
        for (final MockHttpServletRequestBuilder request :
                List.of(
                        // The user confirmed a grant, and it is a deny now
                        delete("2.gone", "OLD").param("type", "GRANT"),
                        delete("2.other", "OLD").param("type", "GRANT"),
                        get(
                                URI.create(
                                        URL
                                                + "/activity/delete"
                                                + ACTIVITY
                                                + "&principal=2.x&target=y")))) {
            mvc.performWithCsrf(ADMIN, request)
                    .andExpect(redirectedUrl(URL + "/activity" + ACTIVITY));
            assertEquals(
                    message, show("/activity" + ACTIVITY).select(".alert[role=status]").text());
        }
        verifyNothingWasDeleted();
    }

    /** The store fails for a principal without the number of its type. */
    @Test
    public void asksTheStoreOnlyForAReadablePrincipal() throws Exception {
        mvc.performWithCsrf(ADMIN, delete("amy", "DETAILS").param("type", "GRANT"))
                .andExpect(redirectedUrl(URL + "/activity" + ACTIVITY));

        verify(store, never()).select(any(), eq("amy"), any(), any(), any());
    }

    private static MockHttpServletRequestBuilder delete(String principal, String target) {
        return post(URL + "/activity/delete")
                .param("owner", "UP_ERROR")
                .param("activity", "VIEW")
                .param("principal", principal)
                .param("target", target);
    }

    private void verifyNothingWasDeleted() {
        verify(mvc.authorizationService(), never()).removePermissions(any());
    }

    @Test
    public void answersOnWhatSomeoneHasThePermission() throws Exception {
        final JsonEntityBean amy = groups.getEntity("person", "a,b", false);
        final JsonEntityBean staff =
                entity(EntityEnum.GROUP, "local.1", "Amy's staff", "3.local.1");
        when(groups.search("person", "amy")).thenReturn(Set.of(amy));
        when(groups.search("group", "amy")).thenReturn(Set.of());
        final JsonPermission view = new JsonPermission();
        view.setOwnerKey("UP_ERROR");
        view.setActivityKey("VIEW");
        view.setTargetKey("DETAILS");
        view.setInherited(true);
        final JsonPermission other = new JsonPermission();
        other.setOwnerKey("UP_ERROR");
        other.setActivityKey("OTHER");
        when(assignments.getAssignmentsForEntity(amy, true)).thenReturn(List.of(view, other));

        final String answer =
                mvc.perform(ADMIN, get(URL + "/lookup?who=amy&what=view"))
                        .andExpect(status().isFound())
                        .andReturn()
                        .getResponse()
                        .getRedirectedUrl();
        final Document page = show(answer.substring(URL.length()));
        assertEquals("View <b> permissions assigned to Amy", page.select("h3").text());
        assertEquals(
                List.of("UP_ERROR", "VIEW (Inherited)", "DETAILS", "Edit VIEW, DETAILS"),
                page.select("tbody td").eachText());
        assertEquals(2, show("/lookup/answer?principal=person:a%2Cb").select("tbody tr").size());

        // More than one person or group: the user chooses
        when(groups.search("group", "amy")).thenReturn(Set.of(staff));
        final Document choice = show("/lookup?who=amy&what=view");
        assertEquals(
                List.of("Amy (person)", "Amy's staff (group)"),
                choice.select("label:has(input[name=principal])").eachText());
        assertEquals(
                List.of("person:a,b", "group:local.1"),
                choice.select("input[name=principal]").eachAttr("value"));
        assertEquals(
                "UP_ERROR:VIEW", choice.select("input[name=permission][checked]").attr("value"));
        assertEquals(
                "No permission has \"zz\" in the name.",
                show("/lookup?who=amy&what=zz").select("[role=status]").text());
    }

    /** Amy is in Staff, which is in Everyone. The administrator is only in Everyone. */
    private void grantAll(IPermission... permissions) throws Exception {
        final IPermissionActivity all = mock(IPermissionActivity.class);
        when(all.getName()).thenReturn("All permissions");
        when(all.getFname()).thenReturn("ALL_PERMISSIONS");
        when(all.getTargetProviderKey()).thenReturn("errors");
        final IPermissionOwner system = mock(IPermissionOwner.class);
        when(system.getFname()).thenReturn("UP_SYSTEM");
        when(system.getName()).thenReturn("uPortal System");
        when(owners.getPermissionOwner("UP_SYSTEM")).thenReturn(system);
        when(owners.getPermissionActivity("UP_SYSTEM", "ALL_PERMISSIONS")).thenReturn(all);
        when(store.select("UP_SYSTEM", null, "ALL_PERMISSIONS", "ALL", null))
                .thenReturn(permissions);
        for (final IPermission permission : permissions) {
            when(store.select(
                            "UP_SYSTEM", permission.getPrincipal(), "ALL_PERMISSIONS", "ALL", null))
                    .thenReturn(new IPermission[] {permission});
        }
        final IEntityGroup staff = mock(IEntityGroup.class);
        final IEntityGroup everyone = mock(IEntityGroup.class);
        final IAuthorizationService service = mvc.authorizationService();
        final IAuthorizationPrincipal staffPrincipal = principal("3.staff");
        final IAuthorizationPrincipal everyonePrincipal = principal("3.everyone");
        when(service.newPrincipal(staff)).thenReturn(staffPrincipal);
        when(service.newPrincipal(everyone)).thenReturn(everyonePrincipal);
        when(service.getGroupMember(staffPrincipal)).thenReturn(staff);
        when(service.getGroupMember(everyonePrincipal)).thenReturn(everyone);
        when(staff.getParentGroups()).thenReturn(Set.of(everyone));
        when(everyone.getParentGroups()).thenReturn(Set.of());
        entity(EntityEnum.GROUP, "staff", "Staff", "3.staff");
        entity(EntityEnum.GROUP, "everyone", "Everyone", "3.everyone");

        final IAuthorizationPrincipal amy = principal("2.a,b");
        final IGroupMember amyMember = mock(IGroupMember.class);
        when(amyMember.getParentGroups()).thenReturn(Set.of(staff));
        when(service.getGroupMember(amy)).thenReturn(amyMember);
        when(groups.getPrincipalForEntity(any())).thenReturn(amy);
        final IAuthorizationPrincipal adminPrincipal = principal("2.admin");
        when(groups.getPrincipalForEntity(argThat(e -> e != null && "admin".equals(e.getId()))))
                .thenReturn(adminPrincipal);
        final IGroupMember admin = mock(IGroupMember.class);
        when(admin.getParentGroups()).thenReturn(Set.of(everyone));
        when(service.getGroupMember(
                        argThat(p -> p != null && "2.admin".equals(p.getPrincipalString()))))
                .thenReturn(admin);
    }

    private static IAuthorizationPrincipal principal(String name) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn(name);
        return principal;
    }

    @Test
    public void saysWhoMayDoEverything() throws Exception {
        final String[] answers = {
            "/lookup/answer?principal=person:a%2Cb&permission=UP_ERROR:VIEW",
            "/lookup/answer?principal=person:a%2Cb"
        };
        grantAll(permission("3.staff", "ALL", "GRANT"));
        for (final String answer : answers) {
            assertEquals(
                    List.of(
                            "Amy may do everything. The permission to do so is granted to: Staff"
                                    + " Show who has it"),
                    show(answer).select(".alert").eachText());
        }

        // A deny on the way to Everyone, which has the permission
        grantAll(permission("3.staff", "ALL", "DENY"), permission("3.everyone", "ALL", "GRANT"));
        assertEquals(
                List.of("Amy doesn't have this permission on any target."),
                show(answers[0]).select(".alert").eachText());
    }

    @Test
    public void warnsBeforeAllPermissionsAreRemoved() throws Exception {
        final String path =
                "/activity/delete?owner=UP_SYSTEM&activity=ALL_PERMISSIONS&target=ALL&principal=";
        final String own =
                "You have this permission only from this assignment. When you remove it, you lose it"
                        + " yourself.";
        grantAll(permission("3.staff", "ALL", "GRANT"), permission("3.everyone", "ALL", "GRANT"));
        assertEquals(List.of(ALL_LOST), show(path + "3.staff").select(".alert").eachText());
        assertEquals(List.of(ALL_LOST, own), show(path + "3.everyone").select(".alert").eachText());

        grantAll(permission("3.staff", "ALL", "DENY"));
        assertTrue(show(path + "3.staff").select(".alert").isEmpty());
        assertTrue(show("/activity/delete" + STORED).select(".alert").isEmpty());
    }

    private MockHttpServletRequestBuilder change(String... changes) {
        return post(URL + "/permission")
                .param("owner", "UP_SYSTEM")
                .param("activity", "ALL_PERMISSIONS")
                .param("target", "ALL")
                .param("change", changes);
    }

    @Test
    public void theEditorAsksBeforeAllPermissionsAreTakenAway() throws Exception {
        final IPermissionTarget everything = mock(IPermissionTarget.class);
        when(everything.getName()).thenReturn("Everything");
        when(provider.getTarget("ALL")).thenReturn(everything);
        grantAll(permission("3.staff", "ALL", "GRANT"), permission("3.everyone", "ALL", "GRANT"));
        final String own = "With this change, you lose this permission yourself.";

        assertAsks(List.of("Staff: Deny"), List.of(ALL_LOST), "", "DENY:3.staff");
        final Document page =
                assertAsks(
                        List.of("Everyone: Inherit"), List.of(ALL_LOST, own), "INHERIT:3.everyone");
        verify(tree, never()).assign(any(), any(), any(), any(), any());

        mvc.performWithCsrf(
                        ADMIN,
                        change(page.select("[name=change]").val())
                                .param("confirmed", page.select("[name=confirmed]").val()))
                .andExpect(status().isFound());
        verify(tree)
                .assign(
                        "3.everyone",
                        "UP_SYSTEM",
                        "ALL_PERMISSIONS",
                        "ALL",
                        Assignment.Type.INHERIT_DENY);

        // Nobody loses it
        mvc.performWithCsrf(ADMIN, change("GRANT:3.everyone")).andExpect(status().isFound());
        // A deny for the administrator takes away what comes from Everyone
        assertAsks(List.of(), List.of(own), "DENY:2.admin");
    }

    @Test
    public void theEditorAsksBeforeSomeoneLosesWhatTheyInherit() throws Exception {
        final IPermissionTarget everything = mock(IPermissionTarget.class);
        when(provider.getTarget("ALL")).thenReturn(everything);
        grantAll(permission("3.staff", "ALL", "GRANT"));

        // Amy inherits it from Staff, and the administrator doesn't have it
        assertAsks(List.of("Amy: Deny"), List.of(ALL_LOST), "DENY:2.a,b");
        mvc.performWithCsrf(ADMIN, change("INHERIT:2.a,b")).andExpect(status().isFound());
    }

    @Test
    public void asksAgainWhenMoreWouldBeLost() throws Exception {
        final IPermissionTarget everything = mock(IPermissionTarget.class);
        when(provider.getTarget("ALL")).thenReturn(everything);
        final IPermission own = permission("2.admin", "ALL", "GRANT");
        entity(EntityEnum.PERSON, "admin", "Admin", "2.admin");
        grantAll(own, permission("3.everyone", "ALL", "GRANT"));
        final String confirmed =
                assertAsks(List.of("Admin: Inherit"), List.of(ALL_LOST), "INHERIT:2.admin")
                        .select("[name=confirmed]")
                        .val();
        final String path =
                "/activity/delete?owner=UP_SYSTEM&activity=ALL_PERMISSIONS&principal=2.admin&target=ALL";
        assertEquals("false", show(path).select("[name=own]").val());

        // Someone removes the grant of Everyone before the administrator confirms
        grantAll(own);

        final Document page =
                mvc.content(
                        mvc.performWithCsrf(
                                        ADMIN,
                                        change("INHERIT:2.admin").param("confirmed", confirmed))
                                .andExpect(status().isOk())
                                .andReturn());
        assertEquals(2, page.select(".alert").size());
        verify(tree, never()).assign(any(), any(), any(), any(), any());

        mvc.performWithCsrf(ADMIN, post(URL + path).param("type", "GRANT").param("own", "false"))
                .andExpect(redirectedUrl(URL + path));
        verifyNothingWasDeleted();
        assertEquals(2, show(path).select(".alert").size());
        assertEquals("true", show(path).select("[name=own]").val());
        mvc.performWithCsrf(ADMIN, post(URL + path).param("type", "GRANT").param("own", "true"))
                .andExpect(status().isFound());
        verify(mvc.authorizationService()).removePermissions(any());
    }

    private Document assertAsks(List<String> taken, List<String> alerts, String... changes)
            throws Exception {
        final Document page =
                mvc.content(
                        mvc.performWithCsrf(ADMIN, change(changes))
                                .andExpect(status().isOk())
                                .andReturn());
        assertEquals(taken, page.select("ul li").eachText());
        assertEquals(alerts, page.select(".alert").eachText());
        assertEquals(
                URL + "/permission?owner=UP_SYSTEM&activity=ALL_PERMISSIONS&target=ALL&back=",
                page.select("a:contains(Cancel)").attr("href"));
        return page;
    }

    @Test
    public void findsOnlyWhatExistsAndTheUserMayView() throws Exception {
        for (final String path :
                List.of(
                        "/owner?owner=X",
                        "/activity?owner=UP_ERROR&activity=X",
                        "/activity?owner=X&activity=VIEW",
                        "/lookup/answer?principal=person:nobody",
                        "/lookup/answer?principal=portlet:1",
                        "/lookup/answer?principal=person:a%2Cb&permission=UP_ERROR:X")) {
            mvc.perform(ADMIN, get(URI.create(URL + path))).andExpect(status().isNotFound());
        }
        mvc.denying("a,b");
        mvc.perform(ADMIN, get(URI.create(URL + "/lookup/answer?principal=person:a%2Cb")))
                .andExpect(status().isNotFound());
    }

    @Test
    public void onlyShowsToAUserWhoMayNotEdit() throws Exception {
        allow(true, false);

        assertTrue(show("/activity" + ACTIVITY).select("tbody a, .btn-solid").isEmpty());
        for (final String path :
                List.of("/activity/target" + ACTIVITY, "/activity/delete" + STORED)) {
            mvc.perform(ADMIN, get(URI.create(URL + path))).andExpect(status().isForbidden());
        }
        mvc.performWithCsrf(ADMIN, delete("2.a,b", "DETAILS").param("type", "GRANT"))
                .andExpect(status().isForbidden());
        verifyNothingWasDeleted();
    }

    @Test
    public void showsNoAssignmentToAUserWhoMayNotViewThem() throws Exception {
        allow(false, true);

        show("");
        for (final String path :
                List.of(
                        "/activity" + ACTIVITY,
                        "/activity/target" + ACTIVITY,
                        "/activity/delete" + STORED,
                        "/lookup?who=a&what=b",
                        "/lookup/answer?principal=person:a%2Cb")) {
            mvc.perform(ADMIN, get(URI.create(URL + path))).andExpect(status().isForbidden());
        }
        mvc.performWithCsrf(ADMIN, delete("2.a,b", "DETAILS").param("type", "GRANT"))
                .andExpect(status().isForbidden());
        verifyNothingWasDeleted();
    }

    @Test
    public void everyStepNeedsThePortletsPermission() throws Exception {
        for (final String path :
                List.of(
                        "",
                        "/owner?owner=UP_ERROR",
                        "/activity" + ACTIVITY,
                        "/activity/target" + ACTIVITY,
                        "/activity/delete" + STORED,
                        "/lookup",
                        "/lookup/answer?principal=person:a",
                        "/permission" + ACTIVITY + "&target=DETAILS")) {
            mvc.perform(STUDENT, get(URI.create(URL + path))).andExpect(status().isForbidden());
            mvc.perform(GUEST, get(URI.create(URL + path)))
                    .andExpect(redirectedUrl(LOGIN_URL + URL + path.replaceAll("\\?.*", "")));
        }
        mvc.performWithCsrf(STUDENT, delete("2.a,b", "DETAILS")).andExpect(status().isForbidden());
        mvc.perform(ADMIN, delete("2.a,b", "DETAILS")).andExpect(status().isForbidden());
        verifyNothingWasDeleted();
    }
}
