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
package org.apereo.portal.portlets.portletadmin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.lang3.time.FastDateFormat;
import org.apache.pluto.container.driver.PortalDriverContainerServices;
import org.apache.pluto.container.driver.PortletRegistryService;
import org.apache.pluto.container.om.portlet.PortletApplicationDefinition;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Unit test for PortletAdministrationHelper. */
public class PortletAdministrationHelperTest {

    @Test
    public void testIsInMaintenanceRange() {
        PortletAdministrationHelper helper = new PortletAdministrationHelper();
        FastDateFormat edf = FastDateFormat.getInstance("M/d/yyyy HH:mmZ");
        try {
            Date now = edf.parse("1/15/2022 10:30+0000");
            Date nullDate = null;
            Date beforeNow = edf.parse("1/15/2022 10:00+0000");
            Date afterNow = edf.parse("1/15/2022 11:00+0000");
            assertFalse(helper.isInMaintenanceRange(nullDate, nullDate, now));
            assertFalse(helper.isInMaintenanceRange(nullDate, beforeNow, now));
            assertFalse(helper.isInMaintenanceRange(afterNow, nullDate, now));
            assertTrue(helper.isInMaintenanceRange(beforeNow, nullDate, now));
            assertTrue(helper.isInMaintenanceRange(nullDate, afterNow, now));
        } catch (ParseException e) {
            fail("ParseException");
        }
    }

    /**
     * The container gives every request the same list, so sorting it in place made another request
     * that sorted or read it at that time fail.
     */
    @Test
    public void sortsPortletsWithoutChangingTheContainersList() throws Exception {
        final PortletDefinition news = portlet("news");
        final PortletDefinition calendar = portlet("Calendar");
        final List<PortletDefinition> containersList = new ArrayList<>(List.of(news, calendar));
        final PortletApplicationDefinition mail =
                application("/mail", new ArrayList<>(List.of(portlet("mail"))));
        final PortletApplicationDefinition events = application("/Events", containersList);
        final PortletRegistryService registry = mock(PortletRegistryService.class);
        when(registry.getRegisteredPortletApplicationNames())
                .thenReturn(List.of("/mail", "/Events").iterator());
        when(registry.getPortletApplication("/mail")).thenReturn(mail);
        when(registry.getPortletApplication("/Events")).thenReturn(events);
        final PortalDriverContainerServices container = mock(PortalDriverContainerServices.class);
        when(container.getPortletRegistryService()).thenReturn(registry);
        final PortletAdministrationHelper helper = new PortletAdministrationHelper();
        ReflectionTestUtils.setField(helper, "portalDriverContainerServices", container);

        final List<PortletAdministrationHelper.PortletApplication> applications =
                helper.getPortletApplications();

        assertEquals(
                List.of("/Events", "/mail"),
                applications.stream()
                        .map(PortletAdministrationHelper.PortletApplication::getName)
                        .collect(Collectors.toList()));
        assertEquals(List.of(calendar, news), applications.get(0).getPortlets());
        assertEquals("the container's list", List.of(news, calendar), containersList);
    }

    private static PortletApplicationDefinition application(
            String name, List<PortletDefinition> portlets) {
        final PortletApplicationDefinition application = mock(PortletApplicationDefinition.class);
        when(application.getName()).thenReturn(name);
        doReturn(portlets).when(application).getPortlets();
        return application;
    }

    private static PortletDefinition portlet(String name) {
        final PortletDefinition portlet = mock(PortletDefinition.class);
        when(portlet.getPortletName()).thenReturn(name);
        return portlet;
    }
}
