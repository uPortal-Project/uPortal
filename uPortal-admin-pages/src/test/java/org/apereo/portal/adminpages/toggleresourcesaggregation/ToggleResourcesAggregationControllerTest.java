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
package org.apereo.portal.adminpages.toggleresourcesaggregation;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.web.skin.ResourcesAggregationHelper;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ToggleResourcesAggregationControllerTest {

    private static final String URL = "/uPortal/admin/toggle-resources-aggregation";

    private ResourcesAggregationHelper helper;
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        helper = mock(ResourcesAggregationHelper.class);
        mvc =
                new AdminPagesMvc("toggle-resources-aggregation")
                        .withBean(ResourcesAggregationHelper.class, helper);
    }

    @Test
    public void offersToDisableEnabledAggregation() throws Exception {
        when(helper.isAggregationEnabled()).thenReturn(true);

        final Document page = show();

        assertEquals(
                "CSS/JavaScript Aggregation is currently enabled.", page.select("form p").text());
        assertButton(page, "Disable Aggregation", "false");
    }

    @Test
    public void offersToEnableDisabledAggregation() throws Exception {
        final Document page = show();

        assertEquals(
                "CSS/JavaScript Aggregation is currently disabled.", page.select("form p").text());
        assertButton(page, "Enable Aggregation", "true");
    }

    @Test
    public void rendersInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertButton(show(), "Activer l'agrégation", "true");
    }

    @Test
    public void changesTheSettingAndSaysSo() throws Exception {
        mvc.performWithCsrf(ADMIN, post(URL).param("enabled", "true"))
                .andExpect(redirectedUrl(URL));

        verify(helper).setAggregationEnabled(true);
        assertEquals(
                "The setting was changed. It lasts until the portal restarts.",
                show().select("[role=status]").text());
        // Once only
        assertEquals("", show().select("[role=status]").text());
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        mvc.perform(ADMIN, post(URL).param("enabled", "false")).andExpect(status().isForbidden());

        verifyNoInteractions(helper);
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
        mvc.performWithCsrf(STUDENT, post(URL).param("enabled", "false"))
                .andExpect(status().isForbidden());

        verify(helper, never()).setAggregationEnabled(anyBoolean());
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
        mvc.performWithCsrf(GUEST, post(URL).param("enabled", "false"))
                .andExpect(redirectedUrl(LOGIN_URL + URL));

        verify(helper, never()).setAggregationEnabled(anyBoolean());
    }

    private Document show() throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, get(URL))
                        .andExpect(status().isOk())
                        .andExpect(forwardedUrl(mvc.portalPage()))
                        .andReturn());
    }

    private void assertButton(Document page, String text, String value) {
        final Element form = page.selectFirst("form");
        assertEquals(URL, form.attr("action"));
        assertEquals("post", form.attr("method"));
        assertEquals(mvc.csrfToken(), form.select("input[name=_csrf]").val());
        final Element button = form.selectFirst("button");
        assertEquals(text, button.text());
        assertEquals("enabled", button.attr("name"));
        assertEquals(value, button.attr("value"));
    }
}
