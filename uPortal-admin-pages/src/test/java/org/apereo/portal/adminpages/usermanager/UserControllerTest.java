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
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.AMY;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.LEE;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.URL;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpSession;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.portlet.PortletPreferences;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.account.GroupedPersonAttribute;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper.PeopleShown;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class UserControllerTest {

    /** Every step that changes something, for a user. */
    private static final List<String> CHANGES =
            List.of("/edit", "/delete", "/layout", "/impersonate");

    private UserManagerTestSupport users;

    @BeforeEach
    public void setUp() throws Exception {
        users = new UserManagerTestSupport();
        when(users.accounts.groupPersonAttributes(any(), any()))
                .thenAnswer(
                        call -> {
                            final GroupedPersonAttribute mail =
                                    new GroupedPersonAttribute(
                                            "Email <b>", List.of("<i>@example.org"), "mail");
                            mail.getAttributeNames().add("email");
                            return List.of(mail);
                        });
        when(users.accounts.getParentGroups(anyString()))
                .thenReturn(List.of(group("local.0", "Everyone"), group("local.9", "Hidden")));
        users.mvc.denying("local.9");

        final Hashtable<Integer, IUserProfile> profiles = new Hashtable<>();
        profiles.put(1, profile("default", "Default"));
        profiles.put(2, profile("mobileDefault", "Mobile"));
        when(users.userLayoutStore.getSystemProfileList()).thenReturn(profiles);
    }

    private static JsonEntityBean group(String id, String name) {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType(EntityEnum.GROUP);
        group.setId(id);
        group.setName(name);
        group.setTargetString(id);
        return group;
    }

    private static IUserProfile profile(String fname, String name) {
        final IUserProfile profile = mock(IUserProfile.class);
        when(profile.getProfileFname()).thenReturn(fname);
        when(profile.getProfileName()).thenReturn(name);
        return profile;
    }

    @Test
    public void everyStepNeedsThePortletsPermission() throws Exception {
        for (final String step :
                List.of(
                        "",
                        "/find",
                        "/new",
                        "/user?username=amy",
                        "/user/edit?username=amy",
                        "/user/permissions?username=amy",
                        "/user/layout?username=amy",
                        "/user/delete?username=amy",
                        "/permission?owner=x&activity=x&target=x")) {
            users.mvc.perform(STUDENT, get(URL + step)).andExpect(status().isForbidden());
            users.mvc
                    .perform(GUEST, get(URL + step))
                    .andExpect(redirectedUrl(LOGIN_URL + URL + step.replaceAll("\\?.*", "")));
        }
        for (final String step :
                List.of(
                        "/new?username=new",
                        "/user/edit?username=amy",
                        "/user/layout?username=amy",
                        "/user/delete?username=amy",
                        "/user/impersonate?username=amy",
                        "/permission")) {
            users.mvc.performWithCsrf(STUDENT, post(URL + step)).andExpect(status().isForbidden());
            // Without the CSRF token
            users.mvc.perform(ADMIN, post(URL + step)).andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    private void verifyNothingChanged() {
        verify(users.accounts, never()).createAccount(any(), any());
        verify(users.accounts, never()).updateAccount(any(), any());
        verify(users.accounts, never()).deleteAccount(any(), any());
        verifyNoInteractions(users.userLayoutHelper);
        verify(users.identitySwapperManager, never())
                .impersonateUser(any(HttpSession.class), any(), any(), any());
    }

    @Test
    public void refusesAUserWhomTheAdministratorMayNotView() throws Exception {
        final List<String> names = List.of("nobody", "Zoë 李");
        for (final String name : names) {
            // The other permissions don't help
            when(users.accounts.canEditUser(any(), eq(name))).thenReturn(true);
            when(users.accounts.canDeleteUser(any(), eq(name))).thenReturn(true);
            when(users.accounts.hasEditPermission(any(), eq(name))).thenReturn(true);
            when(users.identitySwapperManager.canImpersonateUser(any(IPerson.class), eq(name)))
                    .thenReturn(true);
            for (final String step : List.of("", "/edit", "/permissions", "/layout", "/delete")) {
                users.mvc
                        .perform(ADMIN, get(USER + step).param("username", name))
                        .andExpect(status().isNotFound());
            }
            for (final String step : CHANGES) {
                users.mvc
                        .performWithCsrf(ADMIN, post(USER + step).param("username", name))
                        .andExpect(status().isNotFound());
            }
        }
        verifyNothingChanged();
    }

    @Test
    public void checksThePermissionOfEachStep() throws Exception {
        when(users.accounts.canEditUser(any(), eq(AMY))).thenReturn(false);
        when(users.accounts.canDeleteUser(any(), eq(AMY))).thenReturn(false);
        when(users.accounts.hasEditPermission(any(), eq(AMY))).thenReturn(false);
        when(users.identitySwapperManager.canImpersonateUser(any(IPerson.class), eq(AMY)))
                .thenReturn(false);
        users.mvc.denying(IPermission.ALL_TARGET);

        final Document page = users.show(USER, AMY);
        assertTrue(page.select(".buttons li, form").isEmpty());
        for (final String step : List.of("/edit", "/permissions", "/layout", "/delete")) {
            users.mvc
                    .perform(ADMIN, get(USER + step).param("username", AMY))
                    .andExpect(status().isForbidden());
        }
        for (final String step : CHANGES) {
            users.mvc
                    .performWithCsrf(ADMIN, post(USER + step).param("username", AMY))
                    .andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    @Test
    public void changesNothingWithAGet() throws Exception {
        for (final String step : List.of("", "/edit", "/layout", "/delete")) {
            users.show(USER + step, AMY);
        }
        assertTrue(
                users.mvc
                                .perform(ADMIN, get(USER + "/impersonate").param("username", AMY))
                                .andReturn()
                                .getResponse()
                                .getStatus()
                        >= 400);
        verifyNothingChanged();
    }

    @Test
    public void findsAUser() throws Exception {
        final PersonAttributes lee = users.lookup.findPerson(mock(IPerson.class), LEE);
        when(users.lookup.getQueryAttributes(any(PortletPreferences.class)))
                .thenReturn(Set.of("sn"));
        when(users.lookup.findPeople(any(), eq(Map.of("sn", "co"))))
                .thenReturn(new PeopleShown(List.of(lee), false));

        final Document page = users.show(get(URL + "/find").param("q", "co"));

        assertEquals(USER + "?username=lee%20%26%20co", page.select(".person-list a").attr("href"));
        assertEquals("Cancel", page.select("a[href=" + URL + "]").text());
    }

    @Test
    public void showsALocalUser() throws Exception {
        final Document page = users.show(USER, AMY);

        assertEquals(AMY, page.select("h3").text());
        assertEquals(
                List.of("Edit", "View Permissions", "Delete", "Reset User Layout"),
                page.select(".buttons a").eachText());
        assertEquals("Email <b> (email, mail)", page.select("tbody th").text());
        assertEquals("<i>@example.org", page.select("tbody td").text());
        assertEquals(List.of("Everyone"), page.select("h4 + ul li").eachText());
        assertTrue(page.text().contains("1 more that you may not view."));
        assertEquals(
                List.of("default", "mobileDefault"),
                page.select("select[name=profile] option").eachAttr("value"));
    }

    @Test
    public void showsAUserWithoutALocalAccount() throws Exception {
        final Document page = users.show(USER, LEE);

        assertEquals(
                List.of("View Permissions", "Reset User Layout"),
                page.select(".buttons a").eachText());
        assertEquals(1, page.select("select[name=profile]").size());
        for (final String step : List.of("/edit", "/delete")) {
            users.mvc
                    .perform(ADMIN, get(USER + step).param("username", LEE))
                    .andExpect(status().isForbidden());
            users.mvc
                    .performWithCsrf(ADMIN, post(USER + step).param("username", LEE))
                    .andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    @Test
    public void showsOnlyTheAttributesThatItShould() throws Exception {
        users.show(USER, AMY);

        final ArgumentCaptor<PersonAttributes> shown =
                ArgumentCaptor.forClass(PersonAttributes.class);
        verify(users.accounts).groupPersonAttributes(shown.capture(), any());
        assertEquals(Set.of("mail"), shown.getValue().getAttributes().keySet());
    }

    @Test
    public void listsPermissions() throws Exception {
        final JsonPermission permission = new JsonPermission();
        permission.setOwnerKey("UP_USERS");
        permission.setOwnerName("Users");
        permission.setActivityKey("VIEW_USER");
        permission.setPrincipalKey("local.1&2");
        permission.setTargetKey(AMY);
        permission.setInherited(true);
        when(users.permissionAssignments.getAssignmentsOnTarget("2.amy", true))
                .thenReturn(List.of(permission));

        final Document page = users.show(USER + "/permissions", AMY);

        assertEquals("No permissions", page.select("#assigned-to + p").text());
        assertEquals(
                List.of("Users", "local.1&2", "VIEW_USER (Inherited)", "Edit VIEW_USER"),
                page.select("tbody td").eachText());
        assertEquals(
                URL
                        + "/permission?owner=UP_USERS&activity=VIEW_USER&target=amy"
                        + "&back=/user/permissions?username%3Damy",
                page.select("tbody a").attr("href"));
    }

    @Test
    public void resetsTheLayoutOfAnyUserOnceConfirmed() throws Exception {
        assertEquals(
                "Are you sure you want to reset the layout for lee & co?",
                users.show(USER + "/layout", LEE).select("h3 + p").text());

        final String next = users.post(post(USER + "/layout").param("username", LEE));
        assertEquals(USER + "?username=lee+%26+co", next);

        final ArgumentCaptor<PersonAttributes> person =
                ArgumentCaptor.forClass(PersonAttributes.class);
        verify(users.userLayoutHelper).resetUserLayoutAllProfiles(person.capture());
        assertEquals(LEE, person.getValue().getName());
        assertEquals(LEE, person.getValue().getAttributeValue(IPerson.USERNAME));
        assertEquals(
                "Layout for lee & co has been reset",
                users.follow(next, LEE).select("[role=status]").text());
    }

    @Test
    public void saysWhenAUserHasNoLayoutYet() throws Exception {
        when(users.userIdentityStore.getPortalUserId(LEE)).thenReturn(null);

        final String next = users.post(post(USER + "/layout").param("username", LEE));

        verifyNoInteractions(users.userLayoutHelper);
        assertEquals(
                "lee & co has not signed in yet, so there is no layout to reset.",
                users.follow(next, LEE).select("[role=status]").text());
    }

    @Test
    public void signsInAsTheUserWithAProfileOfThePortal() throws Exception {
        assertEquals(
                "/uPortal/Login", users.post(post(USER + "/impersonate").param("username", LEE)));
        verify(users.identitySwapperManager)
                .impersonateUser(any(HttpSession.class), eq(ADMIN), eq(LEE), eq("default"));

        users.post(
                post(USER + "/impersonate")
                        .param("username", AMY)
                        .param("profile", "mobileDefault"));
        verify(users.identitySwapperManager)
                .impersonateUser(any(HttpSession.class), eq(ADMIN), eq(AMY), eq("mobileDefault"));

        users.mvc
                .performWithCsrf(
                        ADMIN,
                        post(USER + "/impersonate").param("username", AMY).param("profile", "x"))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void doesNotSignInAsAThirdUser() throws Exception {
        when(users.identitySwapperManager.isImpersonating(any())).thenReturn(true);

        assertTrue(users.show(USER, AMY).select("select[name=profile]").isEmpty());
        users.mvc
                .performWithCsrf(ADMIN, post(USER + "/impersonate").param("username", AMY))
                .andExpect(status().isForbidden());
        verifyNothingChanged();
    }

    @Test
    public void saysBeforeADeletionWhatStays() throws Exception {
        users.mvc.publish("groupsmanager", "other", mock(PortletPreferences.class), ADMIN);

        final Document page = users.show(USER + "/delete", AMY);

        assertEquals(
                List.of(
                        "Permissions of the user: 2 View Permissions",
                        "Memberships in groups of the portal: 3 Groups Administration",
                        "The layout and the settings of the user"),
                page.select(".deletion-keeps li").eachText());
        assertEquals(
                List.of(
                        "A session that the user has open goes on until it ends.",
                        "The name stays taken when the user has signed in, or while it has"
                                + " permissions or memberships. A new account can't have it then."),
                page.select(".deletion-keeps ~ p").eachText());
        assertEquals(
                List.of(USER + "/permissions?username=amy", "/uPortal/p/groupsmanager"),
                page.select(".deletion-keeps a").eachAttr("href"));
    }

    @Test
    public void linksOnlyWhereTheAdministratorMayGoBeforeADeletion() throws Exception {
        users.mvc.publish("groupsmanager", "other", mock(PortletPreferences.class), STUDENT);
        users.mvc.denying(IPermission.ALL_TARGET);

        assertTrue(users.show(USER + "/delete", AMY).select(".deletion-keeps a").isEmpty());
    }

    @Test
    public void deletesALocalAccountOnceConfirmed() throws Exception {
        assertEquals("Remove User amy", users.show(USER + "/delete", AMY).select("h3").text());
        verify(users.accounts, never()).deleteAccount(any(), any());

        assertEquals(URL, users.post(post(USER + "/delete").param("username", AMY)));

        verify(users.accounts).deleteAccount(any(), eq(AMY));
        assertEquals(
                "The account amy was deleted.",
                users.show(get(URL)).select("[role=status]").text());
    }
}
