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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.PersonService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class PortletMaintenanceSchedulerTest {

    private static PortletDefinitionImpl portlet(String name) {
        final PortletDefinitionImpl portlet =
                new PortletDefinitionImpl(
                        new PortletTypeImpl("Portlet", "portlet.cpd.xml"),
                        name,
                        name,
                        name,
                        "/" + name,
                        name,
                        false);
        portlet.addParameter(PortletLifecycleState.MAINTENANCE_STOP_DATE, "1/2/2001");
        portlet.addParameter(PortletLifecycleState.MAINTENANCE_STOP_TIME, "00:00");
        return portlet;
    }

    @Test
    public void goesOnAfterAPortletWithoutALifecycle() {
        final IPerson person = mock(IPerson.class);
        when(person.getID()).thenReturn(7);
        final PortletDefinitionImpl unfinished = portlet("unfinished");
        final PortletDefinitionImpl news = portlet("news");
        news.updateLifecycleState(
                PortletLifecycleState.PUBLISHED,
                person,
                new Date(System.currentTimeMillis() - 60_000));
        final IPortletDefinitionDao portlets = mock(IPortletDefinitionDao.class);
        when(portlets.getPortletDefinitions()).thenReturn(List.of(unfinished, news));
        final IUserIdentityStore users = mock(IUserIdentityStore.class);
        when(users.getPortalUserName(7)).thenReturn("admin");
        final PersonService people = mock(PersonService.class);
        when(people.getPerson("admin")).thenReturn(person);
        final PortletMaintenanceScheduler scheduler = new PortletMaintenanceScheduler();
        ReflectionTestUtils.setField(scheduler, "portletDefinitionDao", portlets);
        ReflectionTestUtils.setField(scheduler, "userIdentityStore", users);
        ReflectionTestUtils.setField(scheduler, "personService", people);

        scheduler.updateLifecycleStatus();

        assertNull(unfinished.getLifecycleState());
        assertEquals(
                PortletLifecycleState.MAINTENANCE,
                news.getLifecycle().get(news.getLifecycle().size() - 1).getLifecycleState());
    }
}
