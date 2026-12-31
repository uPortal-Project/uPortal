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
package org.apereo.portal.adminpages.portletadministration;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.CAMPUS;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.FEED;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.LIBRARY;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.NEWS;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.PORTLET;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.URL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import org.apache.commons.lang3.SerializationUtils;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public class PortletDraftControllerTest {

    private static final String STUDENTS = "group_local_2e_1";
    private static final String STYLE = "parameters['chromeStyle'].value";

    private PortletAdministrationTestSupport portlets;

    @BeforeEach
    public void setUp() throws Exception {
        portlets = new PortletAdministrationTestSupport();
    }

    /** What the browser sends for this page when the user presses a button. */
    private static MockHttpServletRequestBuilder form(String url, Document page) {
        final MockHttpServletRequestBuilder request = post(url);
        for (final Element field :
                page.select("form.portlet-config [name]:not(button, #newPreference)")) {
            final boolean choice = field.is("[type=checkbox], [type=radio]");
            if (field.is("select")) {
                final Element selected = field.selectFirst("option[selected]");
                request.param(
                        field.attr("name"),
                        (selected != null ? selected : field.selectFirst("option")).val());
            } else if (field.is("textarea")) {
                request.param(field.attr("name"), field.wholeText().replaceFirst("^\n", ""));
            } else if (!choice || field.hasAttr("checked")) {
                request.param(
                        field.attr("name"), choice && !field.hasAttr("value") ? "on" : field.val());
            }
        }
        return request;
    }

    private MockHttpServletRequestBuilder form(String url) throws Exception {
        return form(url, portlets.show(url));
    }

    private Document rejected(MockHttpServletRequestBuilder request) throws Exception {
        final Document page =
                portlets.mvc.content(
                        portlets.mvc
                                .performWithCsrf(ADMIN, request)
                                .andExpect(status().isOk())
                                .andReturn());
        assertEquals(List.of(), portlets.saved);
        return page;
    }

    @Test
    public void savesAnUnchangedPortletAsItWas() throws Exception {
        final String url = portlets.edit();
        assertTrue(url.matches(URL + "/draft/[0-9a-f-]{36}"), url);
        final Document page = portlets.show(url);
        assertEquals("Edit Portlet", page.select("h3").text());
        assertEquals("News <i>", page.select("#title").val());
        assertEquals("Library <b>", page.select(".config-list li").text());
        assertTrue(page.select("button[name=back]").isEmpty());
        final Element style = page.getElementsByAttributeValue("name", STYLE).first();
        assertEquals("Not set (default)", style.selectFirst("option").text());

        assertEquals(URL, portlets.post(form(url).param("save", "")));

        final PortletDefinitionForm saved = portlets.saved.get(0);
        assertEquals(NEWS, saved.getId());
        assertEquals("News <i>", saved.getTitle());
        assertEquals("kept", saved.getParameters().get("secret").getValue());
        assertEquals("", saved.getParameters().get("chromeStyle").getValue());
        assertEquals(List.of("a", "b"), saved.getPortletPreferences().get("feeds").getValue());
        assertEquals(Set.of(STUDENTS + "_BROWSE", STUDENTS + "_SUBSCRIBE"), saved.getPermissions());
        assertEquals(Set.of(portlets.library), saved.getCategories());
        assertEquals(PortletLifecycleState.PUBLISHED, saved.getLifecycleState());
        // The draft is gone, so the browser's Back button doesn't save it twice
        assertEquals(URL, portlets.follow(get(url)));
        assertEquals(URL, portlets.post(post(url).param("save", "")));
        assertEquals(1, portlets.saved.size());
    }

    @Test
    public void publishesANewPortletInSteps() throws Exception {
        final String start = URL + "/portlet/new";
        assertEquals(
                List.of("3", "1"), portlets.show(start).select("[name=typeId]").eachAttr("value"));

        final String url = portlets.post(post(start).param("typeId", Integer.toString(FEED)));
        final Document page = portlets.show(url);
        assertEquals("Register New Portlet", page.select("h3").text());
        assertEquals("news", page.select("#title").val());
        // The names in scripts that a Latin column can't hold (MOD-D49)
        final String title = "Zeitung \u00e9\u0142 \u65b0\u805e \ud83d\udcf0";
        final MockHttpServletRequestBuilder request =
                post(url)
                        .param("title", title)
                        .param("name", "Zeitung")
                        .param("fname", "zeitung")
                        .param("timeout", "9000")
                        .param("description", title)
                        .param("state", "CREATED");

        // Without a category nothing can be saved
        assertTrue(page.select("[name=save]:not([aria-hidden])").isEmpty());
        assertEquals(url + "/categories/start", portlets.post(request.param("categories", "")));
        final String list = portlets.follow(get(url + "/categories/start"));
        assertEquals("Select Categories", portlets.show(list).select("h3").text());
        portlets.post(post(list).param("add", "category:" + CAMPUS));
        assertEquals(url, portlets.post(post(list).param("next", "")));

        final Document filled = portlets.show(url);
        assertEquals(title, filled.select("#title").val());
        assertEquals("CREATED", filled.select("[name=state][checked]").val());
        assertEquals(URL, portlets.post(form(url, filled).param("save", "")));
        final PortletDefinitionForm saved = portlets.saved.get(0);
        assertTrue(saved.isNew());
        assertEquals(title, saved.getTitle());
        assertEquals(title, saved.getDescription());
        assertEquals(9000, saved.getTimeout());
        assertEquals("/News news", saved.getApplicationId() + " " + saved.getPortletName());
        assertEquals(
                "Portlet Zeitung has been successfully registered.",
                portlets.show(URL).select("[role=status].alert").first().text());
    }

    @Test
    public void asksForTheTypeAndThePortlet() throws Exception {
        assertEquals(
                "Please choose a portlet type",
                portlets.mvc
                        .content(
                                portlets.mvc
                                        .performWithCsrf(ADMIN, post(URL + "/portlet/new"))
                                        .andReturn())
                        .select("[role=alert]")
                        .text());
        final String choose =
                portlets.post(
                        post(URL + "/portlet/new").param("typeId", Integer.toString(PORTLET)));
        assertTrue(choose.endsWith("/portlet"), choose);
        final String url = choose.replaceFirst("/portlet$", "");
        assertEquals(choose, portlets.follow(get(url)));
        assertEquals(
                List.of("", "/Calendar calendar"),
                portlets.show(choose).select("option").eachAttr("value"));
        rejected(post(choose).param("portlet", "/Other secret"));

        assertEquals(url, portlets.post(post(choose).param("portlet", "/Calendar calendar")));
        assertEquals("calendar", portlets.show(url).select("#title").val());

        // Back to the types, and another one
        assertEquals(url + "/type", portlets.post(post(url).param("back", "")));
        assertEquals("1", portlets.show(url + "/type").select("[checked]").val());
        assertEquals(
                url, portlets.post(post(url + "/type").param("typeId", Integer.toString(FEED))));
        assertEquals("news", portlets.show(url).select("#title").val());
    }

    @Test
    public void skipsTheOnlyType() throws Exception {
        portlets.allowTypes(FEED);
        final String url = portlets.follow(get(URL + "/portlet/new"));
        assertEquals("news", portlets.show(url).select("#title").val());

        portlets.allowTypes();
        portlets.mvc.perform(ADMIN, get(URL + "/portlet/new")).andExpect(status().isForbidden());
        // Neither may a portlet that was begun be saved
        portlets.mvc
                .performWithCsrf(ADMIN, post(url).param("save", ""))
                .andExpect(status().isForbidden());
    }

    @Test
    public void takesTheTypeAndThePortletFromTheServer() throws Exception {
        portlets.allowTypes(FEED);
        portlets.mvc
                .performWithCsrf(ADMIN, post(URL + "/portlet/new").param("typeId", "1"))
                .andExpect(status().isForbidden());
        final String url = portlets.edit();
        portlets.post(
                form(url)
                        .param("typeId", "1")
                        .param("applicationId", "/Other")
                        .param("portletName", "secret")
                        .param("framework", "true")
                        .param("id", "13")
                        .param("save", ""));

        final PortletDefinitionForm saved = portlets.saved.get(0);
        assertEquals(FEED, saved.getTypeId());
        assertEquals("/News news", saved.getApplicationId() + " " + saved.getPortletName());
        assertFalse(saved.isFramework());
        assertEquals(NEWS, saved.getId());

        final String second = portlets.edit();
        for (final String step : List.of("/type", "/portlet")) {
            portlets.mvc.perform(ADMIN, get(second + step)).andExpect(status().isBadRequest());
            portlets.mvc
                    .performWithCsrf(
                            ADMIN, post(second + step).param("typeId", "3").param("portlet", "x"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    public void showsWhatIsWrong() throws Exception {
        portlets.publishOther("taken", "Taken");
        final String url = portlets.edit();
        final Document page =
                rejected(
                        post(url)
                                .param("title", "")
                                .param("name", "Taken")
                                .param("fname", "taken")
                                .param("timeout", "5000")
                                .param("state", "PUBLISHED")
                                .param("save", ""));

        assertEquals("Please enter a title", page.select("#title-error").text());
        assertEquals("This name is already in use", page.select("#name-error").text());
        assertEquals("This fname is already in use", page.select("#fname-error").text());
        assertEquals("title-error", page.select("#title").attr("aria-describedby"));
        assertEquals(
                "The portlet was not saved. Please correct the fields that are marked.",
                page.select("[role=alert]").text());
        // What the user entered is still there, also after the browser asks for it again
        assertEquals("taken", portlets.show(url).select("#fname").val());
    }

    @Test
    public void keepsThePlannedMaintenanceAfterARejectedSave() throws Exception {
        portlets.planMaintenance("5/5/2199");
        final String url = portlets.edit();
        assertEquals(1, portlets.show(url).select("#cancelMaintenance").size());

        final Document page =
                rejected(
                        post(url)
                                .param("title", "")
                                .param("name", "News")
                                .param("fname", "news")
                                .param("timeout", "5000")
                                .param("state", "APPROVED")
                                .param("save", ""));
        assertEquals(1, page.select("#cancelMaintenance").size());
        portlets.post(
                post(url)
                        .param("title", "News")
                        .param("name", "News")
                        .param("fname", "news")
                        .param("timeout", "5000")
                        .param("state", "PUBLISHED")
                        .param("save", ""));

        assertEquals("5/5/2199", portlets.saved.get(0).getStopDate());
    }

    @Test
    public void givesAStateToAPortletWithoutOne() throws Exception {
        portlets.removeState();
        final String url = portlets.edit();
        final Document page = portlets.show(url);
        assertEquals(5, page.select("[name=state]").size());
        assertTrue(page.select("[name=state][checked]").isEmpty());
        assertEquals(
                "Please select a lifecycle stage",
                rejected(form(url, page).param("save", "")).select("#state-error").text());

        portlets.post(form(url).param("state", "PUBLISHED").param("save", ""));

        assertEquals(PortletLifecycleState.PUBLISHED, portlets.saved.get(0).getLifecycleState());
    }

    @Test
    public void addsAndRemovesPreferences() throws Exception {
        final String url = portlets.edit();
        final String name = "it's \"new\"";
        assertEquals(url, portlets.post(form(url).param("newPreference", " " + name + " ")));

        Document page = portlets.show(url);
        final String field = "portletPreferences['" + name + "'].value";
        assertEquals(1, page.getElementsByAttributeValue("name", field).size());
        assertTrue(page.getElementsByAttributeValue("name", field).first().hasAttr("autofocus"));
        portlets.post(form(url, page).param(field, "<p>1</p>\r\n<p>2</p>").param("addValue", name));
        page = portlets.show(url);
        assertEquals(2, page.getElementsByAttributeValue("name", field).size());
        assertEquals(
                "\n<p>1</p>\n<p>2</p>",
                page.getElementsByAttributeValue("name", field).first().wholeText());

        portlets.post(form(url, page).param("removePreference", name));
        assertEquals(0, portlets.show(url).getElementsByAttributeValue("name", field).size());
        // A preference that the type describes stays
        portlets.post(form(url).param("removePreference", "feeds").param("save", ""));
        portlets.post(form(url).param("save", ""));
        assertEquals(
                List.of("a", "b"),
                portlets.saved.get(0).getPortletPreferences().get("feeds").getValue());
    }

    @Test
    public void changesWhoMayUseThePortlet() throws Exception {
        final String url = portlets.edit();
        // Take a permission away, then add a group
        portlets.post(
                post(url)
                        .param("title", "News")
                        .param("name", "News")
                        .param("fname", "news")
                        .param("timeout", "5000")
                        .param("state", "PUBLISHED")
                        .param("shownPrincipal", STUDENTS)
                        .param(STUDENTS + "_SUBSCRIBE", "on")
                        .param("principals", ""));
        final String list = portlets.follow(get(url + "/principals/start"));
        final Document page = portlets.show(list);
        assertEquals("Select People and Groups", page.select("h3").text());
        assertEquals("Save", page.select("button[name=next]").text());
        assertTrue(page.select("a[href*=custom-group]").attr("href").contains("parent=local.0"));
        portlets.post(post(list).param("add", "group:local.2"));
        portlets.post(post(list).param("next", ""));
        // Without a choice of its own, such as in a second tab
        assertEquals(url, portlets.follow(get(list)));

        portlets.post(form(url).param("save", ""));
        final PortletDefinitionForm saved = portlets.saved.get(0);
        assertEquals(2, saved.getPrincipals().size());
        assertEquals(
                Set.of(
                        STUDENTS + "_SUBSCRIBE",
                        "group_local_2e_2_BROWSE",
                        "group_local_2e_2_SUBSCRIBE"),
                saved.getPermissions());
    }

    @Test
    public void keepsAGroupThatTheUserMayNotView() throws Exception {
        portlets.mvc.denying("local.1").denying(LIBRARY);
        final String url = portlets.edit();
        final Document page = portlets.show(url);
        assertFalse(page.text().contains("Students"));
        assertFalse(page.text().contains("Library"));
        assertEquals(2, page.getElementsContainingOwnText("1 more that you may not view.").size());

        // Also when the request says that the form had it
        portlets.post(form(url, page).param("shownPrincipal", STUDENTS).param("save", ""));

        assertEquals(
                Set.of(STUDENTS + "_BROWSE", STUDENTS + "_SUBSCRIBE"),
                portlets.saved.get(0).getPermissions());
        assertEquals(1, portlets.saved.get(0).getPrincipals().size());
        assertEquals(1, portlets.saved.get(0).getCategories().size());
    }

    @Test
    public void grantsTheConfigurationOnlyWhereThereIsOne() throws Exception {
        final String url = portlets.edit();
        assertTrue(portlets.show(url).select("[name$=_CONFIG], [name=configure]").isEmpty());
        final String config = STUDENTS + "_PORTLET_MODE_CONFIG";
        portlets.post(form(url).param(config, "on").param("addValue", "feeds"));

        doReturn(true).when(portlets.helper).supportsConfigMode(any());
        final Document page = portlets.show(url);
        assertFalse(page.select("[name=" + config + "]").hasAttr("checked"));
        // Nobody gave the administrator the permission to configure it, so the page says so
        assertTrue(page.select("[name=configure]").isEmpty());
        assertTrue(page.text().contains("To open it, you need the permissions to use"));
        assertEquals(
                URL, portlets.post(form(url, page).param(config, "on").param("configure", "")));
        assertTrue(portlets.saved.get(0).getPermissions().contains(config));
        assertTrue(portlets.show(URL).text().contains("News <i> was saved. You need permission"));

        // The permissions on a new one aren't known yet
        final String created =
                portlets.post(post(URL + "/portlet/new").param("typeId", Integer.toString(FEED)));
        assertFalse(portlets.show(created).text().contains("To open it, you need"));
    }

    /* Administrators with some permissions only */

    @Test
    public void offersOnlyTheStatesOfTheUser() throws Exception {
        portlets.setState(PortletLifecycleState.CREATED);
        portlets.allow(LIBRARY, PortletLifecycleState.CREATED, PortletLifecycleState.APPROVED);
        final String url = portlets.edit();
        final Document page = portlets.show(url);
        assertEquals(List.of("CREATED", "APPROVED"), page.select("[name=state]").eachAttr("value"));
        assertTrue(
                page.select("[name=publishDate], [name=expirationDate], [name=stopDate]")
                        .isEmpty());

        // Neither a state nor a date that was not on the form
        final MockHttpServletRequestBuilder request =
                post(url)
                        .param("title", "a")
                        .param("name", "a")
                        .param("fname", "a")
                        .param("timeout", "1");
        rejected(request.param("state", "PUBLISHED").param("save", ""));
        assertEquals(
                URL,
                portlets.post(
                        post(url)
                                .param("title", "a")
                                .param("name", "a")
                                .param("fname", "a")
                                .param("timeout", "1")
                                .param("state", "APPROVED")
                                .param("publishDate", "2199-01-01")
                                .param("save", "")));
        assertNull(portlets.saved.get(0).getPublishDateTime());
    }

    @Test
    public void needsThePermissionForTheStateOfThePortlet() throws Exception {
        portlets.allow(LIBRARY, PortletLifecycleState.CREATED, PortletLifecycleState.APPROVED);
        final String url = portlets.edit();
        final Document page = portlets.show(url);
        assertTrue(
                page.text()
                        .contains("You don't have permission to change a portlet in this state."));
        assertTrue(page.select("[name=state], .buttons [name=save]").isEmpty());
        // Another category doesn't help, because the portlet isn't in it yet
        final String list = portlets.follow(get(url + "/categories/start"));
        portlets.post(post(list).param("add", "category:" + CAMPUS));
        portlets.post(post(list).param("next", ""));
        for (final String button : List.of("save", "configure")) {
            portlets.mvc
                    .performWithCsrf(ADMIN, post(url).param("state", "CREATED").param(button, ""))
                    .andExpect(status().isForbidden());
        }
        assertEquals(List.of(), portlets.saved);
    }

    @Test
    public void needsThePermissionForThePlannedState() throws Exception {
        portlets.setState(PortletLifecycleState.PUBLISHED, PortletLifecycleState.EXPIRED);
        portlets.allow(
                LIBRARY,
                PortletLifecycleState.CREATED,
                PortletLifecycleState.APPROVED,
                PortletLifecycleState.PUBLISHED);

        portlets.mvc
                .performWithCsrf(ADMIN, form(portlets.edit()).param("save", ""))
                .andExpect(status().isForbidden());
    }

    @Test
    public void refusesPortletsOfOtherCategories() throws Exception {
        final String url = portlets.edit();
        portlets.allow(LIBRARY);
        // To begin with one, and to go on after the permission was taken away
        portlets.mvc
                .perform(ADMIN, get(URL + "/portlet/edit").param("id", NEWS))
                .andExpect(status().isForbidden());
        for (final String step :
                List.of(
                        "",
                        "/principals/start",
                        "/principals",
                        "/categories/start",
                        "/categories")) {
            portlets.mvc.perform(ADMIN, get(url + step)).andExpect(status().isForbidden());
            if (!step.endsWith("start")) {
                portlets.mvc
                        .performWithCsrf(
                                ADMIN, post(url + step).param("save", "").param("next", ""))
                        .andExpect(status().isForbidden());
            }
        }
        assertEquals(List.of(), portlets.saved);
    }

    @Test
    public void leavesTheLastDecisionToTheHelper() throws Exception {
        final String url = portlets.edit();
        final MockHttpServletRequestBuilder request = form(url).param("save", "");
        doThrow(new SecurityException("Not Authorized"))
                .when(portlets.helper)
                .savePortletRegistration(any(), any());

        portlets.mvc.performWithCsrf(ADMIN, request).andExpect(status().isForbidden());
    }

    @Test
    public void findsNothingForAnIdThatDoesNotExist() throws Exception {
        for (final String id : List.of("13", "", "x", "-1", "99999999999999999999")) {
            portlets.mvc
                    .perform(ADMIN, get(URL + "/portlet/edit").param("id", id))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    public void refusesOtherUsersAndFormsWithoutTheToken() throws Exception {
        final String url = portlets.edit();
        final List<String> pages = List.of("", "/type", "/portlet", "/principals", "/categories");
        for (final String step : pages) {
            check(get(url + step), get(url + step));
            check(post(url + step), post(url + step));
            portlets.mvc
                    .perform(ADMIN, post(url + step).param("save", ""))
                    .andExpect(status().isForbidden());
        }
        check(get(url + "/principals/start"), get(url + "/principals/start"));
        check(get(URL + "/portlet/new"), get(URL + "/portlet/new"));
        check(post(URL + "/portlet/new"), post(URL + "/portlet/new"));
        check(get(URL + "/portlet/edit?id=12"), get(URL + "/portlet/edit?id=12"));
        final String custom = URL + "/custom-group?parent=local.0&from=/draft/1/principals";
        check(get(custom), get(custom));
        portlets.mvc
                .perform(ADMIN, post(URL + "/portlet/new").param("typeId", "3"))
                .andExpect(status().isForbidden());
        assertEquals(List.of(), portlets.saved);
    }

    private void check(
            MockHttpServletRequestBuilder forStudent, MockHttpServletRequestBuilder forGuest)
            throws Exception {
        portlets.mvc.performWithCsrf(STUDENT, forStudent).andExpect(status().isForbidden());
        assertTrue(
                portlets.mvc
                        .performWithCsrf(GUEST, forGuest)
                        .andReturn()
                        .getResponse()
                        .getRedirectedUrl()
                        .startsWith(AdminPagesMvc.LOGIN_URL));
    }

    @Test
    public void cancelsWithoutAChange() throws Exception {
        final String url = portlets.edit();
        final String list = portlets.follow(get(url + "/principals/start"));
        portlets.post(post(list).param("add", "group:local.2"));
        assertEquals(url, portlets.post(post(list).param("cancel", "")));
        assertFalse(portlets.show(url).text().contains("Staff"));

        portlets.mvc
                .performWithCsrf(ADMIN, post(url).param("cancel", ""))
                .andExpect(redirectedUrl(URL));

        assertEquals(List.of(), portlets.saved);
        assertEquals(URL, portlets.follow(get(url)));
    }

    /** A site can keep its sessions in Redis. */
    @Test
    public void keepsADraftOutsideTheServer() {
        final PortletDefinitionForm form = new PortletDefinitionForm();
        form.setTitle("News");
        form.addCategory(portlets.library);
        form.getPortletPreferences().put("a", new StringListAttribute(new String[] {"1"}));

        final PortletDraft copy = SerializationUtils.clone(new PortletDraft(form));

        assertEquals("News", copy.getDetails().getTitle());
        assertEquals(Set.of(portlets.library), copy.getForm().getCategories());
        assertEquals("1", copy.getForm().getPortletPreferences().get("a").getValue().get(0));
    }
}
