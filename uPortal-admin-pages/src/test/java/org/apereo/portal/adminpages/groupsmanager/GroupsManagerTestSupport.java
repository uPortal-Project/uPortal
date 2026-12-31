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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.jsoup.nodes.Document;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Two groups for the tests: {@code Everyone} holds {@code Staff} and the person Amy. The
 * administrator has every permission on them. A test takes one away with {@link #helper}.
 */
final class GroupsManagerTestSupport {

    static final String URL = "/uPortal/admin/groups-manager";
    static final String EVERYONE = "local.0";
    static final String STAFF = "local.14";

    final GroupAdministrationHelper helper = mock(GroupAdministrationHelper.class);
    final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    final PermissionAssignments permissionAssignments = mock(PermissionAssignments.class);
    final PagsService pagsService = mock(PagsService.class);
    final AdminPagesMvc mvc;
    final JsonEntityBean everyone = entity(EntityEnum.GROUP, EVERYONE, "Everyone");
    final JsonEntityBean staff = entity(EntityEnum.GROUP, STAFF, "Staff <b>");
    final JsonEntityBean amy = entity(EntityEnum.PERSON, "amy", "Amy");

    GroupsManagerTestSupport() throws Exception {
        everyone.addChild(staff);
        everyone.addChild(amy);
        for (final JsonEntityBean entity : new JsonEntityBean[] {everyone, staff, amy}) {
            when(groupListHelper.getEntity(
                            eq(entity.getEntityType().toString()),
                            eq(entity.getId()),
                            any(Boolean.class)))
                    .thenReturn(entity);
        }
        when(groupListHelper.getRootEntity("group")).thenReturn(everyone);
        when(helper.getGroupForm(anyString())).thenThrow(new IllegalArgumentException());
        publish(everyone);
        publish(staff);
        allow(true, true, true, true);
        when(helper.isEditable(anyString())).thenReturn(true);
        when(helper.isDeletable(anyString())).thenReturn(true);
        mvc =
                new AdminPagesMvc("groups-manager")
                        .withBean(GroupAdministrationHelper.class, helper)
                        .withBean(IGroupListHelper.class, groupListHelper)
                        .withBean(PermissionAssignments.class, permissionAssignments)
                        .withBean(PagsService.class, pagsService)
                        .withBean(IPermissionOwnerDao.class, mock(IPermissionOwnerDao.class))
                        .withBean(
                                IPermissionTargetProviderRegistry.class,
                                mock(IPermissionTargetProviderRegistry.class))
                        .withBean(
                                IPermissionAdministrationHelper.class,
                                mock(IPermissionAdministrationHelper.class))
                        .withBean(
                                PermissionAssignmentTree.class,
                                mock(PermissionAssignmentTree.class));
    }

    static JsonEntityBean entity(EntityEnum type, String id, String name) {
        final JsonEntityBean entity = new JsonEntityBean();
        entity.setEntityType(type);
        entity.setId(id);
        entity.setName(name);
        entity.setTargetString(id);
        entity.setPrincipalString("3." + id);
        return entity;
    }

    void publish(JsonEntityBean group) {
        // A new form each time, as the helper makes one
        doAnswer(
                        call -> {
                            final GroupForm form = new GroupForm();
                            form.setKey(group.getId());
                            form.setName(group.getName());
                            form.setDescription("About " + group.getName());
                            form.setCreatorId("system");
                            form.setType(group.getEntityType().toString());
                            group.getChildren().forEach(form::addMember);
                            return form;
                        })
                .when(helper)
                .getGroupForm(group.getId());
    }

    /** What the user may do with every group. */
    void allow(boolean view, boolean edit, boolean delete, boolean create) {
        when(helper.canViewGroup(any(), anyString())).thenReturn(view);
        when(helper.canEditGroup(any(), anyString())).thenReturn(edit);
        when(helper.canDeleteGroup(any(), anyString())).thenReturn(delete);
        when(helper.canCreateMemberGroup(any(), anyString())).thenReturn(create);
    }

    Document show(String url) throws Exception {
        return mvc.content(mvc.perform(ADMIN, get(url)).andExpect(status().isOk()).andReturn());
    }

    /** Follows the redirect of a GET that starts a step, and returns where it leads. */
    String start(MockHttpServletRequestBuilder request) throws Exception {
        return redirect(mvc.perform(ADMIN, request).andReturn());
    }

    /** Posts a form as the administrator and returns where it leads. */
    String post(MockHttpServletRequestBuilder request) throws Exception {
        return redirect(mvc.performWithCsrf(ADMIN, request).andReturn());
    }

    private static String redirect(MvcResult result) {
        assertEquals(302, result.getResponse().getStatus());
        final String url = result.getResponse().getRedirectedUrl();
        assertNotNull(url);
        return url;
    }

    static Set<String> keys(Document page) {
        return Set.copyOf(page.select(".selection-basket button").eachAttr("value"));
    }
}
