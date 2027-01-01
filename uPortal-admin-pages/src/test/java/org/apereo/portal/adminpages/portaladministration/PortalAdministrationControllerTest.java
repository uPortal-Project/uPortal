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
package org.apereo.portal.adminpages.portaladministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PortalAdministrationControllerTest {

    private static final String URL = "/uPortal/admin/portal-administration";

    private static final List<String> TOOLS =
            List.of(
                    "user-administration",
                    "portlet-admin",
                    "groupsmanager",
                    "permissionsmanager",
                    "fragment-admin",
                    "tenant-manager",
                    "cache-manager",
                    "toggle-resources-aggregation",
                    "fragment-audit",
                    "ImportExportPortlet");

    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        mvc = new AdminPagesMvc("portal-administration");
    }

    @Test
    public void linksToTheTools() throws Exception {
        for (final String fname : TOOLS) {
            mvc.publish(fname, null, mock(PortletPreferences.class), ADMIN);
        }

        final Document page = show();

        assertEquals(
                List.of("Portal Entity Administration", "Portal Administration", "Import/Export"),
                page.select("h3").eachText());
        assertEquals(
                TOOLS.stream().map(fname -> "/uPortal/p/" + fname).collect(Collectors.toList()),
                page.select("li a[href]").eachAttr("href"));
        assertEquals(0, page.select("p").size());
    }

    @Test
    public void leavesOutWhatTheUserMayNotOpen() throws Exception {
        mvc.publish("cache-manager", null, mock(PortletPreferences.class), ADMIN);
        mvc.publish("groupsmanager", null, mock(PortletPreferences.class), STUDENT);

        final Document page = show();

        assertEquals(List.of("Portal Administration"), page.select("h3").eachText());
        assertEquals(
                List.of("/uPortal/p/cache-manager"), page.select("li a[href]").eachAttr("href"));
    }

    @Test
    public void saysWhenThereIsNoTool() throws Exception {
        final Document page = show();

        assertEquals(0, page.select("h3, li a[href]").size());
        assertEquals(
                "You may not open any of the administration tools.",
                page.select("p.no-tools:not([hidden])").text());
    }

    /** The skin's portlet shows it and gives it its address. */
    @Test
    public void hidesTheLinkToTheSkinSettings() throws Exception {
        final Element link = show().selectFirst(".skin-settings[hidden] a");

        assertEquals("Manage This Skin", link.text());
        assertEquals("Manage This Skin", link.attr("data-lightbox-title"));
        assertFalse(link.hasAttr("href"));
    }

    @Test
    public void rendersInTheUsersLanguage() throws Exception {
        mvc.publish("user-administration", null, mock(PortletPreferences.class), ADMIN);
        mvc.locale(Locale.FRENCH);

        assertEquals("Gérer les utilisateurs", show().select("li a").first().text());
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        mvc.perform(GUEST, get(URL)).andExpect(redirectedUrl(LOGIN_URL + URL));
    }

    @Test
    public void takesNoPosts() throws Exception {
        mvc.perform(ADMIN, post(URL)).andExpect(status().isForbidden());
        mvc.performWithCsrf(ADMIN, post(URL)).andExpect(status().isNotFound());
    }

    private Document show() throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, get(URL))
                        .andExpect(status().isOk())
                        .andExpect(forwardedUrl(mvc.portalPage()))
                        .andReturn());
    }
}
