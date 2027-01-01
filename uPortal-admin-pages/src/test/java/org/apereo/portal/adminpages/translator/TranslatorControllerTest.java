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
package org.apereo.portal.adminpages.translator;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.PersistenceException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.i18n.Message;
import org.apereo.portal.i18n.dao.IMessageDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlets.localization.LocaleBean;
import org.apereo.portal.portlets.localization.UserLocaleHelper;
import org.apereo.portal.security.IPermission;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * {@code ADMIN} may translate messages and the calendar. {@code DEVELOPER} may open the page and
 * translate the news, and no messages.
 */
public class TranslatorControllerTest {

    private static final String DEVELOPER = "developer";
    private static final String URL = "/uPortal/admin/translator";
    private static final String CALENDAR = URL + "/portlet/fr/calendar";
    private static final String NEWS = URL + "/portlet/fr/news";
    private static final String MESSAGES = URL + "/message/fr";
    private static final String ANY_TEXT = "\u00c9cole \u65e5\u672c \ud83d\ude00 <b>";

    private final IPortletDefinitionDao portlets = mock(IPortletDefinitionDao.class);
    private final IMessageDao messages = mock(IMessageDao.class);
    private final Message message = mock(Message.class);
    private final IPortletDefinition calendar = portlet("calendar", "Calendar <1>");
    private final IPortletDefinition news = portlet("news", "News");
    private final UserLocaleHelper locales = mock(UserLocaleHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        when(portlets.getPortletDefinitions()).thenReturn(List.of(news, calendar));
        when(portlets.getPortletDefinitionByFname("calendar")).thenReturn(calendar);
        when(portlets.getPortletDefinitionByFname("news")).thenReturn(news);
        doAnswer(
                        call -> {
                            call.<Consumer<IPortletDefinition>>getArgument(1)
                                    .accept(call.getArgument(0));
                            return null;
                        })
                .when(portlets)
                .changeTranslations(any(), any());
        when(message.getValue()).thenReturn(ANY_TEXT);
        when(messages.getCodes()).thenReturn(Set.of("b/c?&", "a"));
        when(messages.getMessage("b/c?&", Locale.FRENCH)).thenReturn(message);
        when(locales.getLocales(any()))
                .thenReturn(
                        List.of(
                                new LocaleBean(Locale.ENGLISH, Locale.ENGLISH),
                                new LocaleBean(Locale.FRENCH, Locale.ENGLISH)));
        mvc =
                new AdminPagesMvc("translator")
                        .withBean(IPortletDefinitionDao.class, portlets)
                        .withBean(IMessageDao.class, messages)
                        .withBean(UserLocaleHelper.class, locales)
                        .publish(
                                "translator",
                                "translator",
                                mock(PortletPreferences.class),
                                ADMIN,
                                DEVELOPER)
                        .grant(
                                ADMIN,
                                principal -> {
                                    when(principal.canManage("id-calendar")).thenReturn(true);
                                    when(principal.hasPermission(
                                                    IPermission.PORTAL_SYSTEM,
                                                    IPermission.ALL_PERMISSIONS_ACTIVITY,
                                                    IPermission.ALL_TARGET))
                                            .thenReturn(true);
                                })
                        .grant(
                                DEVELOPER,
                                principal -> when(principal.canManage("id-news")).thenReturn(true));
    }

    private static IPortletDefinition portlet(String fname, String title) {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn("id-" + fname);
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        when(portlet.getFName()).thenReturn(fname);
        when(portlet.getTitle()).thenReturn(title);
        when(portlet.getName()).thenReturn("Name of " + fname);
        when(portlet.getDescription()).thenReturn("About " + fname);
        when(portlet.getTitle("fr")).thenReturn(ANY_TEXT);
        when(portlet.getName("fr")).thenReturn("Name of " + fname);
        when(portlet.getDescription("fr")).thenReturn("About " + fname);
        return portlet;
    }

    @Test
    public void listsThePortletsThatTheUserMayManage() throws Exception {
        final Document page = show(ADMIN, get(URL).param("language", "fr"));
        assertEquals(List.of("Calendar <1>"), page.select("li a").eachText());
        assertEquals(CALENDAR, page.select("li a").attr("href"));
        assertEquals(List.of("Portlet", "Message"), page.select("#kind option").eachText());
        assertEquals("fr", page.select("#language option[selected]").val());

        final Document developers = show(DEVELOPER, get(URL));
        assertEquals(List.of("News"), developers.select("li a").eachText());
        assertEquals(List.of("Portlet"), developers.select("#kind option").eachText());
        assertEquals("en", developers.select("#language option[selected]").val());
    }

    @Test
    public void saysThatThereIsNoPortletToTranslate() throws Exception {
        mvc.grant(DEVELOPER, principal -> {});

        final Document page = show(DEVELOPER, get(URL));
        assertTrue(page.text().contains("you have no right to manage a portlet"), page.text());
        assertTrue(page.select("li").isEmpty());
    }

    @Test
    public void showsThePageInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals("Afficher", show(ADMIN, get(URL)).select("form button").text());
    }

    @Test
    public void showsTheOriginalAndTheTranslatedTexts() throws Exception {
        final Document page = show(ADMIN, get(CALENDAR));

        assertEquals("Translating portlet definition: Calendar <1>", page.select("h3").text());
        assertEquals("Original Message: Calendar <1>", page.select("#title-original").text());
        assertEquals(ANY_TEXT, page.select("#title").val());
        assertEquals("About calendar", page.select("textarea").text());
        assertEquals(CALENDAR, page.select("form").attr("action"));
        assertEquals(mvc.csrfToken(), page.select("form input[name=_csrf]").val());
    }

    @Test
    public void savesTheTextsThatDifferFromTheOriginal() throws Exception {
        send(
                        ADMIN,
                        post(CALENDAR)
                                .param("title", ANY_TEXT)
                                .param("name", "Name of calendar")
                                .param("description", " "))
                .andExpect(redirectedUrl(URL + "?kind=portlet&language=fr"));

        verify(calendar).addLocalizedTitle("fr", ANY_TEXT);
        verify(calendar).addLocalizedName("fr", null);
        verify(calendar).addLocalizedDescription("fr", null);
        verify(portlets).changeTranslations(eq(calendar), any());
        assertEquals(
                "Portlet definition translation has been successfully saved",
                show(ADMIN, get(URL).queryParam("kind", "portlet").queryParam("language", "fr"))
                        .select("[role=status]")
                        .text());
    }

    /** Another user may have changed the other texts since the form was opened. */
    @Test
    public void savesOnlyWhatTheUserChanged() throws Exception {
        when(calendar.getDescription("fr")).thenReturn("One\nTwo");
        final Document form = show(ADMIN, get(CALENDAR));
        assertEquals(ANY_TEXT, form.select("input[name=shownTitle]").val());

        send(
                        ADMIN,
                        post(CALENDAR)
                                .param("title", ANY_TEXT)
                                .param("shownTitle", ANY_TEXT)
                                .param("name", "Nom")
                                .param("shownName", "Name of calendar")
                                .param("description", "One\r\nTwo")
                                .param("shownDescription", "One\nTwo"))
                .andExpect(status().isFound());

        verify(calendar).addLocalizedName("fr", "Nom");
        verify(calendar, never()).addLocalizedTitle(any(), any());
        verify(calendar, never()).addLocalizedDescription(any(), any());
    }

    @Test
    public void savesNothingWhenNothingChanged() throws Exception {
        send(
                        ADMIN,
                        post(CALENDAR)
                                .param("title", "a")
                                .param("shownTitle", "a")
                                .param("shownName", "")
                                .param("shownDescription", ""))
                .andExpect(status().isFound());
        send(
                        ADMIN,
                        post(MESSAGES)
                                .param("code", "b/c?&")
                                .param("value", "a")
                                .param("shownValue", "a"))
                .andExpect(status().isFound());

        verifyNothingSaved();
    }

    @Test
    public void keepsWhatTheFormShowedAfterAnError() throws Exception {
        final Document page =
                content(
                        send(
                                ADMIN,
                                post(CALENDAR)
                                        .param("title", "x".repeat(129))
                                        .param("shownTitle", "before")));

        assertEquals("before", page.select("input[name=shownTitle]").val());
    }

    @Test
    public void marksTheLanguageOfTheTexts() throws Exception {
        assertEquals(
                List.of("fr", "fr", "fr"),
                show(ADMIN, get(CALENDAR)).select(".form-control[dir=auto]").eachAttr("lang"));
        assertEquals("fr", show(ADMIN, get(MESSAGES)).select("textarea[dir=auto]").attr("lang"));
        assertEquals(
                List.of("English", "French (Canada)"),
                languages(Locale.ENGLISH, Locale.CANADA_FRENCH));
    }

    private List<String> languages(Locale... locales) throws Exception {
        when(this.locales.getLocales(any()))
                .thenReturn(
                        Stream.of(locales)
                                .map(one -> new LocaleBean(one, Locale.ENGLISH))
                                .collect(Collectors.toList()));
        return show(ADMIN, get(URL)).select("#language option").eachText();
    }

    @Test
    public void letsADeveloperTranslateAPortletThatTheyManage() throws Exception {
        show(DEVELOPER, get(NEWS));
        send(DEVELOPER, post(NEWS).param("title", "Nouvelles")).andExpect(status().isFound());

        verify(news).addLocalizedTitle("fr", "Nouvelles");
        verify(portlets).changeTranslations(eq(news), any());
    }

    @Test
    public void refusesAPortletThatTheUserMayNotManage() throws Exception {
        mvc.perform(DEVELOPER, get(CALENDAR)).andExpect(status().isForbidden());
        send(DEVELOPER, post(CALENDAR).param("title", "x")).andExpect(status().isForbidden());
        mvc.perform(ADMIN, get(NEWS)).andExpect(status().isForbidden());
        send(ADMIN, post(NEWS).param("title", "x")).andExpect(status().isForbidden());

        verifyNothingSaved();
    }

    @Test
    public void refusesTextsThatAreTooLong() throws Exception {
        final Document page = content(send(ADMIN, post(CALENDAR).param("title", "x".repeat(129))));
        assertEquals("Enter at most 128 characters.", page.select("#title-error").text());
        assertEquals("x".repeat(129), page.select("#title").val());
        final Document value =
                content(
                        send(
                                ADMIN,
                                post(MESSAGES)
                                        .param("code", "a")
                                        .param("value", "x".repeat(1025))));
        assertEquals("value", value.select("[aria-invalid=true]").attr("id"));

        verifyNothingSaved();
    }

    @Test
    public void changesAMessage() throws Exception {
        final Document list =
                show(ADMIN, get(URL).param("kind", "message").param("language", "fr"));
        assertEquals(List.of("a", "b/c?&"), list.select("li a").eachText());
        assertEquals(MESSAGES, list.select("p a").attr("href"));

        final Document form = show(ADMIN, get(MESSAGES).param("code", "b/c?&"));
        assertEquals("Translating message: b/c?&", form.select("h3").text());
        assertEquals(ANY_TEXT, form.select("textarea").text());
        assertEquals("b/c?&", form.select("input[name=code]").val());
        send(ADMIN, post(MESSAGES).param("code", "b/c?&").param("value", "new"))
                .andExpect(redirectedUrl(URL + "?kind=message&language=fr"));

        verify(message).setValue("new");
        verify(messages).updateMessage(message);
        verify(messages, never()).createMessage(any(), any(), any());
    }

    @Test
    public void addsAMessage() throws Exception {
        final Document form = show(ADMIN, get(MESSAGES));
        assertEquals("Add Message", form.select("h3").text());
        assertEquals("text", form.select("input[name=code]").attr("type"));

        send(
                        ADMIN,
                        post(MESSAGES)
                                .param("added", "true")
                                .param("code", " new.code ")
                                .param("value", ANY_TEXT))
                .andExpect(redirectedUrl(URL + "?kind=message&language=fr"));

        verify(messages).createMessage("new.code", Locale.FRENCH, ANY_TEXT);
    }

    @Test
    public void changesAMessageThatAnotherUserAddedAtTheSameMoment() throws Exception {
        when(messages.getMessage("new.code", Locale.FRENCH)).thenReturn(null, message);
        when(messages.createMessage(any(), any(), any()))
                .thenThrow(new PersistenceException("exists"));

        send(ADMIN, post(MESSAGES).param("code", "new.code").param("value", "new"))
                .andExpect(redirectedUrl(URL + "?kind=message&language=fr"));

        verify(message).setValue("new");
        verify(messages).updateMessage(message);
    }

    @Test
    public void asksForTheCodeAndTheTextOfAMessage() throws Exception {
        final Document page = content(send(ADMIN, post(MESSAGES).param("added", "true")));

        assertEquals(List.of("code", "value"), page.select("[aria-invalid=true]").eachAttr("id"));
        final Document wrong =
                content(send(ADMIN, post(MESSAGES).param("code", "a").param("value", "Hi {name")));
        assertEquals(
                "A placeholder in curly braces, such as {0}, isn't complete.",
                wrong.select("#value-error").text());
        verifyNothingSaved();
    }

    @Test
    public void refusesMessagesToAnybodyButAnAdministrator() throws Exception {
        mvc.perform(DEVELOPER, get(URL).param("kind", "message")).andExpect(status().isForbidden());
        mvc.perform(DEVELOPER, get(MESSAGES)).andExpect(status().isForbidden());
        mvc.perform(DEVELOPER, get(MESSAGES).param("code", "a")).andExpect(status().isForbidden());
        send(DEVELOPER, post(MESSAGES).param("code", "a").param("value", "x"))
                .andExpect(status().isForbidden());

        verifyNothingSaved();
    }

    @Test
    public void answers404ForAnUnknownLanguageOrPortlet() throws Exception {
        for (final String url :
                List.of(
                        URL + "/portlet/xx/calendar",
                        URL + "/portlet/fr/missing",
                        URL + "/message/xx")) {
            mvc.perform(ADMIN, get(url)).andExpect(status().isNotFound());
            send(ADMIN, post(url).param("code", "a").param("value", "x"))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(ADMIN, get(URL).param("language", "xx")).andExpect(status().isNotFound());
        verifyNothingSaved();
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            mvc.perform(ADMIN, request).andExpect(status().isForbidden());
        }
        verifyNothingSaved();
    }

    @Test
    public void refusesOrSendsAwayEverybodyElse() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            send(STUDENT, request).andExpect(status().isForbidden());
        }
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            send(GUEST, request).andExpect(status().isFound());
        }
        for (final String url : List.of(URL, CALENDAR, MESSAGES)) {
            mvc.perform(STUDENT, get(url)).andExpect(status().isForbidden());
            mvc.perform(GUEST, get(url)).andExpect(status().isFound());
        }
        verifyNothingSaved();
    }

    private static List<MockHttpServletRequestBuilder> everyPost() {
        return List.of(
                post(CALENDAR).param("title", "x"),
                post(MESSAGES).param("code", "a").param("value", "x"));
    }

    private void verifyNothingSaved() {
        verify(portlets, never()).changeTranslations(any(), any());
        verify(calendar, never()).addLocalizedTitle(anyString(), any());
        verify(messages, never()).updateMessage(any());
        verify(messages, never()).createMessage(any(), any(), any());
    }

    private ResultActions send(String user, MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.performWithCsrf(user, request);
    }

    private Document show(String user, MockHttpServletRequestBuilder request) throws Exception {
        return content(mvc.perform(user, request));
    }

    private Document content(ResultActions result) throws Exception {
        return mvc.content(result.andExpect(status().isOk()).andReturn());
    }
}
