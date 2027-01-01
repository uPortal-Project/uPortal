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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class AdminPageAccessTest {

    private static final String PAGE = "demo-page";

    private final AdminPageRegistry registry = mock(AdminPageRegistry.class);
    private final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final IPerson person = mock(IPerson.class);
    private AdminPageAccess access;

    @BeforeEach
    public void setUp() {
        when(person.getEntityIdentifier()).thenReturn(new EntityIdentifier("amy", IPerson.class));
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("amy", IPerson.class)).thenReturn(principal);
        access = new AdminPageAccess(registry, definitions, authorizationService);
    }

    private IPortletDefinition publish(String id, String fname, String page) {
        final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        when(definitionId.getStringId()).thenReturn(id);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(definitionId);
        when(definitions.getPortletDefinitionByFname(fname)).thenReturn(definition);
        when(registry.getPage(definition)).thenReturn(page);
        return definition;
    }

    @Test
    public void checksTheVeryDefinitionThatTheUrlNames() {
        final IPortletDefinition mine = publish("1", "mine", PAGE);
        publish("2", "theirs", PAGE);
        when(principal.canRender("1")).thenReturn(true);

        assertSame(mine, access.findDefinition(PAGE, "mine", person));
        assertNull(access.findDefinition(PAGE, "theirs", person));
    }

    /** The registry can't be asked for these. */
    @Test
    public void findsNothingForAnInvalidFname() {
        when(definitions.getPortletDefinitionByFname(any()))
                .thenThrow(new IllegalArgumentException());

        for (final String fname : List.of("x.html", "a b", "")) {
            assertFalse(access.isPublishedAs(PAGE, fname));
            assertNull(access.findDefinition(PAGE, fname, person));
        }
    }

    @Test
    public void refusesADefinitionOfAnotherPortlet() {
        publish("1", "other-page", "other-page");
        publish("2", "portlet", null);
        when(principal.canRender("1")).thenReturn(true);
        when(principal.canRender("2")).thenReturn(true);

        assertNull(access.findDefinition(PAGE, "other-page", person));
        assertNull(access.findDefinition(PAGE, "portlet", person));
        assertNull(access.findDefinition(PAGE, "missing", person));
        assertFalse(access.isPublishedAs(PAGE, "other-page"));
        assertTrue(access.isPublishedAs("other-page", "other-page"));
    }
}
