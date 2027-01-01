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
package org.apereo.portal.org.apereo.portal.security.remoting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.security.remoting.PermissionsListController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

public class PermissionsListControllerTest {
    @InjectMocks private PermissionsListController permissionsListController;

    @Mock private MockHttpServletRequest req;

    @Mock private MockHttpServletResponse res;

    @Mock private IPersonManager personManager;

    @Mock private IAuthorizationService authorizationService;

    @Mock private IPortletDefinitionRegistry portletDefinitionRegistry;

    @BeforeEach
    public void setup() {
        permissionsListController = new PermissionsListController();
        MockitoAnnotations.initMocks(this);
        req = new MockHttpServletRequest();
        res = new MockHttpServletResponse();
    }

    @Test
    public void testGetAssignments() throws Exception {
        IPerson person = new PersonImpl();
        person.setUserName("jdoe");
        person.setFullName("john doe");

        Mockito.when(personManager.getPerson(req)).thenReturn(person);
        ModelAndView modelAndView =
                permissionsListController.getAssignments(
                        "owner", "principal", "activity", "target", req, res);

        assertNull(modelAndView);
    }

    /** An authorized caller who asks about a principal the store can't read gets 404, not 500. */
    @Test
    public void testAnUnreadablePrincipalIsNotFound() throws Exception {
        final IPerson person = Mockito.mock(IPerson.class);
        final ISecurityContext securityContext = Mockito.mock(ISecurityContext.class);
        Mockito.when(securityContext.isAuthenticated()).thenReturn(true);
        Mockito.when(person.getSecurityContext()).thenReturn(securityContext);
        Mockito.when(person.getAttribute(IPerson.USERNAME)).thenReturn("admin");
        Mockito.when(personManager.getPerson(req)).thenReturn(person);

        final IAuthorizationPrincipal principal = Mockito.mock(IAuthorizationPrincipal.class);
        Mockito.when(authorizationService.newPrincipal("admin", IPerson.class))
                .thenReturn(principal);
        final IPortletDefinition portlet = Mockito.mock(IPortletDefinition.class);
        final IPortletDefinitionId id = Mockito.mock(IPortletDefinitionId.class);
        Mockito.when(id.getStringId()).thenReturn("42");
        Mockito.when(portlet.getPortletDefinitionId()).thenReturn(id);
        Mockito.when(portletDefinitionRegistry.getPortletDefinitionByFname("permissionsmanager"))
                .thenReturn(portlet);
        Mockito.when(authorizationService.canPrincipalSubscribe(principal, "42")).thenReturn(true);

        final ModelAndView modelAndView =
                permissionsListController.getAssignments(null, "e2e-no-such", null, null, req, res);

        assertNull(modelAndView);
        assertEquals(404, res.getStatus());
    }
}
