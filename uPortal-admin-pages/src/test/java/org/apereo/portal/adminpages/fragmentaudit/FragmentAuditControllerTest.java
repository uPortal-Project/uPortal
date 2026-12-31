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
package org.apereo.portal.adminpages.fragmentaudit;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.layout.dlm.FragmentOverview;
import org.apereo.portal.layout.dlm.FragmentSummary;
import org.apereo.portal.security.AdminEvaluator;
import org.apereo.portal.security.IPerson;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

public class FragmentAuditControllerTest {

    private static final String URL = "/uPortal/admin/fragment-audit";
    private static final String ANY_TEXT = "\u00c9tudiants \u65e5\u672c \ud83d\ude00 <b>";

    private final FragmentOverview overview = mock(FragmentOverview.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        when(overview.getFragments())
                .thenReturn(
                        List.of(
                                new FragmentSummary(
                                        ANY_TEXT,
                                        "\u00e9tudiants-lo",
                                        80,
                                        List.of("<rule one>", "rule two"),
                                        List.of("<i>News</i>")),
                                new FragmentSummary(
                                        "Empty", "empty-lo", 5.5, List.of(), List.of())));
        mvc = new AdminPagesMvc("fragment-audit").withBean(FragmentOverview.class, overview);
    }

    @Test
    public void listsTheFragments() throws Exception {
        final Document page = show(true);

        final Element first = page.select("section").get(0);
        assertEquals(ANY_TEXT, first.select("h3").text());
        assertEquals(
                List.of("Owner: \u00e9tudiants-lo", "Precedence: 80", "Audience:", "Portlets:"),
                first.select("p").eachText());
        assertEquals(
                List.of("<rule one>", "rule two", "<i>News</i>"), first.select("li").eachText());
        final Element second = page.select("section").get(1);
        assertEquals(List.of("Owner: empty-lo", "Precedence: 5.5"), second.select("p").eachText());
        assertTrue(second.select("ul").isEmpty());
    }

    @Test
    public void showsThePageInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals("Propri\u00e9taire:", show(true).selectFirst("section strong").text());
    }

    @Test
    public void listsNothingForAUserWhoIsNotAnAdministrator() throws Exception {
        final Document page = show(false);

        assertEquals("Only a portal administrator can see the fragments.", page.select("p").text());
        assertTrue(page.select("section").isEmpty());
        verifyNoInteractions(overview);
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());

        verifyNoInteractions(overview);
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));

        verifyNoInteractions(overview);
    }

    /** The page only reads. */
    @Test
    public void hasNoFormToPost() throws Exception {
        mvc.performWithCsrf(ADMIN, post(URL)).andExpect(status().isNotFound());
        mvc.perform(ADMIN, post(URL)).andExpect(status().isForbidden());
    }

    private Document show(boolean administrator) throws Exception {
        try (MockedStatic<AdminEvaluator> evaluator = mockStatic(AdminEvaluator.class)) {
            evaluator
                    .when(() -> AdminEvaluator.isAdmin(any(IPerson.class)))
                    .thenReturn(administrator);
            return mvc.content(mvc.perform(ADMIN, get(URL)).andExpect(status().isOk()).andReturn());
        }
    }
}
