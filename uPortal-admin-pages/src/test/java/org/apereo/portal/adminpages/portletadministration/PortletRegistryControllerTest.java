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
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.LIBRARY;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.NEWS;
import static org.apereo.portal.adminpages.portletadministration.PortletAdministrationTestSupport.URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The list and the removal. {@link PortletListTest} has the filters. */
public class PortletRegistryControllerTest {

    private static final String DELETE = URL + "/portlet/delete?id=" + NEWS;

    private PortletAdministrationTestSupport portlets;

    @BeforeEach
    public void setUp() throws Exception {
        portlets = new PortletAdministrationTestSupport();
        doNothing().when(portlets.helper).removePortletRegistration(any(), any());
    }

    @Test
    public void showsTheListWithoutPortlets() throws Exception {
        final Document page = portlets.show(URL + "?q=x&page=7&size=3&sort=nothing&state=x");

        assertEquals("Portlet Registry", page.select("h3").text());
        assertEquals("x", page.select("#q").val());
        assertEquals("10", page.select("#size [selected]").val());
        assertEquals("No portlets found.", page.select("[role=status]").text());
    }

    @Test
    public void removesAPortletAfterAQuestion() throws Exception {
        final Document page = portlets.show(DELETE);
        assertEquals("Remove Portlet News <i>", page.select("h3").text());
        verify(portlets.helper, never()).removePortletRegistration(any(), any());

        portlets.mvc
                .performWithCsrf(ADMIN, post(DELETE).param("cancel", ""))
                .andExpect(redirectedUrl(URL));
        verify(portlets.helper, never()).removePortletRegistration(any(), any());

        portlets.mvc.performWithCsrf(ADMIN, post(DELETE)).andExpect(redirectedUrl(URL));
        verify(portlets.helper).removePortletRegistration(any(), any());
        assertEquals(
                "Portlet News <i> has been removed.",
                portlets.show(URL).select("[role=status]").first().text());
    }

    @Test
    public void removesOnlyInAStateThatTheUserMayManage() throws Exception {
        portlets.allow(LIBRARY, PortletLifecycleState.CREATED, PortletLifecycleState.APPROVED);
        refuse(ADMIN);
        portlets.allow(LIBRARY, PortletLifecycleState.PUBLISHED);
        portlets.setState(PortletLifecycleState.PUBLISHED, PortletLifecycleState.EXPIRED);
        refuse(ADMIN);
        verify(portlets.helper, never()).removePortletRegistration(any(), any());
    }

    private void refuse(String user) throws Exception {
        portlets.mvc.perform(user, get(DELETE)).andExpect(status().isForbidden());
        portlets.mvc.performWithCsrf(user, post(DELETE)).andExpect(status().isForbidden());
    }

    @Test
    public void refusesOtherUsersAndFormsWithoutTheToken() throws Exception {
        refuse(STUDENT);
        portlets.mvc.perform(STUDENT, get(URL)).andExpect(status().isForbidden());
        portlets.mvc.perform(ADMIN, post(DELETE)).andExpect(status().isForbidden());
        for (final MockHttpServletRequestBuilder request :
                new MockHttpServletRequestBuilder[] {get(URL), get(DELETE), post(DELETE)}) {
            portlets.mvc.performWithCsrf(GUEST, request).andExpect(status().isFound());
        }
        verify(portlets.helper, never()).removePortletRegistration(any(), any());
    }

    @Test
    public void findsNothingForAnIdThatDoesNotExist() throws Exception {
        portlets.mvc
                .performWithCsrf(ADMIN, post(URL + "/portlet/delete?id=13"))
                .andExpect(status().isNotFound());
    }
}
