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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import javax.portlet.Event;
import javax.xml.namespace.QName;
import org.apache.pluto.container.om.portlet.EventDefinition;
import org.apache.pluto.container.om.portlet.EventDefinitionReference;
import org.apache.pluto.container.om.portlet.PortletApplicationDefinition;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.mock.portlet.om.MockPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.Cache;

/** Which portlets an event is for, by the names in their portlet.xml. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class PortletEventCoordinatationServiceTest {
    @InjectMocks
    private PortletEventCoordinationHelper portletEventCoordinationHelper =
            new PortletEventCoordinationHelper();

    @Mock private Cache supportedEventCache;
    @Mock private IPortletDefinitionRegistry portletDefinitionRegistry;

    @Test
    public void testSupportedEventResolution() throws Exception {
        final QName searchRequestName =
                new QName("https://source.jasig.org/schemas/uportal/search", "SearchRequest");
        final QName searchResultsName =
                new QName("https://source.jasig.org/schemas/uportal/search", "SearchResults");

        // org.apereo.portal.search.SearchQuery

        final Event event = mock(Event.class);
        final MockPortletDefinitionId portletDefinitionId = new MockPortletDefinitionId(1);
        final PortletApplicationDefinition portletApplicationDefinition =
                mock(PortletApplicationDefinition.class);
        final PortletDefinition portletDefinition = mock(PortletDefinition.class);
        final EventDefinitionReference searchRequestEventDefinitionReference =
                mock(EventDefinitionReference.class);
        final EventDefinitionReference searchResultsEventDefinitionReference =
                mock(EventDefinitionReference.class);
        final EventDefinition searchRequestEventDefinition = mock(EventDefinition.class);
        final EventDefinition searchResultsEventDefinition = mock(EventDefinition.class);

        when(event.getQName()).thenReturn(searchRequestName);

        when(searchRequestEventDefinitionReference.getQualifiedName(any()))
                .thenReturn(searchRequestName);
        when(searchRequestEventDefinitionReference.getQName()).thenReturn(searchRequestName);

        when(searchResultsEventDefinitionReference.getQualifiedName(any()))
                .thenReturn(searchResultsName);
        when(searchResultsEventDefinitionReference.getQName()).thenReturn(searchResultsName);

        when(searchRequestEventDefinition.getQName()).thenReturn(searchRequestName);
        when(searchRequestEventDefinition.getQualifiedName(any())).thenReturn(searchRequestName);

        when(searchResultsEventDefinition.getQName()).thenReturn(searchResultsName);
        when(searchResultsEventDefinition.getQualifiedName(any())).thenReturn(searchResultsName);

        when(this.portletDefinitionRegistry.getParentPortletApplicationDescriptor(
                        portletDefinitionId))
                .thenReturn(portletApplicationDefinition);
        when(this.portletDefinitionRegistry.getParentPortletDescriptor(portletDefinitionId))
                .thenReturn(portletDefinition);

        final List<? extends EventDefinition> eventDefinitions =
                Arrays.asList(searchRequestEventDefinition, searchResultsEventDefinition);
        when(portletApplicationDefinition.getEventDefinitions())
                .thenReturn((List) eventDefinitions);

        final List<? extends EventDefinitionReference> supportedProcessingEvents =
                Collections.singletonList(searchRequestEventDefinitionReference);
        when(portletDefinition.getSupportedProcessingEvents())
                .thenReturn((List) supportedProcessingEvents);

        final boolean supportsEvent =
                portletEventCoordinationHelper.supportsEvent(event, portletDefinitionId);
        assertTrue(supportsEvent);
    }

    /** The portlet's portlet.xml names the event in another way than the sender does. */
    @Test
    public void anEventIsKnownByItsAliasAndInTheDefaultNamespace() {
        final QName sent = new QName("urn:mail", "saved");

        assertTrue(supports(sent, new QName("urn:other", "stored"), "urn:x", "urn:other|stored"));
        assertTrue(supports(sent, new QName("saved"), "urn:mail"));
        assertFalse(supports(sent, new QName("saved"), "urn:news"));
        assertFalse(supports(sent, new QName("urn:mail", "deleted"), "urn:mail"));
    }

    @Test
    public void aPortletThatIsNotDeployedKnowsNoEvent() {
        final Event event = mock(Event.class);
        when(event.getQName()).thenReturn(new QName("saved"));

        assertFalse(
                portletEventCoordinationHelper.supportsEvent(
                        event, new MockPortletDefinitionId(2)));
    }

    private static long lastId = 100;

    private boolean supports(
            QName sent, QName inPortletXml, String defaultNamespace, String... aliases) {
        final Event event = mock(Event.class);
        when(event.getQName()).thenReturn(sent);
        final EventDefinition definition = mock(EventDefinition.class);
        when(definition.getQualifiedName(defaultNamespace)).thenReturn(sent);
        when(definition.getAliases())
                .thenReturn(
                        Arrays.stream(aliases)
                                .map(alias -> alias.split("\\|"))
                                .map(parts -> new QName(parts[0], parts[1]))
                                .collect(Collectors.toList()));
        final PortletApplicationDefinition application = mock(PortletApplicationDefinition.class);
        when(application.getDefaultNamespace()).thenReturn(defaultNamespace);
        doReturn(Collections.singletonList(definition)).when(application).getEventDefinitions();
        final EventDefinitionReference reference = mock(EventDefinitionReference.class);
        when(reference.getQualifiedName(defaultNamespace)).thenReturn(inPortletXml);
        final PortletDefinition portlet = mock(PortletDefinition.class);
        doReturn(Collections.singletonList(reference)).when(portlet).getSupportedProcessingEvents();
        final MockPortletDefinitionId id = new MockPortletDefinitionId(lastId++);
        when(portletDefinitionRegistry.getParentPortletApplicationDescriptor(id))
                .thenReturn(application);
        when(portletDefinitionRegistry.getParentPortletDescriptor(id)).thenReturn(portlet);
        return portletEventCoordinationHelper.supportsEvent(event, id);
    }
}
