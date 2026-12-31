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
package org.apereo.portal.security.provider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Which permission a portlet needs in its lifecycle state, also when it has none. */
public class AuthorizationImplLifecycleTest {

    private final List<String> asked = new ArrayList<>();
    private final AuthorizationImpl authorization =
            new AuthorizationImpl() {
                @Override
                public boolean doesPrincipalHavePermission(
                        IAuthorizationPrincipal principal,
                        String owner,
                        String activity,
                        String target) {
                    asked.add(activity);
                    return true;
                }
            };
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final IPortletDefinition portlet = mock(IPortletDefinition.class);

    @BeforeEach
    public void setUp() {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn("12");
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
        when(registry.getPortletDefinition("12")).thenReturn(portlet);
        authorization.setPortletDefinitionRegistry(registry);
    }

    @Test
    public void asksForThePermissionOfTheState() {
        final IPortletLifecycleEntry entry = mock(IPortletLifecycleEntry.class);
        when(entry.getLifecycleState()).thenReturn(PortletLifecycleState.EXPIRED);
        when(portlet.getLifecycle()).thenReturn(Collections.singletonList(entry));
        when(portlet.getLifecycleState()).thenReturn(PortletLifecycleState.EXPIRED);

        assertTrue(authorization.canPrincipalManage(principal, "12"));
        assertTrue(authorization.canPrincipalBrowse(principal, "12"));
        assertTrue(authorization.canPrincipalSubscribe(principal, "12"));
        assertEquals(
                List.of(
                        IPermission.PORTLET_MANAGER_EXPIRED_ACTIVITY,
                        IPermission.PORTLET_BROWSE_EXPIRED_ACTIVITY,
                        IPermission.PORTLET_SUBSCRIBER_EXPIRED_ACTIVITY),
                asked);
    }

    @Test
    public void aPortletWithoutALifecycleCanOnlyBeManaged() {
        when(portlet.getLifecycle()).thenReturn(Collections.emptyList());

        assertTrue(authorization.canPrincipalManage(principal, "12"));
        assertFalse(authorization.canPrincipalBrowse(principal, "12"));
        assertFalse(authorization.canPrincipalSubscribe(principal, "12"));
        assertFalse(authorization.canPrincipalRender(principal, "12"));
        assertEquals(List.of(IPermission.PORTLET_MANAGER_CREATED_ACTIVITY), asked);
    }
}
