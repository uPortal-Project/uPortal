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
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.AMY;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.DEPARTMENT;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.MAIL;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.URL;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.apereo.portal.portlets.account.NewUsernameException;
import org.apereo.portal.portlets.account.PersonForm;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public class AccountControllerTest {

    private static final String NEW = URL + "/new";
    private static final String EDIT = USER + "/edit";

    private UserManagerTestSupport users;

    @BeforeEach
    public void setUp() throws Exception {
        users = new UserManagerTestSupport();
    }

    /** The form of a new account as the browser sends it. */
    private static MockHttpServletRequestBuilder newAccount(String username) {
        return post(NEW)
                .param("username", username)
                .param("password", "s3cret-Pass")
                .param("confirmPassword", "s3cret-Pass")
                .param("shown", "department", "mail")
                .param("attribute.department", "Biblioteca Ñandú 李小龍 😀")
                .param("attribute.mail", "");
    }

    /** The form of Amy's account as the browser sends it, with nothing changed. */
    private static MockHttpServletRequestBuilder amy(String department) {
        return post(EDIT)
                .param("username", AMY)
                .param("password", "")
                .param("confirmPassword", "")
                .param("shown", "department", "mail")
                .param("attribute.department", department)
                .param("attribute.mail", "a@example.org");
    }

    private PersonForm created() {
        final ArgumentCaptor<PersonForm> account = ArgumentCaptor.forClass(PersonForm.class);
        verify(users.accounts).createAccount(any(), account.capture());
        return account.getValue();
    }

    private PersonForm updated() {
        final ArgumentCaptor<PersonForm> account = ArgumentCaptor.forClass(PersonForm.class);
        verify(users.accounts).updateAccount(any(), account.capture());
        return account.getValue();
    }

    @Test
    public void createsAnAccountInAnyScript() throws Exception {
        final String username = "zoë 李";
        users.publish(username);

        assertEquals(USER + "?username=zo%C3%AB+%E6%9D%8E", users.post(newAccount(username)));

        final PersonForm account = created();
        assertEquals(username, account.getUsername());
        assertEquals("s3cret-Pass", account.getPassword());
        assertEquals(
                List.of("Biblioteca Ñandú 李小龍 😀"),
                account.getAttributes().get("department").getValue());
        assertTrue(account.getAttributes().get("mail").isBlank());
    }

    @Test
    public void leadsToTheStartWhileTheDirectoryLacksTheNewUser() throws Exception {
        assertEquals(URL, users.post(newAccount("new")));

        created();
        assertEquals(
                "The account new was created. It can take up to 15 minutes until you can open it"
                        + " here.",
                users.show(get(URL)).select("[role=status]").text());
    }

    @Test
    public void saysWhatIsWrongWithTheUserName() throws Exception {
        final Map<String, String> problems =
                Map.of(
                        "please.enter.username", "Please enter a username",
                        "username.space.at.end", "A username can't start or end with a space.",
                        "username.invisible.character",
                                "A username can't have an invisible character.",
                        "username.too.long", "At most 100 characters",
                        "username.reserved", "This name is reserved.",
                        "username.in.use", "Username is already in use",
                        "username.differs.in.case.only",
                                "Another account has this name with other upper and lower case"
                                        + " letters.",
                        "username.known", "The portal already knows a person with this name.");
        for (final Map.Entry<String, String> problem : problems.entrySet()) {
            when(users.accounts.getNewUsernameProblem("x")).thenReturn(problem.getKey());
            final Document page = users.postAgain(newAccount("x"));
            assertEquals(problem.getValue(), page.select("#username-error").text());
            assertEquals("username-error", page.select("#username").attr("aria-describedby"));
            assertTrue(page.select("#username").hasAttr("autofocus"));
        }
        // Without the field, and without the permission for a name
        when(users.accounts.getNewUsernameProblem("")).thenReturn("please.enter.username");
        when(users.accounts.canCreateUser(any(), anyString())).thenReturn(false);
        users.postAgain(post(NEW));
        verify(users.accounts, never()).createAccount(any(), any());
    }

    @Test
    public void saysThatANameIsTakenWhenAnotherRequestWasFaster() throws Exception {
        final NewUsernameException taken = mock(NewUsernameException.class);
        when(taken.getProblem()).thenReturn("username.in.use");
        doThrow(taken).when(users.accounts).createAccount(any(), any());

        final Document page = users.postAgain(newAccount("new"));

        assertEquals("Username is already in use", page.select("#username-error").text());
        assertEquals("new", page.select("#username").val());
    }

    @Test
    public void refusesATakenUserName() throws Exception {
        final Document page = users.postAgain(newAccount(AMY));

        assertEquals("Username is already in use", page.select("#username-error").text());
        assertEquals(AMY, page.select("#username").val());
        assertEquals(
                "Biblioteca Ñandú 李小龍 😀", page.select("input[name=attribute.department]").val());
        verify(users.accounts, never()).createAccount(any(), any());
        verify(users.accounts, never()).updateAccount(any(), any());
    }

    @Test
    public void needsThePermissionForTheNewUserName() throws Exception {
        when(users.accounts.canCreateUser(any(), anyString())).thenReturn(false);

        // The answer doesn't say whether the name is taken
        for (final String username : List.of("new", AMY)) {
            users.mvc
                    .performWithCsrf(ADMIN, newAccount(username))
                    .andExpect(status().isForbidden());
        }
        verify(users.accounts, never()).createAccount(any(), any());
    }

    @Test
    public void refusesPasswordsThatDiffer() throws Exception {
        final Document newPage =
                users.postAgain(
                        post(NEW)
                                .param("username", "new")
                                .param("password", "s3cret-Pass")
                                .param("confirmPassword", "other-Pass"));
        final Document editPage =
                users.postAgain(
                        post(EDIT)
                                .param("username", AMY)
                                .param("password", "s3cret-Pass")
                                .param("confirmPassword", ""));

        for (final Document page : List.of(newPage, editPage)) {
            assertEquals("Passwords must match", page.select("#password-error").text());
            assertFalse(page.outerHtml().contains("-Pass"), page.outerHtml());
        }
        assertEquals("new", newPage.select("#username").val());
        verify(users.accounts, never()).createAccount(any(), any());
        verify(users.accounts, never()).updateAccount(any(), any());
    }

    @Test
    public void editsAnAccount() throws Exception {
        final Document page = users.show(EDIT, AMY);
        assertEquals("Edit User", page.select("h3").text());
        assertEquals("Library", page.select("input[name=attribute.department]").val());
        assertTrue(page.select("#username").isEmpty());
        assertEquals(
                List.of("attribute.department", "attribute.mail"),
                page.select("input[type=text]").eachAttr("name"));

        assertEquals(USER + "?username=amy", users.post(amy("Archive")));

        final PersonForm account = updated();
        assertEquals(7, account.getId());
        assertEquals("", account.getPassword());
        assertEquals(List.of("Archive"), account.getAttributes().get("department").getValue());
        // The form shows one of the two values
        assertEquals(
                List.of("a@example.org", "b@x.org"),
                account.getAttributes().get("mail").getValue());
    }

    @Test
    public void savesThePasswordOfTheAccountInTheAddress() throws Exception {
        users.post(
                post(EDIT + "?username=" + AMY)
                        .param("id", "99")
                        .param("password", "s3cret-Pass")
                        .param("confirmPassword", "s3cret-Pass"));

        final PersonForm account = updated();
        assertEquals(AMY, account.getUsername());
        assertEquals(7, account.getId());
        assertEquals("s3cret-Pass", account.getPassword());
        // The attributes weren't in the form
        assertEquals(List.of("Library"), account.getAttributes().get("department").getValue());
    }

    @Test
    public void removesAnEmptiedAttribute() throws Exception {
        users.post(amy(" "));

        assertTrue(updated().getAttributes().get("department").isBlank());
    }

    @Test
    public void refusesAttributesThatTheAdministratorMayNotEdit() throws Exception {
        when(users.accounts.getEditableUserAttributes(any())).thenReturn(List.of(MAIL));

        assertTrue(users.show(EDIT, AMY).select("input[name=attribute.department]").isEmpty());
        for (final MockHttpServletRequestBuilder request :
                List.of(
                        amy("Archive"),
                        newAccount("new"),
                        post(EDIT).param("username", AMY).param("shown", "department"),
                        post(EDIT).param("username", AMY).param("attribute.other", "x"))) {
            users.mvc.performWithCsrf(ADMIN, request).andExpect(status().isForbidden());
        }
        verify(users.accounts, never()).createAccount(any(), any());
        verify(users.accounts, never()).updateAccount(any(), any());
    }

    @Test
    public void refusesAValueThatIsTooLong() throws Exception {
        when(users.accounts.getEditableUserAttributes(any())).thenReturn(List.of(DEPARTMENT));
        final Document page =
                users.postAgain(
                        post(EDIT)
                                .param("username", AMY)
                                .param("attribute.department", "x".repeat(256)));

        assertEquals("At most 255 characters", page.select(".field-error").text());
        assertEquals(
                page.select(".field-error").attr("id"),
                page.select("input[name=attribute.department]").attr("aria-describedby"));
        verify(users.accounts, never()).updateAccount(any(), any());
    }
}
