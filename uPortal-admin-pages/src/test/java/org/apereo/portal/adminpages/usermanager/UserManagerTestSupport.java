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
package org.apereo.portal.adminpages.usermanager;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.layout.IUserLayoutHelper;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.account.PersonForm;
import org.apereo.portal.portlets.account.PreferenceInputFactory;
import org.apereo.portal.portlets.account.UserAccountHelper;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IdentitySwapperManager;
import org.jsoup.nodes.Document;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Two users for the tests. Amy has a local account, and Lee comes from an LDAP server. The
 * administrator may do everything with both, except what needs a local account with Lee.
 */
final class UserManagerTestSupport {

    static final String URL = "/uPortal/admin/user-manager";
    static final String USER = URL + "/user";
    static final String AMY = "amy";
    static final String LEE = "lee & co";

    static final Preference DEPARTMENT =
            PreferenceInputFactory.createSingleTextPreference(
                    "department", "attribute.displayName.department");
    static final Preference MAIL =
            PreferenceInputFactory.createSingleTextPreference("mail", "attribute.displayName.mail");

    final IPersonLookupHelper lookup = mock(IPersonLookupHelper.class);
    final UserAccountHelper accounts = mock(UserAccountHelper.class);
    final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    final PermissionAssignments permissionAssignments = mock(PermissionAssignments.class);
    final IdentitySwapperManager identitySwapperManager = mock(IdentitySwapperManager.class);
    final IUserLayoutStore userLayoutStore = mock(IUserLayoutStore.class);
    final IUserLayoutHelper userLayoutHelper = mock(IUserLayoutHelper.class);
    final IUserIdentityStore userIdentityStore = mock(IUserIdentityStore.class);
    final IPermissionStore permissionStore = mock(IPermissionStore.class);
    final AdminPagesMvc mvc;

    UserManagerTestSupport() throws Exception {
        for (final String name : List.of(AMY, LEE)) {
            publish(name);
            when(accounts.hasEditPermission(any(), eq(name))).thenReturn(true);
            when(identitySwapperManager.canImpersonateUser(any(IPerson.class), eq(name)))
                    .thenReturn(true);
            when(userIdentityStore.getPortalUserId(name)).thenReturn(12);
        }
        final JsonEntityBean amy = new JsonEntityBean();
        amy.setPrincipalString("2.amy");
        when(groupListHelper.getEntity(eq("person"), eq(AMY), anyBoolean())).thenReturn(amy);
        when(permissionStore.select(null, "2.amy", null, null, null))
                .thenReturn(new IPermission[] {mock(IPermission.class), mock(IPermission.class)});
        when(accounts.countStoredMemberships(AMY)).thenReturn(3L);
        when(accounts.getNewUsernameProblem(AMY)).thenReturn("username.in.use");
        when(accounts.canEditUser(any(), eq(AMY))).thenReturn(true);
        when(accounts.canDeleteUser(any(), eq(AMY))).thenReturn(true);
        when(accounts.canCreateUser(any(), anyString())).thenReturn(true);
        when(accounts.getEditableUserAttributes(any())).thenReturn(List.of(DEPARTMENT, MAIL));
        when(accounts.getNewAccountForm())
                .thenAnswer(call -> new PersonForm(List.of(DEPARTMENT, MAIL)));
        when(accounts.getForm(AMY))
                .thenAnswer(
                        call -> {
                            final PersonForm form = new PersonForm(List.of(DEPARTMENT, MAIL));
                            form.setId(7);
                            form.setUsername(AMY);
                            form.getAttributes().put("department", values("Library"));
                            form.getAttributes().put("mail", values("a@example.org", "b@x.org"));
                            UserAccountHelper.INTERNAL_ATTRIBUTES.forEach(
                                    attribute ->
                                            form.getAttributes()
                                                    .put(attribute, values("internal")));
                            return form;
                        });
        mvc =
                new AdminPagesMvc("user-manager")
                        .withBean(IPersonLookupHelper.class, lookup)
                        .withBean(UserAccountHelper.class, accounts)
                        .withBean(IGroupListHelper.class, groupListHelper)
                        .withBean(PermissionAssignments.class, permissionAssignments)
                        .withBean(IdentitySwapperManager.class, identitySwapperManager)
                        .withBean(IUserLayoutStore.class, userLayoutStore)
                        .withBean(IUserLayoutHelper.class, userLayoutHelper)
                        .withBean(IUserIdentityStore.class, userIdentityStore)
                        .withBean(IPermissionStore.class, permissionStore)
                        .withBean(
                                GroupAdministrationHelper.class,
                                mock(GroupAdministrationHelper.class))
                        .withBean(PagsService.class, mock(PagsService.class))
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

    /** Lets the administrator view a user of this name. */
    void publish(String name) {
        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put("mail", List.of("x@example.org"));
        UserAccountHelper.INTERNAL_ATTRIBUTES.forEach(
                attribute -> attributes.put(attribute, List.of("internal")));
        when(lookup.findPerson(any(), eq(name)))
                .thenReturn(new SimplePersonAttributes(name, attributes));
    }

    static StringListAttribute values(String... values) {
        return new StringListAttribute(new ArrayList<>(List.of(values)));
    }

    Document show(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.content(mvc.perform(ADMIN, request).andExpect(status().isOk()).andReturn());
    }

    Document show(String url, String username) throws Exception {
        return show(get(url).param("username", username));
    }

    /** The page of a user that a redirect leads to, with its notice. */
    Document follow(String url, String username) throws Exception {
        // MockMvc leaves a plus in a URL as it is, so the parameter comes separately
        return show(
                get(USER)
                        .param("username", username)
                        .with(
                                request -> {
                                    request.setQueryString(url.substring(url.indexOf('?') + 1));
                                    return request;
                                }));
    }

    /** Posts a form with an error as the administrator, and returns the form that comes back. */
    Document postAgain(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.content(
                mvc.performWithCsrf(ADMIN, request).andExpect(status().isOk()).andReturn());
    }

    /** Posts a form as the administrator and returns where it leads. */
    String post(MockHttpServletRequestBuilder request) throws Exception {
        final MvcResult result =
                mvc.performWithCsrf(ADMIN, request.characterEncoding("UTF-8")).andReturn();
        assertEquals(302, result.getResponse().getStatus());
        final String url = result.getResponse().getRedirectedUrl();
        assertNotNull(url);
        return url;
    }
}
