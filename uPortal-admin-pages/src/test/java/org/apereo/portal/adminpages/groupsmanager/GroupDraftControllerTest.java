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
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.EVERYONE;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.STAFF;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.URL;
import static org.apereo.portal.adminpages.groupsmanager.GroupsManagerTestSupport.keys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class GroupDraftControllerTest {

    private static final String NEW = URL + "/group/new?parent=" + EVERYONE;

    private GroupsManagerTestSupport groups;

    @BeforeEach
    public void setUp() throws Exception {
        groups = new GroupsManagerTestSupport();
    }

    @Test
    public void createsAGroupInSteps() throws Exception {
        assertEquals("Edit Group Details", groups.show(NEW).select("h3").text());

        // Details, members, review. Nothing is saved on the way
        final String members =
                groups.post(post(NEW).param("name", "Clubs").param("description", "Student clubs"));
        assertTrue(members.matches(URL + "/draft/[0-9a-f-]{36}/members"), members);
        assertEquals("Next", groups.show(members).select("button[name=next]").text());
        when(groups.groupListHelper.search("person", "amy")).thenReturn(Set.of(groups.amy));
        assertEquals(
                "person:amy",
                groups.show(members + "?q=amy").select(".search-list button[name=add]").val());
        assertEquals(
                members + "?q=amy",
                groups.post(post(members).param("add", "person:amy").param("q", "amy")));
        final String review = groups.post(post(members).param("next", ""));
        final Document page = groups.show(review);
        assertEquals("Clubs", page.select("h3").text());
        assertEquals("Amy", page.select(".group-member li").text());
        verify(groups.helper, never()).createGroup(any(), any(), any());

        // Back to the details, which are still there
        assertEquals("Clubs", groups.show(review + "/details").select("#name").val());
        assertEquals(members, groups.post(post(review + "/details").param("name", "Clubs 2")));

        assertEquals(URL + "/group?key=local.0", groups.post(post(review)));
        final ArgumentCaptor<GroupForm> created = ArgumentCaptor.forClass(GroupForm.class);
        verify(groups.helper).createGroup(created.capture(), eq(groups.everyone), any());
        assertEquals("Clubs 2", created.getValue().getName());
        assertEquals("group", created.getValue().getType());
        assertEquals(List.of(groups.amy), created.getValue().getMembers());

        // The draft is gone, so the browser's Back button doesn't create it twice
        assertEquals(URL, groups.start(get(review)));
        assertEquals(URL, groups.post(post(review)));
        verify(groups.helper).createGroup(any(), any(), any());
    }

    @Test
    public void changesTheMembersOfAGroup() throws Exception {
        final String members = groups.start(get(URL + "/group/members").param("key", EVERYONE));
        final Document page = groups.show(members);
        assertEquals(Set.of("group:local.14", "person:amy"), keys(page));
        assertEquals("Save", page.select("button[name=next]").text());
        assertTrue(page.select("button[name=back]").isEmpty());

        groups.post(post(members).param("remove", "person:amy"));
        verify(groups.helper, never()).updateGroupMembers(any(), any(), any(), any());

        assertEquals(URL + "/group?key=local.0", groups.post(post(members).param("next", "")));
        verify(groups.helper)
                .updateGroupMembers(eq(EVERYONE), eq(List.of()), eq(List.of(groups.amy)), any());
    }

    @Test
    public void keepsAMemberThatTheUserMayNotView() throws Exception {
        groups.mvc.denying("amy");
        final String members = groups.start(get(URL + "/group/members").param("key", EVERYONE));
        assertEquals(Set.of("group:local.14"), keys(groups.show(members)));

        groups.post(post(members).param("next", ""));

        verify(groups.helper).updateGroupMembers(eq(EVERYONE), eq(List.of()), eq(List.of()), any());
    }

    @Test
    public void cancelsWithoutAChange() throws Exception {
        final String members = groups.start(get(URL + "/group/members").param("key", STAFF));

        assertEquals(URL + "/group?key=local.14", groups.post(post(members).param("cancel", "")));

        verify(groups.helper, never()).updateGroupMembers(any(), any(), any(), any());
        assertEquals(URL, groups.start(get(members)));
    }

    @Test
    public void savesOnlyWhatTheUserChanged() throws Exception {
        final String members = groups.start(get(URL + "/group/members").param("key", STAFF));
        groups.post(post(members).param("add", "person:amy"));

        // Someone else adds a member in the meantime
        groups.staff.addChild(GroupsManagerTestSupport.entity(EntityEnum.PERSON, "bob", "Bob"));
        groups.post(post(members).param("next", ""));

        verify(groups.helper)
                .updateGroupMembers(eq(STAFF), eq(List.of(groups.amy)), eq(List.of()), any());
    }

    @Test
    public void refusesACircularMembership() throws Exception {
        when(groups.helper.findCircularMembers(any(), eq(List.of(groups.everyone))))
                .thenReturn(List.of(groups.everyone));
        final String message =
                "These can't be members, because they are the group itself or groups above it:"
                        + " Everyone";

        final String change = groups.start(get(URL + "/group/members").param("key", STAFF));
        groups.post(post(change).param("add", "group:" + EVERYONE));
        assertEquals(change, groups.post(post(change).param("next", "")));
        assertEquals(message, groups.show(change).select("[role=status]").text());

        final String create = groups.post(post(NEW).param("name", "Clubs"));
        groups.post(post(create).param("add", "group:" + EVERYONE));
        assertEquals(create, groups.post(post(create).param("next", "")));
        assertEquals(create, groups.post(post(create.replace("/members", ""))));
        assertEquals(message, groups.show(create).select("[role=status]").text());

        verify(groups.helper, never()).updateGroupMembers(any(), any(), any(), any());
        verify(groups.helper, never()).createGroup(any(), any(), any());
    }

    @Test
    public void theStepsOfANewGroupRefuseADraftOfAnExistingOne() throws Exception {
        final String draft =
                groups.start(get(URL + "/group/members").param("key", STAFF))
                        .replace("/members", "");

        for (final String step : List.of("", "/details")) {
            groups.mvc.perform(ADMIN, get(draft + step)).andExpect(status().isNotFound());
            groups.mvc
                    .performWithCsrf(ADMIN, post(draft + step).param("name", "Copy"))
                    .andExpect(status().isNotFound());
        }
        verify(groups.helper, never()).createGroup(any(), any(), any());
    }

    @Test
    public void refusesWhatCannotBeChosen() throws Exception {
        final String members = groups.start(get(URL + "/group/members").param("key", STAFF));

        for (final String key : List.of("portlet:1", "group:local.999", "nonsense", "x:y")) {
            groups.mvc
                    .performWithCsrf(ADMIN, post(members).param("add", key))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    public void checksThePermissionAgainWhenItSaves() throws Exception {
        final String create = groups.post(post(NEW).param("name", "Clubs"));
        final String change = groups.start(get(URL + "/group/members").param("key", STAFF));
        final String review = groups.post(post(create).param("next", ""));
        groups.allow(true, false, false, false);

        groups.mvc.performWithCsrf(ADMIN, post(review)).andExpect(status().isForbidden());
        groups.mvc
                .performWithCsrf(ADMIN, post(change).param("next", ""))
                .andExpect(status().isForbidden());
        groups.mvc.perform(ADMIN, get(NEW)).andExpect(status().isForbidden());

        verify(groups.helper, never()).createGroup(any(), any(), any());
        verify(groups.helper, never()).updateGroupMembers(any(), any(), any(), any());
    }

    @Test
    public void answers403WhenTheServiceRefuses() throws Exception {
        final String change = groups.start(get(URL + "/group/members").param("key", STAFF));
        doThrow(new RuntimeAuthorizationException("admin", "EDIT_GROUP", STAFF))
                .when(groups.helper)
                .updateGroupMembers(any(), any(), any(), any());

        groups.mvc
                .performWithCsrf(ADMIN, post(change).param("next", ""))
                .andExpect(status().isForbidden());
    }
}
