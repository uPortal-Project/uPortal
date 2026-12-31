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
package org.apereo.portal.adminpages.attributeswapper;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper.PeopleShown;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public class AttributeSwapperControllerTest {

    private static final String URL = "/uPortal/admin/attribute-swapper";
    private static final String ANY_TEXT = "\u00c9mile \u65e5\u672c \ud83d\ude00 <b>&";

    private final PortalRootPersonAttributeDao dao = mock(PortalRootPersonAttributeDao.class);
    private final IPersonLookupHelper lookup = mock(IPersonLookupHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final PersonAttributeSource stored = mock(PersonAttributeSource.class);
        when(dao.getDelegatePersonAttributeDao()).thenReturn(stored);
        when(dao.getAttributeNames()).thenReturn(Set.of("department", "nick name", "title"));
        when(stored.getPerson(eq(ADMIN)))
                .thenReturn(
                        new SimplePersonAttributes(
                                ADMIN, Map.of("department", List.of("Physics"))));
        when(dao.getPerson(eq(ADMIN)))
                .thenReturn(
                        new SimplePersonAttributes(ADMIN, Map.of("department", List.of(ANY_TEXT))));

        when(lookup.getQueryAttributes(any(PortletPreferences.class)))
                .thenReturn(new TreeSet<>(Set.of("department", "username")));
        final SimplePersonAttributes other =
                new SimplePersonAttributes(
                        "o'da&",
                        Map.of("displayName", List.of("Oda"), "department", List.of(ANY_TEXT)));
        when(lookup.findPerson(any(), eq("o'da&"))).thenReturn(other);
        when(lookup.findPeople(any(), any())).thenReturn(new PeopleShown(List.of(), false));
        when(lookup.findPeople(any(), eq(Map.of("department", ANY_TEXT))))
                .thenReturn(new PeopleShown(List.of(other), false));

        mvc =
                new AdminPagesMvc("attribute-swapper")
                        .withBean(PortalRootPersonAttributeDao.class, dao)
                        .withBean(IPersonLookupHelper.class, lookup);
    }

    @Test
    public void showsTheStoredAndTheCurrentValues() throws Exception {
        final Document page = show(get(URL));

        final Element department = page.select("tbody tr").get(0);
        assertEquals("department", department.selectFirst("th").text());
        assertEquals("Physics", department.selectFirst("td").text());
        assertEquals(ANY_TEXT, department.select("input[name=value.department]").val());
        // A message has the name of this one
        assertEquals("Title", page.select("tbody th").get(2).text());
        assertEquals(3, page.select("thead th").size());
        assertEquals(mvc.csrfToken(), page.select("form input[name=_csrf]").val());
    }

    @Test
    public void showsThePageInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals(
                "Mettre \u00e0 jour les attributs",
                show(get(URL)).selectFirst("form button").text());
    }

    @Test
    public void changesTheValues() throws Exception {
        mvc.performWithCsrf(
                        ADMIN,
                        post(URL)
                                .param("value.department", "Physics")
                                .param("value.nick name", ANY_TEXT)
                                .param("value.title", ""))
                .andExpect(redirectedUrl(URL));

        verify(dao).setUserAttributeOverride(ADMIN, Map.of("nick name", ANY_TEXT));
        assertEquals(
                "Your attributes were changed.", show(get(URL)).select("[role=status]").text());
    }

    @Test
    public void resetsTheValues() throws Exception {
        mvc.performWithCsrf(
                        ADMIN,
                        post(URL)
                                .param("value.department", "Law")
                                .param("username", "o'da&")
                                .param("reset", "true"))
                .andExpect(redirectedUrl(URL));

        verify(dao).removeUserAttributeOverride(ADMIN);
        verify(dao, never()).setUserAttributeOverride(any(), any());
    }

    @Test
    public void copiesTheMarkedValuesOfAnotherPerson() throws Exception {
        final Document page = show(get(URL).param("username", "o'da&"));
        assertEquals("Value for o'da&", page.select("thead th").get(3).text());
        assertEquals("o'da&", page.select("input[name=username]").val());
        // Only values that the other person has can be copied
        assertEquals("department", page.select("input[name=copy]").val());
        assertEquals(ANY_TEXT, page.select("tbody label").text());

        mvc.performWithCsrf(
                        ADMIN,
                        post(URL)
                                .param("value.department", "Law")
                                .param("value.title", "Dean")
                                .param("copy", "department")
                                .param("username", "o'da&"))
                .andExpect(redirectedUrl(URL + "?username=o%27da%26"));

        verify(dao)
                .setUserAttributeOverride(ADMIN, Map.of("department", ANY_TEXT, "title", "Dean"));
    }

    @Test
    public void copiesNothingFromAPersonThatTheUserMayNotSee() throws Exception {
        mvc.perform(ADMIN, get(URL).param("username", "hidden")).andExpect(status().isNotFound());
        mvc.performWithCsrf(
                        ADMIN, post(URL).param("copy", "department").param("username", "hidden"))
                .andExpect(status().isNotFound());

        verifyNothingChanged();
    }

    @Test
    public void refusesAttributesThatTheDefinitionDoesNotOffer() throws Exception {
        for (final MockHttpServletRequestBuilder request :
                List.of(
                        post(URL).param("value.username", "root").param("value.title", "Dean"),
                        post(URL).param("copy", "username").param("username", "o'da&"))) {
            assertEquals(
                    "'username' is not a valid swap attribute",
                    mvc.content(
                                    mvc.performWithCsrf(ADMIN, request)
                                            .andExpect(status().isOk())
                                            .andReturn())
                            .select("[role=alert]")
                            .text());
        }
        verify(dao, never()).setUserAttributeOverride(any(), any());
    }

    @Test
    public void findsAPerson() throws Exception {
        final Document search = show(get(URL + "/person"));
        assertEquals(URL + "/person", search.select("form").attr("action"));
        assertEquals(
                List.of("Default (directory attributes)", "Department", "Net ID"),
                search.select("option").eachText());
        assertTrue(search.select("table, [role=status]").isEmpty());

        final Document found =
                show(get(URL + "/person").param("attribute", "department").param("q", ANY_TEXT));
        assertEquals(List.of("Oda", "o'da&"), found.select("tbody td").eachText());
        assertEquals(URL + "?username=o'da%26", found.select("td a").attr("href"));
        assertEquals("department", found.select("option[selected]").val());
        assertEquals(ANY_TEXT, found.select("input[name=q]").val());
    }

    @Test
    public void searchesAllAttributesAndSaysThatNobodyWasFound() throws Exception {
        assertEquals(
                "No Results",
                show(get(URL + "/person").param("attribute", "").param("q", "x"))
                        .select("[role=status]")
                        .text());
        verify(lookup).findPeople(any(), eq(Map.of("department", "x", "username", "x")));
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        mvc.perform(ADMIN, post(URL).param("value.title", "Dean"))
                .andExpect(status().isForbidden());
        mvc.perform(ADMIN, post(URL).param("reset", "true")).andExpect(status().isForbidden());

        verifyNothingChanged();
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyRequest()) {
            mvc.performWithCsrf(STUDENT, request).andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyRequest()) {
            assertTrue(
                    mvc.performWithCsrf(GUEST, request)
                            .andExpect(status().isFound())
                            .andReturn()
                            .getResponse()
                            .getRedirectedUrl()
                            .startsWith(LOGIN_URL + URL));
        }
        verifyNothingChanged();
    }

    private static List<MockHttpServletRequestBuilder> everyRequest() {
        return List.of(
                get(URL),
                get(URL + "/person").param("q", "x"),
                post(URL).param("value.title", "Dean"),
                post(URL).param("reset", "true"));
    }

    private void verifyNothingChanged() {
        verify(dao, never()).setUserAttributeOverride(any(), any());
        verify(dao, never()).removeUserAttributeOverride(any());
        verify(lookup, never()).findPeople(any(), any());
    }

    private Document show(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.content(mvc.perform(ADMIN, request).andExpect(status().isOk()).andReturn());
    }
}
