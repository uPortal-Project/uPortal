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
package org.apereo.portal.adminpagestest;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GHOST;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpSession;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.adminpages.personlookup.PersonLookup;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper.PeopleShown;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The entity selector and the person lookup, on a page that has nothing else. */
public class PickersTest {

    private static final String URL = "/uPortal/admin/demo-page";
    private static final String STUDENTS = "group:local.1";
    private static final String STAFF = "group:local.2";

    /** A page with a selection of groups, and a lookup that shows whom the user chose. */
    @AdminPage("demo-page")
    public static class DemoController {

        private final EntitySelector entitySelector;
        private final PersonLookup personLookup;
        private final IGroupListHelper groups;
        private final Drafts drafts;

        public DemoController(
                EntitySelector entitySelector,
                PersonLookup personLookup,
                IGroupListHelper groups,
                Drafts drafts) {
            this.entitySelector = entitySelector;
            this.personLookup = personLookup;
            this.groups = groups;
            this.drafts = drafts;
        }

        @PostMapping("/start")
        public String start(AdminPageFrame page, HttpSession session) {
            final EntitySelection selection =
                    new EntitySelection(
                            List.of(EntityEnum.GROUP, EntityEnum.PERSON),
                            true,
                            groups.getRootEntity("group"));
            selection.addStored(groups.getEntity("group", "local.3", false));
            return "redirect:" + page.getPath() + "/groups/" + drafts.add(session, selection);
        }

        @GetMapping("/groups/{draft}")
        public String select(
                @PathVariable String draft,
                @RequestParam(required = false) String entity,
                @RequestParam(required = false) String q,
                AdminPageFrame page,
                HttpSession session,
                Model model) {
            model.addAttribute("path", "/groups/" + draft);
            model.addAttribute(
                    "selector",
                    entitySelector.view(
                            drafts.get(session, draft, EntitySelection.class),
                            entity,
                            q,
                            page.getPerson()));
            return "demo-page/selector";
        }

        @PostMapping("/groups/{draft}")
        public String change(
                @PathVariable String draft,
                EntitySelector.Change change,
                AdminPageFrame page,
                HttpSession session,
                RedirectAttributes redirectAttributes) {
            drafts.change(
                    session,
                    draft,
                    EntitySelection.class,
                    selection -> entitySelector.apply(change, selection, page.getPerson()));
            change.addTo(redirectAttributes);
            return "redirect:" + page.getPath() + "/groups/" + draft;
        }

        /** What a page would change in what is stored. */
        @GetMapping("/groups/{draft}/changes")
        public ResponseEntity<String> changes(
                @PathVariable String draft, AdminPageFrame page, HttpSession session) {
            final EntitySelection selection = drafts.get(session, draft, EntitySelection.class);
            return ResponseEntity.ok(
                    ids(entitySelector.getAdded(selection, page.getPerson()))
                            + " / "
                            + ids(entitySelector.getRemoved(selection)));
        }

        private static List<String> ids(List<JsonEntityBean> entities) {
            return entities.stream().map(JsonEntityBean::getId).collect(Collectors.toList());
        }

        /** What a page would store. */
        @GetMapping("/groups/{draft}/selected")
        public ResponseEntity<String> selected(
                @PathVariable String draft, AdminPageFrame page, HttpSession session) {
            return ResponseEntity.ok(
                    entitySelector
                            .getSelected(
                                    drafts.get(session, draft, EntitySelection.class),
                                    page.getPerson())
                            .stream()
                            .map(JsonEntityBean::getId)
                            .collect(Collectors.joining(",")));
        }

        @GetMapping
        public String lookUp(
                @RequestParam(required = false) String attribute,
                @RequestParam(required = false) String q,
                PortletPreferences preferences,
                AdminPageFrame page,
                Model model) {
            model.addAttribute(
                    "lookup", personLookup.view(preferences, attribute, q, page.getPerson()));
            return "demo-page/lookup";
        }

        @GetMapping("/user")
        public ResponseEntity<String> user(@RequestParam String username, AdminPageFrame page) {
            return ResponseEntity.ok(personLookup.find(username, page.getPerson()).getName());
        }
    }

    private final IGroupListHelper groups = mock(IGroupListHelper.class);
    private final IPersonLookupHelper people = mock(IPersonLookupHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        final JsonEntityBean everyone = group("local.0", "Everyone");
        final JsonEntityBean students = group("local.1", "Students <b>");
        final JsonEntityBean staff = group("local.2", "Staff");
        group("local.3", "Faculty");
        everyone.addChild(students);
        everyone.addChild(staff);
        when(groups.getRootEntity("group")).thenReturn(everyone);
        when(groups.search("group", "stu")).thenReturn(Set.of(students, staff));
        when(people.getQueryAttributes(any(PortletPreferences.class)))
                .thenReturn(new LinkedHashSet<>(List.of("sn", "x-id")));
        mvc =
                new AdminPagesMvc("demo-page")
                        .withController(DemoController.class)
                        .withBean(IGroupListHelper.class, groups)
                        .withBean(IPersonLookupHelper.class, people);
    }

    private JsonEntityBean group(String id, String name) {
        final JsonEntityBean group = new JsonEntityBean();
        group.setEntityType(EntityEnum.GROUP);
        group.setId(id);
        group.setName(name);
        group.setTargetString(id);
        when(groups.getEntity(eq("group"), eq(id), anyBoolean())).thenReturn(group);
        return group;
    }

    private String start() throws Exception {
        return mvc.performWithCsrf(ADMIN, post(URL + "/start"))
                .andReturn()
                .getResponse()
                .getRedirectedUrl();
    }

    private Document show(String url) throws Exception {
        return mvc.content(mvc.perform(ADMIN, get(url)).andExpect(status().isOk()).andReturn());
    }

    private static String basket(Document page) {
        return page.select(".selection-basket").text();
    }

    @Test
    public void addsAndRemovesWhatTheUserChooses() throws Exception {
        final String url = start();
        Document page = show(url);
        assertEquals("Faculty Remove Faculty", basket(page));
        assertEquals(List.of("Staff", "Students <b>"), page.select(".member-list td a").eachText());
        for (final String form : page.select("form").eachAttr("action")) {
            assertEquals(url, form);
        }

        mvc.performWithCsrf(ADMIN, post(url).param("add", STUDENTS).param("q", "stu"))
                .andExpect(redirectedUrl(url + "?q=stu"));
        page = show(url);
        assertEquals("Faculty Remove Faculty Students <b> Remove Students <b>", basket(page));

        mvc.performWithCsrf(ADMIN, post(url).param("remove", STUDENTS));
        assertEquals("Faculty Remove Faculty", basket(show(url)));
        // Also what was stored before
        mvc.performWithCsrf(ADMIN, post(url).param("remove", "group:local.3"));
        assertEquals("Nothing Selected", basket(show(url)));
    }

    @Test
    public void findsAndAddsOnlyWhatTheUserMayView() throws Exception {
        mvc.denying("local.2");
        final String url = start();

        assertEquals(
                List.of("Students <b>"),
                show(url + "?q=stu").select(".search-list td:first-child").eachText());
        mvc.performWithCsrf(ADMIN, post(url).param("add", STAFF)).andExpect(status().isForbidden());
        mvc.perform(ADMIN, get(url + "?entity=" + STAFF)).andExpect(status().isForbidden());
        assertEquals(List.of("Students <b>"), show(url).select(".member-list td a").eachText());
        assertEquals("Faculty Remove Faculty", basket(show(url)));
    }

    @Test
    public void checksAgainWhatTheUserChoseAndKeepsWhatWasStored() throws Exception {
        final String url = start();
        mvc.performWithCsrf(ADMIN, post(url).param("add", STUDENTS));
        mvc.performWithCsrf(ADMIN, post(url).param("add", STAFF));

        mvc.denying("local.1").denying("local.3");

        mvc.perform(ADMIN, get(url + "/selected")).andExpect(content().string("local.3,local.2"));
        assertEquals(
                "1 more that you may not view stay in the selection. Students <b> Remove"
                        + " Students <b> Staff Remove Staff",
                basket(show(url)));
        mvc.performWithCsrf(ADMIN, post(url).param("remove", "group:local.3"))
                .andExpect(status().isForbidden());
    }

    @Test
    public void tellsWhatTheUserChanged() throws Exception {
        final String url = start();
        final String changes = url + "/changes";
        mvc.perform(ADMIN, get(changes)).andExpect(content().string("[] / []"));

        mvc.performWithCsrf(ADMIN, post(url).param("add", STAFF));
        mvc.performWithCsrf(ADMIN, post(url).param("remove", "group:local.3"));
        mvc.perform(ADMIN, get(changes)).andExpect(content().string("[local.2] / [local.3]"));

        // Back as it was
        mvc.performWithCsrf(ADMIN, post(url).param("add", "group:local.3"));
        mvc.performWithCsrf(ADMIN, post(url).param("remove", STAFF));
        mvc.perform(ADMIN, get(changes)).andExpect(content().string("[] / []"));
    }

    @Test
    public void refusesAPersonWhoDoesNotExist() throws Exception {
        for (final String id : List.of(GHOST, "amy")) {
            final JsonEntityBean person = new JsonEntityBean();
            person.setEntityType(EntityEnum.PERSON);
            person.setId(id);
            person.setTargetString(id);
            when(groups.getEntity("person", id, false)).thenReturn(person);
        }
        final String url = start();

        mvc.performWithCsrf(ADMIN, post(url).param("add", "person:" + GHOST))
                .andExpect(status().isBadRequest());
        mvc.performWithCsrf(ADMIN, post(url).param("add", "person:amy"))
                .andExpect(redirectedUrl(url));
    }

    @Test
    public void refusesATypeThatCannotBeChosen() throws Exception {
        final String url = start();
        for (final String key : List.of("portlet:1", "group:gone", "nonsense")) {
            mvc.performWithCsrf(ADMIN, post(url).param("add", key))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    public void startsAgainWithoutTheDraft() throws Exception {
        mvc.perform(ADMIN, get(URL + "/groups/gone")).andExpect(redirectedUrl(URL));

        assertEquals(
                "This step is no longer available. Start again here.",
                show(URL).select("[role=status]").text());
    }

    @Test
    public void searchesAllAttributesOrOne() throws Exception {
        when(people.findPeople(any(), eq(Map.of("sn", "李 & é", "x-id", "李 & é"))))
                .thenReturn(
                        new PeopleShown(
                                List.of(
                                        new SimplePersonAttributes(
                                                "k&lee",
                                                Map.of("displayName", List.of("Kim <Lee>"))),
                                        new SimplePersonAttributes("noname", Map.of())),
                                true));
        when(people.findPeople(any(), eq(Map.of("sn", "x"))))
                .thenReturn(new PeopleShown(List.of(), false));

        Document page = mvc.content(search("", " 李 & é "));

        assertEquals(
                List.of("Default (directory attributes)", "Last Name", "x-id"),
                page.select("option").eachText());
        // The portal page has a search as well, so this one needs a name
        assertEquals("Search for Users", page.selectFirst("form[role=search]").attr("aria-label"));
        assertEquals(List.of("Kim <Lee>", "noname"), page.select("tbody a").eachText());
        assertEquals(URL + "/user?username=k%26lee", page.selectFirst("tbody a").attr("href"));
        assertTrue(page.select("[role=status]").text().startsWith("More people match"));
        page = mvc.content(search("sn", "x"));
        assertEquals("No Results", page.select("[role=status]").text());
        assertEquals("Last Name", page.select("option[selected]").text());
    }

    private MvcResult search(String attribute, String query) throws Exception {
        return mvc.perform(ADMIN, get(URL).param("attribute", attribute).param("q", query))
                .andExpect(status().isOk())
                .andReturn();
    }

    @Test
    public void linksTheUserNameWhenTheDisplayNameShowsNothing() throws Exception {
        final List<String> blanks = List.of("", " ", "\u00a0");
        when(people.findPeople(any(), any()))
                .thenReturn(
                        new PeopleShown(
                                blanks.stream()
                                        .map(
                                                blank ->
                                                        new SimplePersonAttributes(
                                                                "kim",
                                                                Map.of(
                                                                        "displayName",
                                                                        List.of(blank))))
                                        .collect(Collectors.toList()),
                                false));

        assertEquals(
                List.of("kim", "kim", "kim"),
                mvc.content(search("", "kim")).select("tbody a").eachText());
    }

    @Test
    public void searchesOnlyTheAttributesOfThePreferences() throws Exception {
        assertTrue(show(URL).select("table, [role=status]").isEmpty());
        mvc.perform(ADMIN, get(URL).param("attribute", "password").param("q", "x"))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void saysNothingAboutAPersonWhomTheUserMayNotView() throws Exception {
        when(people.findPerson(any(), eq("kim")))
                .thenReturn(new SimplePersonAttributes("kim", Map.of()));

        mvc.perform(ADMIN, get(URL + "/user?username=kim")).andExpect(status().isOk());
        mvc.perform(ADMIN, get(URL + "/user?username=hidden")).andExpect(status().isNotFound());
    }

    @Test
    public void findsNobodyByAPattern() throws Exception {
        // The person directory takes a * for any text
        when(people.findPerson(any(), eq("*"))).thenThrow(new IllegalStateException("7 people"));
        when(people.findPerson(any(), eq("facult*")))
                .thenReturn(new SimplePersonAttributes("faculty", Map.of()));

        for (final String username : List.of("*", "facult*")) {
            mvc.perform(ADMIN, get(URL + "/user").param("username", username))
                    .andExpect(status().isNotFound());
        }
    }
}
