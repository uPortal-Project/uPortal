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
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.EVERYONE;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.STAFF;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class GroupsControllerTest {

    private static final String GROUP = URL + "/group";

    private GroupsManagerTestSupport groups;

    @BeforeEach
    public void setUp() throws Exception {
        groups = new GroupsManagerTestSupport();
    }

    @Test
    public void everyStepNeedsThePortletsPermission() throws Exception {
        for (final String step :
                List.of(
                        "",
                        "/select?type=group",
                        "/select/x",
                        "/group?key=local.0",
                        "/group/details?key=local.0",
                        "/group/permissions?key=local.0",
                        "/group/delete?key=local.0",
                        "/group/new?parent=local.0",
                        "/group/members?key=local.0",
                        "/permission?owner=x&activity=x&target=x",
                        "/permission/principals/x",
                        "/draft/x",
                        "/draft/x/details",
                        "/draft/x/members",
                        "/custom-group?parent=local.0&from=x",
                        "/custom-group/x",
                        "/custom-group/x/include")) {
            groups.mvc.perform(STUDENT, get(URL + step)).andExpect(status().isForbidden());
            groups.mvc
                    .perform(GUEST, get(URL + step))
                    .andExpect(redirectedUrl(LOGIN_URL + URL + step.replaceAll("\\?.*", "")));
        }
        for (final String step :
                List.of(
                        "/select/x",
                        "/group/details?key=local.0",
                        "/group/delete?key=local.0",
                        "/group/new?parent=local.0",
                        "/permission",
                        "/permission/principals",
                        "/permission/principals/x",
                        "/draft/x",
                        "/draft/x/details",
                        "/draft/x/members",
                        "/custom-group?parent=local.0&from=x&name=Custom",
                        "/custom-group/x?name=Custom",
                        "/custom-group/x/include")) {
            groups.mvc.performWithCsrf(STUDENT, post(URL + step)).andExpect(status().isForbidden());
            groups.mvc.perform(ADMIN, post(URL + step)).andExpect(status().isForbidden());
        }
        verify(groups.helper, never()).deleteGroup(anyString(), any());
        verify(groups.helper, never()).updateGroupDetails(any(), any());
    }

    @Test
    public void findsAGroup() throws Exception {
        final String select = groups.start(get(URL + "/select").param("type", "group"));

        // Browse, choose the group that is browsed, and go on
        Document page = groups.show(select);
        assertEquals("Everyone", page.select(".entity-browser h4.title > span").text());
        assertEquals("Staff <b>", page.select(".group .member-list a").text());
        assertEquals("group:local.0", page.select("h4.title button[name=add]").val());
        assertEquals(select, groups.post(post(select).param("add", "group:local.0")));
        page = groups.show(select);
        assertEquals("group:local.0", page.select("h4.title button[name=remove]").val());
        assertTrue(page.select("h4.title button").hasAttr("autofocus"));

        // Another choice replaces it
        groups.post(post(select).param("add", "group:local.14"));
        assertEquals(Set.of("group:local.14"), GroupsManagerTestSupport.keys(groups.show(select)));
        assertEquals(GROUP + "?key=local.14", groups.post(post(select).param("next", "")));
    }

    @Test
    public void asksForAChoiceBeforeGoingOn() throws Exception {
        final String select = groups.start(get(URL + "/select").param("type", "group"));

        assertEquals(select, groups.post(post(select).param("next", "")));
        assertEquals("Choose one first.", groups.show(select).select("[role=alert]").text());
    }

    @Test
    public void startsAgainWhenTheStepIsGone() throws Exception {
        assertEquals(URL, groups.start(get(URL + "/select/no-such-draft")));
        assertEquals(
                "This step is no longer available. Start again here.",
                groups.show(URL).select("[role=status]").text());
    }

    @Test
    public void showsAGroupWithWhatTheUserMayDo() throws Exception {
        final Document page = groups.show(GROUP + "?key=" + EVERYONE);

        assertEquals("Everyone", page.select("h3").text());
        assertEquals(List.of("Staff <b>"), page.select(".group-member a").eachText());
        assertEquals("Amy", page.select(".group-member span").text());
        assertEquals(
                List.of("Edit", "View Permissions", "Delete", "Create Member Group"),
                page.select(".buttons a").eachText());

        groups.allow(true, false, false, false);
        final Document readOnly = groups.show(GROUP + "?key=" + EVERYONE);
        assertEquals("View Permissions", readOnly.select(".buttons a").text());
        assertTrue(readOnly.select("a[href*=members]").isEmpty());

        groups.mvc.denying(STAFF);
        assertEquals(
                "Amy 1 more that you may not view.",
                groups.show(GROUP + "?key=" + EVERYONE)
                        .select(".group-member, .group-member + p")
                        .text());
    }

    @Test
    public void refusesAGroupThatTheUserMayNotView() throws Exception {
        groups.allow(false, true, true, true);

        groups.mvc
                .perform(ADMIN, get(GROUP).param("key", EVERYONE))
                .andExpect(status().isForbidden());
        groups.mvc
                .perform(ADMIN, get(GROUP + "/permissions").param("key", EVERYONE))
                .andExpect(status().isForbidden());
    }

    @Test
    public void refusesToChangeAGroupThatItsStoreCannotChange() throws Exception {
        when(groups.helper.isEditable(STAFF)).thenReturn(false);
        when(groups.helper.isDeletable(STAFF)).thenReturn(false);

        assertEquals(
                List.of("View Permissions"),
                groups.show(GROUP + "?key=" + STAFF).select(".buttons a").eachText());
        for (final String step : List.of("/details?key=", "/delete?key=", "/new?parent=")) {
            groups.mvc.perform(ADMIN, get(GROUP + step + STAFF)).andExpect(status().isForbidden());
            groups.mvc
                    .performWithCsrf(ADMIN, post(GROUP + step + STAFF).param("name", "x"))
                    .andExpect(status().isForbidden());
        }
        groups.mvc
                .perform(ADMIN, get(GROUP + "/members").param("key", STAFF))
                .andExpect(status().isForbidden());
        verify(groups.helper, never()).updateGroupDetails(any(), any());
        verify(groups.helper, never()).deleteGroup(anyString(), any());
    }

    @Test
    public void answers404ForAGroupThatDoesNotExist() throws Exception {
        // Nobody has a permission on a group that was deleted, administrators included
        groups.allow(false, false, false, false);
        groups.mvc
                .perform(ADMIN, get(GROUP).param("key", "local.999"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void savesDetailsInAnyScript() throws Exception {
        final String name = "Zoë Ñandú 李小龍 😀";

        assertEquals(
                GROUP + "?key=local.14",
                groups.post(
                        post(GROUP + "/details?key=" + STAFF)
                                .param("name", name)
                                .param("description", "Équipe")));

        final ArgumentCaptor<GroupForm> saved = ArgumentCaptor.forClass(GroupForm.class);
        verify(groups.helper).updateGroupDetails(saved.capture(), any());
        assertEquals(STAFF, saved.getValue().getKey());
        assertEquals(name, saved.getValue().getName());
        assertEquals("Équipe", saved.getValue().getDescription());
        assertEquals(
                name + " was saved.",
                groups.show(GROUP + "?key=" + STAFF).select("[role=status]").text());
    }

    @Test
    public void showsTheFormAgainWithItsErrors() throws Exception {
        final Document page =
                groups.mvc.content(
                        groups.mvc
                                .performWithCsrf(
                                        ADMIN,
                                        post(GROUP + "/details?key=" + STAFF)
                                                .param("name", " ")
                                                .param("description", "😀".repeat(256)))
                                .andExpect(status().isOk())
                                .andReturn());

        assertEquals("Please enter a name", page.select("#name-error").text());
        assertEquals("At most 255 characters", page.select("#description-error").text());
        assertEquals("name-error", page.select("#name").attr("aria-describedby"));
        assertTrue(page.select("#name").hasAttr("autofocus"));
        assertEquals("😀".repeat(256), page.select("#description").val());
        verify(groups.helper, never()).updateGroupDetails(any(), any());
    }

    @Test
    public void listsPermissions() throws Exception {
        final JsonPermission permission = new JsonPermission();
        permission.setOwnerKey("UP_GROUPS");
        permission.setOwnerName("Groups");
        permission.setActivityKey("VIEW_GROUP");
        permission.setTargetKey("local.1&2");
        permission.setInherited(true);
        when(groups.permissionAssignments.getAssignmentsForEntity(groups.staff, true))
                .thenReturn(List.of(permission));

        final Document page = groups.show(GROUP + "/permissions?key=" + STAFF);

        assertEquals(
                List.of("Groups", "local.1&2", "VIEW_GROUP (Inherited)", "Edit VIEW_GROUP"),
                page.select("tbody td").eachText());
        assertEquals(
                URL
                        + "/permission?owner=UP_GROUPS&activity=VIEW_GROUP&target=local.1%262"
                        + "&back=/group/permissions?key%3Dlocal.14",
                page.select("tbody a").attr("href"));
        assertEquals("No permissions", page.select("h4 + p").text());
    }

    @Test
    public void deletesAGroupOnceConfirmed() throws Exception {
        assertEquals(
                "Delete Group Staff <b>",
                groups.show(GROUP + "/delete?key=" + STAFF).select("h3").text());
        verify(groups.helper, never()).deleteGroup(anyString(), any());

        assertEquals(URL, groups.post(post(GROUP + "/delete?key=" + STAFF)));
        verify(groups.helper).deleteGroup(eq(STAFF), any());
    }

    @Test
    public void checksThePermissionOfEachChange() throws Exception {
        groups.allow(true, false, false, false);

        for (final String step : List.of("/details", "/delete")) {
            groups.mvc
                    .perform(ADMIN, get(GROUP + step + "?key=" + STAFF))
                    .andExpect(status().isForbidden());
            groups.mvc
                    .performWithCsrf(ADMIN, post(GROUP + step + "?key=" + STAFF).param("name", "x"))
                    .andExpect(status().isForbidden());
        }
        verify(groups.helper, never()).deleteGroup(anyString(), any());
        verify(groups.helper, never()).updateGroupDetails(any(), any());
    }
}
