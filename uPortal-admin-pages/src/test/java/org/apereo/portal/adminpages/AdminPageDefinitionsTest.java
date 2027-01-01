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
package org.apereo.portal.adminpages;

import static org.apereo.portal.adminpages.AdminPagesMvc.ADMIN;
import static org.apereo.portal.adminpages.AdminPagesMvc.STUDENT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;
import javax.portlet.PortletPreferences;
import org.apereo.portal.portlet.container.services.PortletPreferencesFactory;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.web.skin.ResourcesAggregationHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * A page that a site has published as two portlet definitions. The student may see only one of
 * them.
 */
public class AdminPageDefinitionsTest {

    private static final String PAGE = "toggle-resources-aggregation";
    private static final String ADMINS = "/uPortal/admin/" + PAGE;
    private static final String STUDENTS = "/uPortal/admin/student-copy";

    private final ResourcesAggregationHelper helper = mock(ResourcesAggregationHelper.class);
    private AdminPagesMvc mvc;

    @BeforeEach
    public void setUp() throws Exception {
        mvc =
                new AdminPagesMvc(PAGE)
                        .withBean(ResourcesAggregationHelper.class, helper)
                        .publish("student-copy", PAGE, mock(PortletPreferences.class), STUDENT)
                        .publish("bookmarks", null, mock(PortletPreferences.class), STUDENT);
    }

    @Test
    public void staysOnTheDefinitionThatTheUrlNames() throws Exception {
        assertEquals(
                STUDENTS,
                mvc.content(
                                mvc.perform(STUDENT, get(STUDENTS))
                                        .andExpect(status().isOk())
                                        .andExpect(forwardedUrl("/p/student-copy/max/render.uP"))
                                        .andReturn(),
                                "student-copy")
                        .select("form")
                        .attr("action"));
        mvc.performWithCsrf(STUDENT, post(STUDENTS).param("enabled", "true"))
                .andExpect(redirectedUrl(STUDENTS));

        verify(helper).setAggregationEnabled(true);
    }

    @Test
    public void refusesTheOtherDefinition() throws Exception {
        mvc.perform(STUDENT, get(ADMINS)).andExpect(status().isForbidden());
        mvc.performWithCsrf(STUDENT, post(ADMINS).param("enabled", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(ADMIN, get(STUDENTS)).andExpect(status().isForbidden());

        verifyNoInteractions(helper);
    }

    @Test
    public void findsNoPageForOtherPortlets() throws Exception {
        for (final String fname : new String[] {"bookmarks", "missing"}) {
            mvc.perform(STUDENT, get("/uPortal/admin/" + fname)).andExpect(status().isNotFound());
            mvc.performWithCsrf(STUDENT, post("/uPortal/admin/" + fname).param("enabled", "true"))
                    .andExpect(status().isNotFound());
        }
        verifyNoInteractions(helper);
    }

    @Test
    public void givesAControllerThePreferencesOfTheDefinition() throws Exception {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(id);
        final PortletPreferences preferences = mock(PortletPreferences.class);
        final PortletPreferencesFactory factory = mock(PortletPreferencesFactory.class);
        when(factory.createDefinitionPreferences(id, true)).thenReturn(preferences);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(
                AdminPageFrame.ATTRIBUTE,
                new AdminPageFrame(definition, mock(IPerson.class), "x.css", Locale.ENGLISH));

        assertSame(
                preferences,
                new AdminPageArgumentResolver(factory)
                        .resolveArgument(
                                new MethodParameter(
                                        getClass()
                                                .getDeclaredMethod(
                                                        "show", PortletPreferences.class),
                                        0),
                                null,
                                new ServletWebRequest(request),
                                null));
    }

    @SuppressWarnings("unused")
    private void show(PortletPreferences preferences) {}
}
