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
package org.apereo.portal.portlet.rendering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.portlet.Event;
import javax.xml.namespace.QName;
import org.apache.pluto.container.om.portlet.EventDefinitionReference;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserPreferencesManager;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.portlet.container.EventImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletEntityRegistry;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

/** Which portlets get an event: the ones in the user's layout, and for global events all others. */
public class PortletEventReceiversTest {

    private static final Event EVENT = new EventImpl(new QName("saved"), "<value/>");

    private final PortletEventCoordinatationService service =
            new PortletEventCoordinatationService();
    private final PortletEventCoordinationHelper helper =
            mock(PortletEventCoordinationHelper.class);
    private final IPortletDefinitionRegistry definitionRegistry =
            mock(IPortletDefinitionRegistry.class);
    private final IPortletEntityRegistry entityRegistry = mock(IPortletEntityRegistry.class);
    private final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    private final IUserLayoutManager layout = mock(IUserLayoutManager.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final IPortletWindowId source = mock(IPortletWindowId.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final Set<String> layoutNodes = new HashSet<>();
    private final List<IPortletDefinition> published = new ArrayList<>();
    private MockedStatic<AuthorizationServiceFacade> facade;

    @BeforeEach
    public void setUp() {
        final IPortalRequestUtils requestUtils = mock(IPortalRequestUtils.class);
        when(requestUtils.getOriginalPortalRequest(request)).thenReturn(request);

        final EntityIdentifier identifier = new EntityIdentifier("student", IPerson.class);
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier()).thenReturn(identifier);
        when(layout.getAllSubscribedChannels()).thenReturn(layoutNodes);
        final IUserPreferencesManager preferences = mock(IUserPreferencesManager.class);
        when(preferences.getUserLayoutManager()).thenReturn(layout);
        final IUserInstance userInstance = mock(IUserInstance.class);
        when(userInstance.getPerson()).thenReturn(person);
        when(userInstance.getPreferencesManager()).thenReturn(preferences);
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        when(userInstanceManager.getUserInstance(request)).thenReturn(userInstance);
        when(definitionRegistry.getAllPortletDefinitions()).thenReturn(published);
        when(helper.unmarshall(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));

        service.setPortalRequestUtils(requestUtils);
        service.setUserInstanceManager(userInstanceManager);
        service.setPortletDefinitionRegistry(definitionRegistry);
        service.setPortletEntityRegistry(entityRegistry);
        service.setPortletWindowRegistry(windowRegistry);
        service.setPortletEventCoordinationHelper(helper);

        final AuthorizationServiceFacade authorization = mock(AuthorizationServiceFacade.class);
        when(authorization.newPrincipal(anyString(), any())).thenReturn(principal);
        facade = mockStatic(AuthorizationServiceFacade.class);
        facade.when(AuthorizationServiceFacade::instance).thenReturn(authorization);
    }

    @AfterEach
    public void tearDown() {
        facade.close();
    }

    @Test
    public void portletsInTheLayoutThatKnowTheEventGetIt() {
        final Portlet mail = new Portlet("mail").inLayout();
        final Portlet news = new Portlet("news").inLayout();
        when(helper.supportsEvent(EVENT, news.definitionId)).thenReturn(false);
        new Portlet("elsewhere");

        assertEquals(Collections.singleton(mail.windowId), receivers());
    }

    @Test
    public void portletsThatAreGoneOrCantTakeEventsAreLeftOut() {
        final Portlet mail = new Portlet("mail").inLayout();
        // Deleted, or no longer allowed for the user: there is no entity for the layout's node
        layoutNodes.add("deleted");
        final Portlet undeployed = new Portlet("undeployed").inLayout();
        when(definitionRegistry.getParentPortletDescriptor(undeployed.definitionId))
                .thenReturn(null);
        final Portlet deaf = new Portlet("deaf").inLayout();
        final PortletDefinition noEvents = mock(PortletDefinition.class);
        when(definitionRegistry.getParentPortletDescriptor(deaf.definitionId)).thenReturn(noEvents);

        assertEquals(Collections.singleton(mail.windowId), receivers());
    }

    @Test
    public void portletsThatMayNotGetEventsAreLeftOut() {
        final Portlet mail = new Portlet("mail").inLayout().without("disablePortletEvents");
        when(helper.isGlobalEvent(any(), any(), any())).thenReturn(true);
        final Portlet elsewhere = new Portlet("elsewhere").without("disablePortletEvents");
        when(principal.canRender("mail")).thenReturn(true);
        when(principal.canRender("elsewhere")).thenReturn(true);

        assertEquals(Collections.emptySet(), receivers());
        assertTrue(mail.definition != elsewhere.definition);
    }

    @Test
    public void aGlobalEventReachesOtherPortletsThatTheUserMaySee() {
        final Portlet mail = new Portlet("mail").inLayout();
        final Portlet elsewhere = new Portlet("elsewhere");
        new Portlet("forbidden");
        when(helper.isGlobalEvent(any(), any(), any())).thenReturn(true);
        when(principal.canRender("mail")).thenReturn(true);
        when(principal.canRender("elsewhere")).thenReturn(true);

        assertEquals(new HashSet<>(Arrays.asList(mail.windowId, elsewhere.windowId)), receivers());
    }

    @Test
    public void everyWindowGetsTheEventOnce() {
        final Portlet mail = new Portlet("mail").inLayout();
        when(helper.isGlobalEvent(any(), any(), any())).thenReturn(true);
        when(principal.canRender("mail")).thenReturn(true);

        final PortletEventQueue queue = resolve(EVENT);

        final QueuedEvent event = queue.pollEvent(mail.windowId);
        assertEquals(source, event.getPortletWindowId());
        assertEquals(null, queue.pollEvent(mail.windowId));
    }

    @Test
    public void eventsStayInTheirOrder() {
        final Portlet mail = new Portlet("mail").inLayout();
        final Event second = new EventImpl(new QName("deleted"), "<value/>");
        when(helper.supportsEvent(second, mail.definitionId)).thenReturn(true);

        final PortletEventQueue queue = resolve(EVENT, second);

        assertEquals(EVENT, queue.pollEvent(mail.windowId).getEvent());
        assertEquals(second, queue.pollEvent(mail.windowId).getEvent());
    }

    @Test
    public void aRequestHasOneQueue() {
        final PortletEventQueue queue = service.getPortletEventQueue(request);

        assertEquals(queue, service.getPortletEventQueue(request));
    }

    private Set<IPortletWindowId> receivers() {
        final Set<IPortletWindowId> receivers = new HashSet<>();
        resolve(EVENT).iterator().forEachRemaining(receivers::add);
        return receivers;
    }

    private PortletEventQueue resolve(Event... events) {
        final PortletEventQueue queue = service.getPortletEventQueue(request);
        for (Event event : events) {
            queue.addEvents(Collections.singletonList(new QueuedEvent(source, event)));
        }
        service.resolvePortletEvents(request, queue);
        assertTrue(queue.getUnresolvedEvents().isEmpty());
        return queue;
    }

    /** A published portlet that knows the event, with one window. */
    private final class Portlet {
        private final String fname;
        private final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        private final IPortletDefinition definition = mock(IPortletDefinition.class);
        private final IPortletEntity entity = mock(IPortletEntity.class);
        private final IPortletWindowId windowId;

        Portlet(String fname) {
            this.fname = fname;
            this.windowId = mock(IPortletWindowId.class, fname);
            when(definitionId.getStringId()).thenReturn(fname);
            when(definition.getPortletDefinitionId()).thenReturn(definitionId);
            when(definition.getFName()).thenReturn(fname);
            published.add(definition);

            final PortletDefinition descriptor = mock(PortletDefinition.class);
            doReturn(Collections.singletonList(mock(EventDefinitionReference.class)))
                    .when(descriptor)
                    .getSupportedProcessingEvents();
            when(definitionRegistry.getParentPortletDescriptor(definitionId))
                    .thenReturn(descriptor);

            final IPortletEntityId entityId = mock(IPortletEntityId.class);
            when(entity.getPortletEntityId()).thenReturn(entityId);
            when(entity.getPortletDefinition()).thenReturn(definition);
            when(entity.getPortletDefinitionId()).thenReturn(definitionId);
            when(entityRegistry.getOrCreateDefaultPortletEntity(request, definitionId))
                    .thenReturn(entity);

            final IPortletWindow window = mock(IPortletWindow.class);
            when(window.getPortletWindowId()).thenReturn(windowId);
            when(windowRegistry.getAllPortletWindowsForEntity(request, entityId))
                    .thenReturn(Collections.singleton(window));
            when(helper.supportsEvent(EVENT, definitionId)).thenReturn(true);
        }

        Portlet inLayout() {
            layoutNodes.add(fname);
            when(entityRegistry.getOrCreatePortletEntity(
                            any(), any(IUserInstance.class), eq(fname)))
                    .thenReturn(entity);
            return this;
        }

        Portlet without(String parameter) {
            final IPortletDefinitionParameter disabled = mock(IPortletDefinitionParameter.class);
            when(disabled.getValue()).thenReturn("true");
            when(definition.getParameter(parameter)).thenReturn(disabled);
            return this;
        }
    }
}
