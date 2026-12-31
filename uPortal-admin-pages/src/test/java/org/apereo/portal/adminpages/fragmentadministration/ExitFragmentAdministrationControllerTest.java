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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.security.IdentitySwapperManager;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code ADMIN} is the fragment's owner here, the user that the administrator acts as. */
public class ExitFragmentAdministrationControllerTest {

    private static final String URL = "/uPortal/admin/exit-fragment-administration";

    private final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        mvc =
                new AdminPagesMvc("exit-fragment-administration")
                        .withBean(IdentitySwapperManager.class, swapper);
        when(swapper.isImpersonating(any())).thenReturn(true);
    }

    @Test
    public void returnsToTheAdministratorsOwnAccount() throws Exception {
        final Document page = show();
        assertEquals(
                "You are currently logged in as admin for DLM fragment administration",
                page.select("form p").text());
        assertEquals("Exit", page.select("form button").text());
        assertEquals(URL, page.select("form").attr("action"));
        assertEquals(mvc.csrfToken(), page.select("form input[name=_csrf]").val());

        mvc.performWithCsrf(ADMIN, post(URL)).andExpect(redirectedUrl("/uPortal/Logout"));
    }

    @Test
    public void doesNothingForSomebodyWhoNeverEntered() throws Exception {
        when(swapper.isImpersonating(any())).thenReturn(false);

        final Document page = show();
        assertEquals(
                "You are signed in with your own account, so there is nothing to exit.",
                page.select("p").text());
        assertTrue(page.select("form").isEmpty());

        // Not to /Logout, which would sign them out
        mvc.performWithCsrf(ADMIN, post(URL)).andExpect(redirectedUrl(URL));
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        mvc.perform(ADMIN, post(URL)).andExpect(status().isForbidden());
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
        mvc.performWithCsrf(STUDENT, post(URL)).andExpect(status().isForbidden());
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
        mvc.performWithCsrf(GUEST, post(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
    }

    private Document show() throws Exception {
        return mvc.content(mvc.perform(ADMIN, get(URL)).andExpect(status().isOk()).andReturn());
    }
}
