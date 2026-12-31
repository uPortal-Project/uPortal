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
package org.apereo.portal.adminpages.tenantmanager;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.tenants.ITenantManagementAction;
import org.apereo.portal.tenants.ITenantOperationsListener;
import org.apereo.portal.tenants.TenantOperationResponse;
import org.apereo.portal.tenants.TenantOperationResponse.Result;
import org.apereo.portal.tenants.TenantService;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public class TenantManagerControllerTest {

    private static final String URL = "/uPortal/admin/tenant-manager";
    private static final String PHYSICS = URL + "/tenant/physics";
    private static final String RESEND = PHYSICS + "/action/resend";
    private static final String ANY_TEXT = "\u00c9cole \u65e5\u672c \ud83d\ude00 <b>";

    private final TenantService service = mock(TenantService.class);
    private final ITenant tenant = mock(ITenant.class);
    private final ITenantManagementAction action = mock(ITenantManagementAction.class);
    private final ITenantOperationsListener listener = mock(ITenantOperationsListener.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        when(tenant.getName()).thenReturn("Physics & Co");
        when(tenant.getFname()).thenReturn("physics");
        when(tenant.getAttribute("adminContactUsername")).thenReturn("<i>amy");
        when(tenant.getAttribute("adminContactEmail")).thenReturn("a?b=c@example.org");
        when(tenant.getAttributesMap()).thenReturn(Map.of("tenantOrg", ANY_TEXT));
        when(service.getTenantsList()).thenReturn(List.of(tenant));
        when(service.getTenantByFName(anyString())).thenThrow(new IllegalArgumentException());
        doReturn(tenant).when(service).getTenantByFName("physics");

        when(listener.getFname()).thenReturn("reset-password");
        when(listener.getName()).thenReturn("Reset the password");
        when(service.getOptionalOperationsListeners()).thenReturn(List.of(listener));
        when(action.getFname()).thenReturn("resend");
        when(action.getMessageCode()).thenReturn("resend.admin.email");
        when(action.invoke(tenant)).thenReturn(response(Result.FAIL, "No mail server"));
        when(service.getAllAvailableActions()).thenReturn(Set.of(action));

        doCallRealMethod().when(service).validateName(any());
        doCallRealMethod().when(service).validateFname(any());
        doThrow(new IllegalArgumentException()).when(service).validateAttribute("tenantOrg", null);

        final Map<String, String> labels = new LinkedHashMap<>();
        labels.put("adminContactUsername", "tenant.manager.adminContactUsername");
        labels.put("tenantOrg", "tenant.manager.tenantOrgValue");
        mvc =
                new AdminPagesMvc("tenant-manager")
                        .withBean(TenantService.class, service)
                        .withBean("tenantManagerAttributes", Map.class, labels);
    }

    private TenantOperationResponse response(Result result, String message) {
        final TenantOperationResponse response = new TenantOperationResponse(listener, result);
        response.addMessage(message);
        return response;
    }

    @Test
    public void listsTheTenants() throws Exception {
        final Document page = show(get(URL));

        assertEquals(
                List.of("Physics & Co", "<i>amy", "Remove"), page.select("tbody a").eachText());
        assertEquals(PHYSICS, page.select("tbody a").get(0).attr("href"));
        assertEquals("mailto:a%3Fb%3Dc@example.org", page.select("tbody a").get(1).attr("href"));
        assertEquals(PHYSICS + "/remove", page.select("tbody a").get(2).attr("href"));
        // Removing takes a question first
        assertTrue(page.select("form").isEmpty());
    }

    @Test
    public void saysThatThereIsNoTenant() throws Exception {
        when(service.getTenantsList()).thenReturn(List.of());

        final Document page = show(get(URL));
        assertTrue(page.text().contains("No tenants configured."), page.text());
        assertTrue(page.select("table").isEmpty());
    }

    @Test
    public void showsThePageInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals("Ajouter un tenant", show(get(URL)).selectFirst("a.btn-solid").text());
    }

    @Test
    public void addsATenantAndReportsEachStep() throws Exception {
        final Document form = show(get(URL + "/add"));
        assertEquals(URL + "/add", form.select("form").attr("action"));
        assertEquals(mvc.csrfToken(), form.select("form input[name=_csrf]").val());
        assertEquals("reset-password", form.select("input[type=checkbox][checked]").val());

        doAnswer(
                        call -> {
                            call.<List<TenantOperationResponse>>getArgument(4)
                                    .add(
                                            response(
                                                    Result.SUCCESS,
                                                    "Imported:\n<ul><li><span>user</span> a.xml</li>"
                                                            + "<li>b.xml</li></ul>"));
                            return tenant;
                        })
                .when(service)
                .createTenant(any(), any(), any(), any(), any());
        send(add("Universit\u00e9 Laval", "").param("optionalListener", "reset-password"))
                .andExpect(redirectedUrl(URL + "/report"));

        verify(service)
                .createTenant(
                        eq("Universit\u00e9 Laval"),
                        eq("universite_laval"),
                        eq(Map.of("tenantOrg", ANY_TEXT)),
                        eq(Set.of()),
                        any());
        final Document report = show(get(URL + "/report"));
        assertEquals("Report: Add a Tenant", report.select("h3").text());
        assertEquals("SUCCESS Reset the password", report.select("h4").text());
        assertEquals("Imported:", report.select("section p").text());
        assertEquals(List.of("user a.xml", "b.xml"), report.select("li").eachText());
        assertEquals("/uPortal/p/cache-manager", report.select("p a").get(0).attr("href"));
        // Once only
        mvc.perform(ADMIN, get(URL + "/report")).andExpect(redirectedUrl(URL));
    }

    @Test
    public void leavesOutTheSpacesAroundAName() throws Exception {
        send(add("  New Name ", "")).andExpect(redirectedUrl(URL + "/report"));

        verify(service).createTenant(eq("New Name"), eq("new_name"), any(), any(), any());
    }

    @Test
    public void skipsTheOptionalStepsThatAreNotChosen() throws Exception {
        send(add("\u5317\u6d77\u9053\u5927\u5b66", "hokkaido_u"))
                .andExpect(redirectedUrl(URL + "/report"));

        verify(service)
                .createTenant(
                        eq("\u5317\u6d77\u9053\u5927\u5b66"),
                        eq("hokkaido_u"),
                        any(),
                        eq(Set.of("reset-password")),
                        any());
    }

    @Test
    public void asksAgainForWhatIsWrongAndKeepsTheRest() throws Exception {
        final Document page =
                content(
                        send(
                                post(URL + "/add")
                                        .param("name", "a<b")
                                        .param("adminContactUsername", ANY_TEXT)));

        assertEquals(
                List.of("name", "fname", "tenantOrg"),
                page.select("[aria-invalid=true]").eachAttr("id"));
        assertEquals("a<b", page.select("#name").val());
        assertEquals(ANY_TEXT, page.select("#adminContactUsername").val());
        assertTrue(page.select("input[type=checkbox][checked]").isEmpty());
        verifyNothingChanged();
    }

    /** The import of the template data would overwrite the data of the other tenant. */
    @Test
    public void refusesTheNameOrFnameOfAnotherTenant() throws Exception {
        when(service.nameExists("Physics")).thenReturn(true);
        when(service.fnameExists("physics")).thenReturn(true);

        final Document page = content(send(add("Physics", "")));

        assertEquals(
                "Another tenant has this name. Enter a different one.",
                page.select("#name-help").text());
        assertEquals(
                "Another tenant has this fname. Enter a different one.",
                page.select("#fname-help").text());
        verifyNothingChanged();
    }

    @Test
    public void changesTheAttributesAfterAQuestion() throws Exception {
        final Document form = show(get(PHYSICS));
        assertEquals("Tenant Details: Physics & Co", form.select("h3").text());
        assertEquals(ANY_TEXT, form.select("#tenantOrg").val());
        assertEquals(RESEND, form.select("form a").get(0).attr("href"));

        final Document question =
                content(
                        send(
                                post(PHYSICS)
                                        .param("tenantOrg", ANY_TEXT)
                                        .param("adminContactUsername", " ")));
        assertTrue(
                question.text().contains("Do you want to update tenant Physics & Co?"),
                question.text());
        assertEquals(PHYSICS + "/update", question.select("form").attr("action"));
        assertEquals(mvc.csrfToken(), question.select("form input[name=_csrf]").val());
        assertEquals(ANY_TEXT, question.select("form input[name=tenantOrg]").val());
        assertTrue(question.select("form input[name=adminContactUsername]").isEmpty());
        assertEquals(PHYSICS, question.select("form a").attr("href"));
        verifyNothingChanged();

        send(post(PHYSICS + "/update").param("tenantOrg", ANY_TEXT))
                .andExpect(redirectedUrl(URL + "/report"));

        verify(service).updateTenant(eq(tenant), eq(Map.of("tenantOrg", ANY_TEXT)), any());
        final Document report = show(get(URL + "/report"));
        assertEquals("Report: Update Attributes", report.select("h3").text());
        // The groups were imported again
        assertEquals("/uPortal/p/cache-manager", report.select("p a").get(0).attr("href"));
    }

    @Test
    public void refusesAnUpdateWithoutARequiredAttribute() throws Exception {
        for (final String url : List.of(PHYSICS, PHYSICS + "/update")) {
            final Document page = content(send(post(url).param("tenantOrg", "")));

            assertEquals("tenantOrg", page.select("[aria-invalid=true]").attr("id"));
            assertEquals(PHYSICS, page.select("form").attr("action"));
        }
        verifyNothingChanged();
    }

    @Test
    public void removesATenantAfterAQuestion() throws Exception {
        final Document question = show(get(PHYSICS + "/remove"));
        assertEquals(
                "Are you sure you want to delete tenant Physics & Co and all its data?",
                question.select("form p").text());
        verifyNothingChanged();

        send(post(PHYSICS + "/remove")).andExpect(redirectedUrl(URL + "/report"));

        verify(service).deleteTenantByFName(eq("physics"), any());
    }

    /** A mail that couldn't be sent doesn't change that groups were imported */
    @Test
    public void saysToWaitUnlessAStepAborts() throws Exception {
        for (final Result result : List.of(Result.SUCCESS, Result.FAIL, Result.ABORT)) {
            doAnswer(
                            call -> {
                                final List<TenantOperationResponse> steps = call.getArgument(4);
                                steps.add(response(Result.SUCCESS, "Imported"));
                                steps.add(response(result, "Mail"));
                                return tenant;
                            })
                    .when(service)
                    .createTenant(any(), any(), any(), any(), any());

            send(add("New Name", "")).andExpect(redirectedUrl(URL + "/report"));

            assertEquals(
                    result != Result.ABORT,
                    show(get(URL + "/report")).text().contains("Wait five minutes"),
                    result.name());
        }
    }

    @Test
    public void reportsAStepThatAbortsTheRemoval() throws Exception {
        doAnswer(
                        call -> {
                            call.<List<TenantOperationResponse>>getArgument(1)
                                    .add(response(Result.ABORT, "Still in use"));
                            throw new RuntimeException("aborted");
                        })
                .when(service)
                .deleteTenantByFName(any(), any());

        send(post(PHYSICS + "/remove")).andExpect(redirectedUrl(URL + "/report"));

        final Document report = show(get(URL + "/report"));
        assertEquals("ABORT Reset the password", report.select("h4").text());
        assertEquals("Still in use", report.select("section p").text());
        // Nothing was imported
        assertEquals(1, report.select("p a").size());
    }

    @Test
    public void invokesAnActionAfterAQuestion() throws Exception {
        assertEquals("Re-send Admin Email", show(get(RESEND)).select("form button").text());
        verifyNothingChanged();

        send(post(RESEND)).andExpect(redirectedUrl(URL + "/report"));

        verify(action).invoke(tenant);
        final Document report = show(get(URL + "/report"));
        assertEquals("Report: Re-send Admin Email", report.select("h3").text());
        assertEquals("FAIL Reset the password", report.select("h4").text());
    }

    @Test
    public void answers404ForAnUnknownTenantOrAction() throws Exception {
        for (final String url :
                List.of(
                        URL + "/tenant/missing",
                        URL + "/tenant/missing/remove",
                        URL + "/tenant/missing/action/resend",
                        PHYSICS + "/action/missing")) {
            mvc.perform(ADMIN, get(url)).andExpect(status().isNotFound());
            send(post(url).param("tenantOrg", "x")).andExpect(status().isNotFound());
        }
        send(post(URL + "/tenant/missing/update").param("tenantOrg", "x"))
                .andExpect(status().isNotFound());
        verifyNothingChanged();
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            mvc.perform(ADMIN, request).andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            mvc.performWithCsrf(STUDENT, request).andExpect(status().isForbidden());
        }
        for (final String url : everyGet()) {
            mvc.perform(STUDENT, get(url)).andExpect(status().isForbidden());
        }
        verifyNothingChanged();
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        for (final MockHttpServletRequestBuilder request : everyPost()) {
            mvc.performWithCsrf(GUEST, request).andExpect(status().isFound());
        }
        for (final String url : everyGet()) {
            mvc.perform(GUEST, get(url)).andExpect(redirectedUrl(LOGIN_URL + url));
        }
        verifyNothingChanged();
    }

    private static List<String> everyGet() {
        return List.of(URL, URL + "/add", PHYSICS, PHYSICS + "/remove", RESEND, URL + "/report");
    }

    private static List<MockHttpServletRequestBuilder> everyPost() {
        return List.of(
                add("Some Name", ""),
                post(PHYSICS).param("tenantOrg", "x"),
                post(PHYSICS + "/update").param("tenantOrg", "x"),
                post(PHYSICS + "/remove"),
                post(RESEND));
    }

    private static MockHttpServletRequestBuilder add(String name, String fname) {
        return post(URL + "/add")
                .param("name", name)
                .param("fname", fname)
                .param("tenantOrg", ANY_TEXT);
    }

    private void verifyNothingChanged() {
        verify(service, never()).createTenant(any(), any(), any(), any(), any());
        verify(service, never()).updateTenant(any(), any(), any());
        verify(service, never()).deleteTenantByFName(any(), any());
        verify(action, never()).invoke(any());
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.performWithCsrf(ADMIN, request);
    }

    private Document show(MockHttpServletRequestBuilder request) throws Exception {
        return content(mvc.perform(ADMIN, request));
    }

    private Document content(ResultActions result) throws Exception {
        return mvc.content(result.andExpect(status().isOk()).andReturn());
    }
}
