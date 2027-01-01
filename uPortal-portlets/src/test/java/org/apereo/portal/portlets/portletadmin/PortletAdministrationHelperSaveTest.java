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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.io.xml.portlet.IPortletPublishingService;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.apereo.portal.portlets.Attribute;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IUpdatingPermissionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** What {@link PortletAdministrationHelper#savePortletRegistration} does to the definition. */
public class PortletAdministrationHelperSaveTest {

    private final PortletAdministrationHelper helper = new PortletAdministrationHelper();
    private final IPerson admin = mock(IPerson.class);
    private PortletDefinitionImpl definition;

    @BeforeEach
    public void setUp() {
        final IPortletType type = new PortletTypeImpl("Portlet", "portlet.cpd.xml");
        definition =
                new PortletDefinitionImpl(type, "news", "News", "News", "/news", "news", false) {
                    @Override
                    public IPortletDefinitionId getPortletDefinitionId() {
                        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
                        when(id.getStringId()).thenReturn("12");
                        return id;
                    }
                };
        when(admin.getEntityIdentifier()).thenReturn(new EntityIdentifier("admin", IPerson.class));

        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.hasPermission(
                        eq(IPermission.PORTAL_PUBLISH),
                        anyString(),
                        eq(IPermission.ALL_PORTLETS_TARGET)))
                .thenReturn(true);
        final IPermissionManager permissions = mock(IPermissionManager.class);
        when(permissions.getAuthorizedPrincipals(anyString(), anyString()))
                .thenReturn(new IAuthorizationPrincipal[0]);
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("admin", IPerson.class)).thenReturn(principal);
        when(authorizationService.newPermissionManager(anyString())).thenReturn(permissions);
        final IUpdatingPermissionManager stored = mock(IUpdatingPermissionManager.class);
        when(stored.getPermissions(anyString(), anyString())).thenReturn(new IPermission[0]);
        when(authorizationService.newUpdatingPermissionManager(anyString())).thenReturn(stored);

        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getPortletDefinition("12")).thenReturn(definition);
        final IPortletCategoryRegistry categories = mock(IPortletCategoryRegistry.class);
        when(categories.getParentCategories(any(PortletDefinitionImpl.class)))
                .thenReturn(Collections.emptySet());
        final IPortletTypeRegistry types = mock(IPortletTypeRegistry.class);
        when(types.getPortletType(type.getId())).thenReturn(type);

        ReflectionTestUtils.setField(helper, "authorizationService", authorizationService);
        ReflectionTestUtils.setField(helper, "portletDefinitionRegistry", definitions);
        ReflectionTestUtils.setField(helper, "portletCategoryRegistry", categories);
        ReflectionTestUtils.setField(helper, "portletTypeRegistry", types);
        ReflectionTestUtils.setField(
                helper, "portletPublishingService", mock(IPortletPublishingService.class));
        setState(PortletLifecycleState.PUBLISHED);
    }

    private void setState(PortletLifecycleState state) {
        definition.clearLifecycle();
        definition.updateLifecycleState(
                state, admin, new Date(System.currentTimeMillis() - 60_000));
    }

    /** The state that the save gave the portlet. It counts from the next millisecond on. */
    private PortletLifecycleState lastState() {
        final List<IPortletLifecycleEntry> entries = definition.getLifecycle();
        return entries.get(entries.size() - 1).getLifecycleState();
    }

    private PortletDefinitionForm form() {
        final PortletDefinitionForm form = new PortletDefinitionForm(definition);
        form.setLifecycleState(PortletLifecycleState.PUBLISHED);
        return form;
    }

    @Test
    public void removesAParameterThatWasCleared() {
        definition.addParameter("iconUrl", "/icon.png");
        definition.addParameter("quicklink", "3");
        final PortletDefinitionForm form = form();
        form.getParameters().put("iconUrl", new Attribute(""));

        helper.savePortletRegistration(admin, form);

        assertNull(definition.getParameter("iconUrl"));
        assertEquals("3", definition.getParameter("quicklink").getValue());
    }

    private PortletLifecycleState saveMaintenance(String stopDate, String restartDate) {
        setState(PortletLifecycleState.CREATED);
        final PortletDefinitionForm form = form();
        form.setLifecycleState(PortletLifecycleState.MAINTENANCE);
        form.setStopImmediately(stopDate == null);
        form.setStopDate(stopDate);
        form.setStopTime("00:00");
        form.setRestartManually(restartDate == null);
        form.setRestartDate(restartDate);
        form.setRestartTime("00:00");
        helper.savePortletRegistration(admin, form);
        return lastState();
    }

    @Test
    public void publishesAPortletUntilItsMaintenanceStarts() {
        assertEquals(PortletLifecycleState.PUBLISHED, saveMaintenance("1/2/2199", null));
        assertEquals(PortletLifecycleState.PUBLISHED, saveMaintenance("1/2/2199", "1/3/2199"));
        assertEquals(PortletLifecycleState.MAINTENANCE, saveMaintenance(null, "1/3/2199"));
        assertEquals(PortletLifecycleState.MAINTENANCE, saveMaintenance(null, null));
    }

    @Test
    public void takesAPortletOutOfServiceWhenItsMaintenanceHasStarted() {
        final PortletDefinitionForm form = form();
        form.setStopImmediately(false);
        form.setStopDate("1/2/2001");
        form.setStopTime("00:00");
        form.setRestartManually(true);

        helper.savePortletRegistration(admin, form);

        assertEquals(PortletLifecycleState.MAINTENANCE, lastState());
    }

    @Test
    public void savesAndRemovesAPortletWithoutALifecycle() {
        definition.clearLifecycle();

        helper.removePortletRegistration(admin, new PortletDefinitionForm(definition));
        helper.savePortletRegistration(admin, form());

        assertEquals(PortletLifecycleState.PUBLISHED, lastState());
    }

    @Test
    public void keepsEmptyValuesThatTheFormDoesNotShow() {
        definition.addParameter("blank", "");
        definition.setPortletPreferences(
                List.of(
                        new PortletPreferenceImpl("empty", false, ""),
                        new PortletPreferenceImpl("some", true, "a", "", "b"),
                        new PortletPreferenceImpl("none", false, (String[]) null),
                        new PortletPreferenceImpl("changed", false, "a", "")));
        final PortletDefinitionForm form = form();
        form.getPortletPreferences().get("changed").setValue(new String[] {"c"});

        helper.savePortletRegistration(admin, form);

        assertEquals("", definition.getParameter("blank").getValue());
        assertEquals(
                List.of("changed [c]", "empty []", "none null", "some [a, , b]"),
                definition.getPortletPreferences().stream()
                        .map(
                                preference ->
                                        preference.getName()
                                                + " "
                                                + Arrays.toString(preference.getValues()))
                        .sorted()
                        .collect(Collectors.toList()));

        form.getPortletPreferences().remove("empty");
        form.getPortletPreferences().get("some").setValue(new String[0]);
        helper.savePortletRegistration(admin, form);
        assertEquals(2, definition.getPortletPreferences().size());
    }

    @Test
    public void addsNoParametersToAnUnchangedPortlet() {
        definition.addParameter("quicklink", "3");
        definition.addParameter("hasHelp", "true");

        helper.savePortletRegistration(admin, form());

        assertEquals(2, definition.getParameters().size());

        final PortletDefinitionForm form = form();
        form.setEditable(true);
        form.setHasHelp(false);
        helper.savePortletRegistration(admin, form);

        assertEquals("true", definition.getParameter("editable").getValue());
        assertEquals("false", definition.getParameter("hasHelp").getValue());
    }

    @Test
    public void keepsThePlannedPublicationAndExpiration() {
        final Date publish = new Date(System.currentTimeMillis() + 86_400_000);
        final Date expire = new Date(publish.getTime() + 86_400_000);
        setState(PortletLifecycleState.APPROVED);
        definition.updateLifecycleState(PortletLifecycleState.PUBLISHED, admin, publish);
        definition.updateLifecycleState(PortletLifecycleState.EXPIRED, admin, expire);
        final PortletDefinitionForm form = new PortletDefinitionForm(definition);
        assertEquals(PortletLifecycleState.APPROVED, form.getLifecycleState());

        helper.savePortletRegistration(admin, form);

        final List<IPortletLifecycleEntry> entries = definition.getLifecycle();
        final IPortletLifecycleEntry published = entries.get(entries.size() - 2);
        final IPortletLifecycleEntry expired = entries.get(entries.size() - 1);
        assertEquals(PortletLifecycleState.PUBLISHED, published.getLifecycleState());
        assertEquals(publish, published.getDate());
        assertEquals(PortletLifecycleState.EXPIRED, expired.getLifecycleState());
        assertEquals(expire, expired.getDate());
    }
}
