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
package org.apereo.portal.adminpagestest;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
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
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.adminpages.permissioneditor.PermissionEditor;
import org.apereo.portal.adminpages.permissioneditor.PermissionEditorController;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriUtils;

/** Everyone inherits a refusal, and Students in it are granted the permission. */
public class PermissionEditorControllerTest {

    private static final String URL = "/uPortal/admin/demo-page/permission";
    private static final String QUERY =
            "?owner=UP_USERS&activity=VIEW_USER&target=amy%2B1&back=%2Fpermissions%3Fuser%3Damy";

    @AdminPage("demo-page")
    public static class DemoController extends PermissionEditorController {
        public DemoController(PermissionEditor editor) {
            super(editor);
        }
    }

    private final IPermissionAdministrationHelper helper =
            mock(IPermissionAdministrationHelper.class);
    private final PermissionAssignmentTree tree = mock(PermissionAssignmentTree.class);
    private final IGroupListHelper groups = mock(IGroupListHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getName()).thenReturn("View User");
        when(activity.getTargetProviderKey()).thenReturn("users");
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        when(owners.getPermissionOwner("UP_USERS")).thenReturn(owner);
        when(owners.getPermissionActivity("UP_USERS", "VIEW_USER")).thenReturn(activity);
        final IPermissionTarget target = mock(IPermissionTarget.class);
        when(target.getName()).thenReturn("Amy <b>");
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget("amy+1")).thenReturn(target);
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        when(providers.getTargetProvider("users")).thenReturn(provider);

        final JsonEntityBean everyone = group("local.0", "Everyone");
        final JsonEntityBean students = group("local.1", "Students");
        when(groups.getRootEntity("group")).thenReturn(everyone);
        person("ghost");
        person("cn=kim,ou=x");
        when(helper.getCurrentPrincipals(owner, activity, "amy+1")).thenReturn(Set.of("3.local.1"));
        final Assignment root =
                new Assignment("3.local.0", everyone, Assignment.Type.INHERIT_DENY)
                        .addChild(new Assignment("3.local.1", students, Assignment.Type.GRANT));
        when(tree.getAssignments(any(), eq("UP_USERS"), eq("VIEW_USER"), eq("amy+1")))
                .thenReturn(List.of(root));
        when(tree.assign(any(), any(), any(), any(), any())).thenReturn(true);
        allow(true, true);

        mvc =
                new AdminPagesMvc("demo-page")
                        .withController(DemoController.class)
                        .withBean(IPermissionAdministrationHelper.class, helper)
                        .withBean(PermissionAssignmentTree.class, tree)
                        .withBean(IGroupListHelper.class, groups)
                        .withBean(IPermissionOwnerDao.class, owners)
                        .withBean(PagsService.class, mock(PagsService.class))
                        .withBean(
                                GroupAdministrationHelper.class,
                                mock(GroupAdministrationHelper.class))
                        .withBean(IPermissionTargetProviderRegistry.class, providers);
    }

    private void allow(boolean view, boolean edit) {
        when(helper.canViewPermission(any(), eq("amy+1"))).thenReturn(view);
        when(helper.canEditPermission(any(), eq("amy+1"))).thenReturn(edit);
    }

    private JsonEntityBean group(String id, String name) {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType(EntityEnum.GROUP);
        group.setId(id);
        group.setName(name);
        group.setTargetString(id);
        group.setPrincipalString("3." + id);
        when(groups.getEntity(eq("group"), eq(id), anyBoolean())).thenReturn(group);
        when(groups.getEntityForPrincipal("3." + id)).thenReturn(group);
        return group;
    }

    private void person(String id) {
        final JsonEntityBean person = new JsonEntityBean();
        person.setEntityType(EntityEnum.PERSON);
        person.setId(id);
        person.setName(id);
        person.setTargetString(id);
        person.setPrincipalString("2." + id);
        when(groups.getEntity("person", id, false)).thenReturn(person);
        when(groups.getEntityForPrincipal("2." + id)).thenReturn(person);
    }

    private Document show(String url) throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, get(URI.create(url))).andExpect(status().isOk()).andReturn());
    }

    /** A form post with the permission that {@link #QUERY} names. */
    private static MockHttpServletRequestBuilder form(String url) {
        return post(url)
                .param("owner", "UP_USERS")
                .param("activity", "VIEW_USER")
                .param("target", "amy+1")
                .param("back", "/permissions?user=amy");
    }

    private void verifyNoChange() {
        verify(tree, never()).assign(any(), any(), any(), any(), any());
    }

    @Test
    public void showsWhoHasThePermission() throws Exception {
        final Document page = show(URL + QUERY);

        assertEquals("Edit Assignment for View User", page.select("h3").text());
        assertEquals("With target Amy <b>", page.select("h3 + p").text());
        assertEquals(List.of("Everyone", "Students"), page.select(".principal-name").eachText());
        assertEquals(
                List.of("Inherit (Deny)", "Grant"),
                page.select("select option[selected]").eachText());
        assertEquals("Students", page.select("li li .principal-name").text());
        assertEquals(
                "/uPortal/admin/demo-page/permissions?user=amy",
                page.select("a:contains(Back)").attr("href"));
    }

    @Test
    public void saysWhereTheMembersOfAGroupAre() throws Exception {
        final Assignment again =
                new Assignment(
                        "3.local.1", group("local.1", "Students"), Assignment.Type.INHERIT_DENY);
        again.setMembersAbove(true);
        final Assignment staff = new Assignment("3.local.2", group("local.2", "Staff"));
        when(tree.getAssignments(any(), any(), any(), any()))
                .thenReturn(List.of(staff.addChild(again)));

        assertEquals(
                "Students Members are listed above",
                show(URL + QUERY)
                        .select("li li label")
                        .first()
                        .select(".principal-name, small")
                        .stream()
                        .map(Element::text)
                        .collect(Collectors.joining(" ")));
        assertEquals(1, show(URL + QUERY).select("small").size());

        allow(true, false);
        assertEquals(
                "Students Members are listed above Inherit (Deny)",
                show(URL + QUERY).select("li li").text());
    }

    @Test
    public void savesOnlyWhatTheUserChanged() throws Exception {
        final Document form = show(URL + QUERY);
        assertEquals(
                List.of(
                        "",
                        "GRANT:3.local.0",
                        "DENY:3.local.0",
                        "INHERIT:3.local.1",
                        "",
                        "DENY:3.local.1"),
                form.select("select option").eachAttr("value"));

        final String url =
                redirect(
                        form(URL)
                                .param("change", "DENY:3.local.0", "", "INHERIT:3.local.1")
                                .param("change", "GRANT:2.cn=kim,ou=x"));

        verify(tree).assign("3.local.0", "UP_USERS", "VIEW_USER", "amy+1", Assignment.Type.DENY);
        verify(tree)
                .assign(
                        "3.local.1",
                        "UP_USERS",
                        "VIEW_USER",
                        "amy+1",
                        Assignment.Type.INHERIT_DENY);
        verify(tree)
                .assign("2.cn=kim,ou=x", "UP_USERS", "VIEW_USER", "amy+1", Assignment.Type.GRANT);
        verify(tree, times(3)).assign(any(), any(), any(), any(), any());
        assertEquals("The permission was saved.", show(url).select("[role=status]").text());
        assertShown("3.local.1", "3.local.0", "2.cn=kim,ou=x");
    }

    /** A URL with all of them would be too long for the server. */
    @Test
    public void keepsTheUrlShortForAThousandPeople() throws Exception {
        final String[] changes = new String[1000];
        final Set<String> principals = new LinkedHashSet<>(Set.of("3.local.1"));
        for (int i = 0; i < changes.length; i++) {
            final String name = "somebody.with.a.long.name." + i + "@example.org";
            person(name);
            principals.add("2." + name);
            changes[i] = "GRANT:2." + name;
        }

        final String url = redirect(form(URL).param("change", changes));

        assertTrue(url.length() < 300, url);
        show(url);
        assertShown(principals.toArray(new String[0]));
        final String picker =
                redirect(form(URL + "/principals").param("shown", url.replaceAll(".*shown=", "")));
        assertEquals(1001, show(picker).select(".selection-basket li").size());
        final String chosen = redirect(post(picker).param("next", ""));
        assertTrue(chosen.length() < 300, chosen);
        show(chosen);
        assertShown(principals.toArray(new String[0]));
    }

    @Test
    public void showsTheAssignmentsWhenTheDraftIsGone() throws Exception {
        show(URL + QUERY + "&shown=gone");

        assertShown("3.local.1");
    }

    /** The principals that the page asked the tree for, the last time it was shown. */
    private void assertShown(String... principals) {
        @SuppressWarnings("unchecked")
        final ArgumentCaptor<Collection<String>> shown = ArgumentCaptor.forClass(Collection.class);
        verify(tree, atLeastOnce()).getAssignments(shown.capture(), any(), any(), any());
        assertEquals(Set.of(principals), Set.copyOf(shown.getValue()));
    }

    private String redirect(MockHttpServletRequestBuilder request) throws Exception {
        final String url =
                mvc.performWithCsrf(ADMIN, request).andReturn().getResponse().getRedirectedUrl();
        assertNotNull(url);
        return url;
    }

    @Test
    public void refusesWhatTheFormCannotSend() throws Exception {
        for (final String change :
                List.of(
                        "GRANT",
                        "SUPER:3.local.0",
                        "GRANT:nonsense",
                        "GRANT:99.x",
                        "GRANT:2.ghost")) {
            mvc.performWithCsrf(ADMIN, form(URL).param("change", "DENY:3.local.0", change))
                    .andExpect(status().isBadRequest());
        }
        // Not even the change that was right
        verifyNoChange();
    }

    @Test
    public void takesAPermissionFromAPersonWhoHasLeft() throws Exception {
        redirect(form(URL).param("change", "INHERIT:2.ghost"));

        verify(tree)
                .assign("2.ghost", "UP_USERS", "VIEW_USER", "amy+1", Assignment.Type.INHERIT_DENY);
    }

    @Test
    public void choosesMorePeopleAndGroups() throws Exception {
        final String url = redirect(form(URL + "/principals"));
        assertTrue(url.startsWith(URL + "/principals/"), url);
        final Document picker = show(url);
        assertEquals("Students Remove Students", picker.select(".selection-basket").text());
        assertEquals(
                "Add a custom group to Everyone",
                picker.select("a[href*=/demo-page/custom-group]").text());

        mvc.performWithCsrf(ADMIN, post(url).param("add", "group:local.0"))
                .andExpect(redirectedUrl(url));
        show(redirect(post(url).param("next", "")));

        assertShown("3.local.1", "3.local.0");
        verifyNoChange();
    }

    @Test
    public void onlyShowsToAUserWhoMayNotEdit() throws Exception {
        allow(true, false);

        final Document page = show(URL + QUERY);

        assertTrue(page.select("select, button").isEmpty());
        assertEquals(
                List.of("Everyone Inherit (Deny)", "Students Grant"),
                page.select("span.assignment").eachText());
        refusesEveryPost();
    }

    @Test
    public void refusesAUserWhoMayNotViewPermissions() throws Exception {
        allow(false, true);

        mvc.perform(ADMIN, get(URI.create(URL + QUERY))).andExpect(status().isForbidden());
        refusesEveryPost();
    }

    private void refusesEveryPost() throws Exception {
        mvc.performWithCsrf(ADMIN, form(URL).param("change", "DENY:3.local.1"))
                .andExpect(status().isForbidden());
        mvc.performWithCsrf(ADMIN, form(URL + "/principals")).andExpect(status().isForbidden());
        verifyNoChange();
    }

    @Test
    public void findsOnlyPermissionsThatExist() throws Exception {
        when(helper.canViewPermission(any(), any())).thenReturn(true);
        for (final String query :
                List.of(
                        "?owner=X&activity=VIEW_USER&target=amy%2B1",
                        "?owner=UP_USERS&activity=X&target=amy%2B1",
                        "?owner=UP_USERS&activity=VIEW_USER&target=x")) {
            mvc.perform(ADMIN, get(URI.create(URL + query))).andExpect(status().isNotFound());
        }
        mvc.perform(ADMIN, get(URL + "?owner=UP_USERS")).andExpect(status().isBadRequest());
    }

    @Test
    public void keepsTheBackLinkBelowThePage() throws Exception {
        for (final String back :
                List.of("javascript:alert(1)", "/../../Logout", "/%2e%2e/x", "//x.org", "/a\\b")) {
            final Document page =
                    show(
                            URL
                                    + "?owner=UP_USERS&activity=VIEW_USER&target=amy%2B1&back="
                                    + UriUtils.encode(back, StandardCharsets.UTF_8));

            assertEquals(
                    "/uPortal/admin/demo-page", page.select("a:contains(Back)").attr("href"), back);
        }
    }
}
