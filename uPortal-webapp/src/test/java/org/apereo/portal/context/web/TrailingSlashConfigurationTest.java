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
package org.apereo.portal.context.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class TrailingSlashConfigurationTest {

    @Test
    public void hidesTheSlashOfAnApiAddress() throws Exception {
        assertEquals("/uPortal/api/groups", seen("/uPortal", "GET", "/groups/"));
        assertEquals("/uPortal/api/v5-0/people/me", seen("/uPortal", "GET", "/v5-0/people/me/"));
        assertEquals("/uPortal/api/layout", seen("/uPortal", "POST", "/layout/"));
        assertEquals("/uPortal/api/portlet-list/1", seen("/uPortal", "GET", "/portlet-list/1/"));
    }

    @Test
    public void leavesOtherAddressesAlone() throws Exception {
        assertEquals("/uPortal/api/groups", seen("/uPortal", "GET", "/groups"));
        assertEquals("/uPortal/api/portlet-list/", seen("/uPortal", "GET", "/portlet-list/"));
        assertEquals("/uPortal/api/portlet-list/", seen("/uPortal", "POST", "/portlet-list/"));
    }

    @Test
    public void worksForAPortalAtTheRoot() throws Exception {
        assertEquals("/api/groups", seen("", "GET", "/groups/"));
        assertEquals("/api/portlet-list/", seen("", "GET", "/portlet-list/"));
    }

    /** The address that the servlet sees. */
    private static String seen(String context, String method, String path) throws Exception {
        final MockHttpServletRequest request =
                new MockHttpServletRequest(method, context + "/api" + path);
        request.setContextPath(context);
        request.setServletPath("/api");
        request.setPathInfo(path);
        final MockFilterChain chain = new MockFilterChain();
        new TrailingSlashConfiguration()
                .apiTrailingSlashFilter()
                .doFilter(request, new MockHttpServletResponse(), chain);
        final HttpServletRequest seen = (HttpServletRequest) chain.getRequest();
        assertEquals(seen.getRequestURI(), context + "/api" + seen.getPathInfo());
        return seen.getRequestURI();
    }
}
