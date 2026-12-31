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
package org.apereo.portal.adminpages.fragmentadministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Locale;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.layout.dlm.ConfigurationLoader;
import org.apereo.portal.layout.dlm.FragmentDefinition;
import org.apereo.portal.portlets.fragmentadmin.FragmentAdministrationHelper;
import org.apereo.portal.security.IdentitySwapperManager;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

public class FragmentAdministrationControllerTest {

    private static final String URL = "/uPortal/admin/fragment-administration";
    private static final String ANY_TEXT = "\u00c9tudiants \u65e5\u672c \ud83d\ude00 <b>";

    private final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final List<FragmentDefinition> fragments =
                List.of(
                        fragment("Welcome", "welcome-lo"),
                        fragment(ANY_TEXT, "\u00e9tudiants-lo"),
                        fragment("Staff", "staff-lo"));
        final ConfigurationLoader loader = mock(ConfigurationLoader.class);
        when(loader.getFragments()).thenReturn(fragments);
        when(swapper.canImpersonateUser(ADMIN, "welcome-lo")).thenReturn(true);
        when(swapper.canImpersonateUser(ADMIN, "\u00e9tudiants-lo")).thenReturn(true);
        // A user who owns no fragment
        when(swapper.canImpersonateUser(ADMIN, "root")).thenReturn(true);
        final FragmentAdministrationHelper helper = new FragmentAdministrationHelper();
        helper.setConfigurationLoader(loader);
        helper.setIdentitySwapperManager(swapper);
        mvc =
                new AdminPagesMvc("fragment-administration")
                        .withBean(FragmentAdministrationHelper.class, helper)
                        .withBean(IdentitySwapperManager.class, swapper);
    }

    private static FragmentDefinition fragment(String name, String owner) {
        final FragmentDefinition fragment = mock(FragmentDefinition.class);
        when(fragment.getName()).thenReturn(name);
        when(fragment.getOwnerId()).thenReturn(owner);
        return fragment;
    }

    @Test
    public void offersTheFragmentsWhoseOwnerTheUserMayImpersonate() throws Exception {
        final Document page = content(mvc.perform(ADMIN, get(URL)));

        assertEquals(
                List.of("-- fragments --", "Welcome", ANY_TEXT), page.select("option").eachText());
        assertEquals("", page.select("select").attr("aria-invalid"));
        assertEquals(URL, page.select("form").attr("action"));
        assertEquals(mvc.csrfToken(), page.select("form input[name=_csrf]").val());
    }

    @Test
    public void showsThePageInTheUsersLanguage() throws Exception {
        mvc.locale(new Locale("es"));

        assertEquals(
                "Elija un fragmento para editar",
                content(mvc.perform(ADMIN, get(URL))).select("label").text());
    }

    @Test
    public void signsInAsTheOwner() throws Exception {
        edit("\u00e9tudiants-lo").andExpect(redirectedUrl("/uPortal/Login"));

        verify(swapper).impersonateUser(any(HttpSession.class), eq(ADMIN), eq("\u00e9tudiants-lo"));
    }

    @Test
    public void asksForAFragmentThatTheListOffers() throws Exception {
        for (final String owner : List.of("", "NONE", "staff-lo", "root", "Welcome")) {
            assertRefused(edit(owner));
        }
        assertRefused(mvc.performWithCsrf(ADMIN, post(URL)));
        verifyNobodySignedIn();
    }

    @Test
    public void saysThatThereIsNoFragmentToEdit() throws Exception {
        when(swapper.canImpersonateUser(eq(ADMIN), anyString())).thenReturn(false);

        final Document page = content(mvc.perform(ADMIN, get(URL)));

        assertEquals("There is no fragment that you may edit.", page.select("p").text());
        assertTrue(page.select("form").isEmpty());
    }

    @Test
    public void refusesSomebodyWhoActsAsAnotherUserAlready() throws Exception {
        when(swapper.isImpersonating(any())).thenReturn(true);

        for (final ResultActions result :
                List.of(mvc.perform(ADMIN, get(URL)), edit("welcome-lo"))) {
            final Document page = content(result);
            assertEquals(
                    "You act as admin at the moment. Return to your own account before you choose"
                            + " a fragment.",
                    page.select("p").text());
            assertTrue(page.select("form").isEmpty());
        }
        verifyNobodySignedIn();
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        mvc.perform(ADMIN, post(URL).param("owner", "welcome-lo"))
                .andExpect(status().isForbidden());

        verifyNobodySignedIn();
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        when(swapper.canImpersonateUser(STUDENT, "welcome-lo")).thenReturn(true);

        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
        mvc.performWithCsrf(STUDENT, post(URL).param("owner", "welcome-lo"))
                .andExpect(status().isForbidden());

        verifyNobodySignedIn();
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
        mvc.performWithCsrf(GUEST, post(URL).param("owner", "welcome-lo"))
                .andExpect(redirectedUrl(LOGIN_URL + URL));

        verifyNobodySignedIn();
    }

    private ResultActions edit(String owner) throws Exception {
        return mvc.performWithCsrf(ADMIN, post(URL).param("owner", owner));
    }

    private void assertRefused(ResultActions result) throws Exception {
        final Document page = content(result);
        assertEquals("Choose a fragment from the list.", page.select("#owner-error").text());
        assertEquals("true", page.select("select").attr("aria-invalid"));
        assertEquals("owner-error", page.select("select[autofocus]").attr("aria-describedby"));
    }

    private void verifyNobodySignedIn() {
        verify(swapper, never()).impersonateUser(any(HttpSession.class), any(), any());
    }

    private Document content(ResultActions result) throws Exception {
        return mvc.content(result.andExpect(status().isOk()).andReturn());
    }
}
