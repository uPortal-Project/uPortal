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
package org.apereo.portal.adminpages.cachemanager;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.GUEST;
import static org.apereo.portal.adminpages.AdminPagesMvc.LOGIN_URL;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apereo.portal.adminpages.AdminPagesMvc;
import org.apereo.portal.utils.cache.CacheDetails;
import org.apereo.portal.utils.cache.CacheManagementHelper;
import org.apereo.portal.utils.cache.CacheManagementHelper.CacheStatistics;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public class CacheManagerControllerTest {

    private static final String URL = "/uPortal/admin/cache-manager";

    /** A name that needs escaping in HTML and in a URL. */
    private static final String CACHE = "org.example.Käse 表 😀 <b>&'x'";

    private static final String ENCODED =
            "org.example.K%C3%A4se%20%E8%A1%A8%20%F0%9F%98%80%20%3Cb%3E%26'x'";

    private CacheManagementHelper helper;
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        helper = mock(CacheManagementHelper.class);
        final CacheStatistics statistics = new CacheStatistics();
        statistics.hits = 3000;
        statistics.misses = 1000;
        statistics.size = 5000;
        statistics.maxSize = 100000;
        when(helper.getAllCacheStatistics()).thenReturn(Map.of(CACHE, statistics));
        when(helper.getCacheStatistics(CACHE))
                .thenReturn(new CacheDetails(11000, 12, 13, 14, 15, 16, 17, 18, "Best Effort"));
        mvc = new AdminPagesMvc("cache-manager").withBean(CacheManagementHelper.class, helper);
    }

    @Test
    public void listsTheCachesWithTheirUse() throws Exception {
        final Document page = show(get(URL));

        assertEquals(
                List.of(CACHE, "05% (5000 / 100000)", "75% (3000 hits, 1000 misses)", "Flush"),
                page.select("tbody td").eachText());
        assertEquals(
                List.of(URL + "/statistics?cache=" + ENCODED, URL + "/empty?cache=" + ENCODED),
                page.select("tbody a").eachAttr("href"));
        assertEquals(URL + "/empty-all", link(page, "Empty All Caches"));
        // A link never empties a cache
        verify(helper, never()).clearCache(anyString());
        verify(helper, never()).clearAllCaches();
    }

    @Test
    public void rendersInTheUsersLanguage() throws Exception {
        mvc.locale(Locale.FRENCH);

        assertEquals("(3000 succès, 1000 échecs)", show(get(URL)).select("small").last().text());
    }

    @Test
    public void showsTheStatisticsOfOneCache() throws Exception {
        final Document page = show(get(URL + "/statistics").param("cache", CACHE));

        assertEquals(CACHE, page.select("h4").text());
        assertEquals(
                List.of("11000", "12", "13", "14", "15", "16", "17", "18", "Best Effort"),
                page.select("tbody td:nth-child(2)").eachText());
        assertEquals(URL + "/empty?cache=" + ENCODED, link(page, "Empty Cache"));
        assertEquals(URL, link(page, "Cancel"));
    }

    @Test
    public void asksAndThenEmptiesOneCache() throws Exception {
        final Document question = show(get(URL + "/empty").param("cache", CACHE));

        assertEquals(
                "Are you sure you want to remove all elements from " + CACHE + "?",
                question.select("p").last().text());
        assertForm(question, URL + "/empty");
        assertEquals(CACHE, question.select("input[name=cache]").val());
        assertEquals(URL + "/statistics?cache=" + ENCODED, link(question, "Cancel"));
        verify(helper, never()).clearCache(anyString());

        mvc.performWithCsrf(ADMIN, post(URL + "/empty").param("cache", CACHE))
                .andExpect(redirectedUrl(URL));

        verify(helper).clearCache(CACHE);
        verify(helper, never()).clearAllCaches();
        assertEquals(CACHE + " was emptied.", show(get(URL)).select("[role=status]").text());
    }

    @Test
    public void asksAndThenEmptiesAllCaches() throws Exception {
        final Document question = show(get(URL + "/empty-all"));

        assertForm(question, URL + "/empty-all");
        assertEquals(URL, link(question, "Cancel"));
        verify(helper, never()).clearAllCaches();

        mvc.performWithCsrf(ADMIN, post(URL + "/empty-all")).andExpect(redirectedUrl(URL));

        verify(helper).clearAllCaches();
        assertEquals("All caches were emptied.", show(get(URL)).select("[role=status]").text());
    }

    @Test
    public void answers404ForAnUnknownCache() throws Exception {
        for (final String path : List.of("/statistics", "/empty")) {
            mvc.perform(ADMIN, get(URL + path).param("cache", "unknown"))
                    .andExpect(status().isNotFound());
        }
        mvc.performWithCsrf(ADMIN, post(URL + "/empty").param("cache", "unknown"))
                .andExpect(status().isNotFound());

        verify(helper, never()).clearCache(anyString());
    }

    @Test
    public void refusesAPostWithoutTheCsrfToken() throws Exception {
        for (final MockHttpServletRequestBuilder request : posts()) {
            mvc.perform(ADMIN, request).andExpect(status().isForbidden());
        }

        assertNothingEmptied();
    }

    @Test
    public void refusesAUserWithoutThePortletsPermission() throws Exception {
        for (final MockHttpServletRequestBuilder request : gets()) {
            mvc.perform(STUDENT, request).andExpect(status().isForbidden());
        }
        for (final MockHttpServletRequestBuilder request : posts()) {
            mvc.performWithCsrf(STUDENT, request).andExpect(status().isForbidden());
        }

        assertNothingEmptied();
    }

    @Test
    public void sendsAGuestToSignIn() throws Exception {
        for (final String path : List.of("", "/empty-all")) {
            mvc.perform(GUEST, get(URL + path)).andExpect(redirectedUrl(LOGIN_URL + URL + path));
        }
        for (final MockHttpServletRequestBuilder request : gets()) {
            mvc.perform(GUEST, request).andExpect(status().is3xxRedirection());
        }
        for (final MockHttpServletRequestBuilder request : posts()) {
            mvc.performWithCsrf(GUEST, request).andExpect(status().is3xxRedirection());
        }

        assertNothingEmptied();
    }

    private static List<MockHttpServletRequestBuilder> gets() {
        return List.of(
                get(URL),
                get(URL + "/statistics").param("cache", CACHE),
                get(URL + "/empty").param("cache", CACHE),
                get(URL + "/empty-all"));
    }

    private static List<MockHttpServletRequestBuilder> posts() {
        return List.of(post(URL + "/empty").param("cache", CACHE), post(URL + "/empty-all"));
    }

    private void assertNothingEmptied() {
        verify(helper, never()).clearCache(anyString());
        verify(helper, never()).clearAllCaches();
    }

    private Document show(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.content(
                mvc.perform(ADMIN, request)
                        .andExpect(status().isOk())
                        .andExpect(forwardedUrl(mvc.portalPage()))
                        .andReturn());
    }

    private void assertForm(Document page, String action) {
        final Element form = page.selectFirst("form");
        assertEquals(action, form.attr("action"));
        assertEquals("post", form.attr("method"));
        assertEquals(mvc.csrfToken(), form.select("input[name=_csrf]").val());
    }

    private static String link(Document page, String text) {
        for (final Element link : page.select("a")) {
            if (link.text().equals(text)) {
                return link.attr("href");
            }
        }
        throw new AssertionError("No link " + text + " in " + page);
    }
}
