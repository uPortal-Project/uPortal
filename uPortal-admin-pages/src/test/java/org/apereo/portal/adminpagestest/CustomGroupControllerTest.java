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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.adminpages.customgroup.CustomGroupController;
import org.apereo.portal.adminpages.customgroup.CustomGroups;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.services.GroupService;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Everyone holds Staff, and the user came from the step {@code /step}. */
public class CustomGroupControllerTest {

    private static final String PAGE = "/uPortal/admin/demo-page";
    private static final String URL = PAGE + "/custom-group";
    private static final String EVERYONE = "local.0";
    private static final String STAFF = "local.14";

    @AdminPage("demo-page")
    public static class DemoController extends CustomGroupController {
        public DemoController(CustomGroups customGroups) {
            super(customGroups);
        }
    }

    private final PagsService pagsService = mock(PagsService.class);
    private final GroupAdministrationHelper helper = mock(GroupAdministrationHelper.class);
    private final IGroupListHelper groups = mock(IGroupListHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final JsonEntityBean everyone = group(EVERYONE, "Everyone");
        everyone.addChild(group(STAFF, "Staff <b>"));
        when(groups.getRootEntity("group")).thenReturn(everyone);
        when(helper.isGroupOfPeople(EVERYONE)).thenReturn(true);
        mvc =
                new AdminPagesMvc("demo-page")
                        .withController(DemoController.class)
                        .withBean(PagsService.class, pagsService)
                        .withBean(GroupAdministrationHelper.class, helper)
                        .withBean(IGroupListHelper.class, groups);
    }

    private JsonEntityBean group(String id, String name) {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType(EntityEnum.GROUP);
        group.setId(id);
        group.setName(name);
        group.setTargetString(id);
        when(groups.getEntity(eq("group"), eq(id), anyBoolean())).thenReturn(group);
        return group;
    }

    private String submit(MockHttpServletRequestBuilder request) throws Exception {
        final String url =
                mvc.performWithCsrf(ADMIN, request).andReturn().getResponse().getRedirectedUrl();
        assertNotNull(url);
        return url;
    }

    private Document show(String url) throws Exception {
        return mvc.content(mvc.perform(ADMIN, get(url)).andExpect(status().isOk()).andReturn());
    }

    private static MockHttpServletRequestBuilder name(String name) {
        return post(URL).param("parent", EVERYONE).param("from", "/step").param("name", name);
    }

    @Test
    public void createsAGroupInSteps() throws Exception {
        assertEquals(
                PAGE + "/step",
                show(URL + "?parent=local.0&from=/step").select("a:contains(Cancel)").attr("href"));
        final String include = submit(name("Staff only"));
        submit(post(include).param("add", "group:" + STAFF));
        final String exclude = submit(post(include).param("next", ""));
        submit(post(exclude).param("add", "group:" + EVERYONE));
        final String review = submit(post(exclude).param("next", ""));
        final String description =
                "People who are in all of these groups: Staff <b>. They are in none of these:"
                        + " Everyone";
        assertEquals("Staff only", show(review).select("#name").val());
        assertEquals(description, show(review).select("form > p").text());
        verifyNoInteractions(pagsService);

        final IPersonAttributesGroupDefinition created =
                mock(IPersonAttributesGroupDefinition.class);
        final IEntityGroup parent = mock(IEntityGroup.class);
        when(pagsService.createPagsDefinition(any(), eq(parent), eq("Staff 2"), eq(description)))
                .thenReturn(created);
        try (MockedStatic<GroupService> groupService = mockStatic(GroupService.class)) {
            groupService.when(() -> GroupService.findGroup(EVERYONE)).thenReturn(parent);

            assertEquals(
                    PAGE + "/step?entity=group%3Alocal.0",
                    submit(post(review).param("name", "Staff 2")));
        }
        verify(pagsService).updatePagsDefinition(any(), eq(created));
    }

    @Test
    public void showsTheReviewAgainWhenAGroupIsGone() throws Exception {
        final String include = submit(name("Not staff"));
        submit(post(include).param("add", "group:" + EVERYONE));
        final String exclude = submit(post(include).param("next", ""));
        submit(post(exclude).param("add", "group:" + STAFF));
        final String review = submit(post(exclude).param("next", ""));
        assertTrue(show(review).select("[role=alert]").isEmpty());

        when(groups.getEntity("group", STAFF, false)).thenReturn(null);

        final Document again =
                mvc.content(
                        mvc.performWithCsrf(ADMIN, post(review).param("name", "Not staff"))
                                .andExpect(status().isOk())
                                .andReturn());
        assertEquals(
                List.of(
                        "The groups have changed since you saw them here. Check them, and save"
                                + " again.",
                        "These groups were deleted, or you may not view them any more. They are"
                                + " left out: Staff <b>"),
                again.select("[role=alert]").eachText());
        verifyNoInteractions(pagsService);
    }

    @Test
    public void needsAtLeastOneGroup() throws Exception {
        final String include = submit(name("Nobody"));
        final String exclude = submit(post(include).param("next", ""));
        final String review = submit(post(exclude).param("next", ""));

        assertEquals(
                "Choose at least one group to include or to exclude.",
                show(review).select("[role=alert]").text());
        assertEquals(review, submit(post(review).param("name", "Nobody")));
        verifyNoInteractions(pagsService);
    }

    @Test
    public void refusesANameThatPagsRefuses() throws Exception {
        for (final String name : List.of("four", "a/bcdef", "     ")) {
            final Document page =
                    mvc.content(
                            mvc.performWithCsrf(ADMIN, name(name))
                                    .andExpect(status().isOk())
                                    .andReturn());
            assertEquals(
                    "The name needs 5 to 500 characters and can't have / or \\",
                    page.select("#name-error").text());
        }
    }

    @Test
    public void returnsOnlyToAPathOfThePage() throws Exception {
        for (final String from : List.of("//example.org", "/../toggle", "step", "https://x.org")) {
            mvc.perform(ADMIN, get(URL).param("parent", EVERYONE).param("from", from))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    public void needsThePermissionToCreateInTheParentAtEachStep() throws Exception {
        // A category, and a group of a store that can't get members
        for (final Map.Entry<String, Integer> parent :
                Map.of("local.1", 404, "smartldap.1", 403).entrySet()) {
            mvc.perform(ADMIN, get(URL).param("parent", parent.getKey()).param("from", "/step"))
                    .andExpect(status().is(parent.getValue()));
        }
        final String include = submit(name("Staff only"));
        submit(post(include).param("add", "group:" + STAFF));
        final String review =
                submit(post(submit(post(include).param("next", ""))).param("next", ""));
        show(review);
        mvc.denying(IPermission.ALL_GROUPS_TARGET);

        mvc.performWithCsrf(ADMIN, name("Staff only")).andExpect(status().isForbidden());
        mvc.performWithCsrf(ADMIN, post(review).param("name", "Staff only"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(pagsService);
    }

    @Test
    public void testsEachGroup() {
        final IPersonAttributesGroupTestGroupDefinition testGroup =
                CustomGroups.testGroup(
                        mock(IPersonAttributesGroupDefinition.class),
                        List.of("Staff", "Faculty"),
                        List.of("Students"));

        assertEquals(
                Set.of("group-member=Staff", "group-member=Faculty", "not-group-member=Students"),
                testGroup.getTests().stream()
                        .map(test -> test.getAttributeName() + "=" + test.getTestValue())
                        .collect(Collectors.toSet()));
    }
}
