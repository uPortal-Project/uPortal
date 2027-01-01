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
package org.apereo.portal.io.xml.portlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class StoredPortletDefinitionConverterTest {

    private final IPortletDefinitionDao dao = mock(IPortletDefinitionDao.class);
    private final IPortletTypeRegistry types = mock(IPortletTypeRegistry.class);
    private final IPortletType portletType = mock(IPortletType.class);
    private final IPortletType webComponentType = mock(IPortletType.class);
    private final StoredPortletDefinitionConverter converter =
            new StoredPortletDefinitionConverter(dao, types);

    private IPortletDefinition favorites;
    private IPortletDefinition other;
    private IPortletDefinition elsewhere;

    @BeforeEach
    public void setUp() {
        favorites = definition("my-favorites", null, "Favorites");
        favorites.addParameter("editable", "true");
        favorites.addParameter("iconUrl", "/icon.png");
        other = definition("marketplace", null, "PortletMarketplace");
        elsewhere = definition("other-favorites", "/other", "Favorites");
        when(dao.getPortletDefinitions()).thenReturn(Arrays.asList(favorites, other, elsewhere));
        when(types.getPortletType("Web Component")).thenReturn(webComponentType);
    }

    private IPortletDefinition definition(String fname, String webApp, String portlet) {
        return new PortletDefinitionImpl(
                portletType, fname, fname, "My " + fname, webApp, portlet, webApp == null);
    }

    private static Map<String, String> parameters(IPortletDefinition definition) {
        final Map<String, String> result = new TreeMap<>();
        definition.getParameters().forEach(p -> result.put(p.getName(), p.getValue()));
        return result;
    }

    @Test
    public void convertsTheDefinitionOfAReplacedPortlet() {
        assertEquals(Collections.singletonList("my-favorites"), converter.convertAll());

        assertSame(webComponentType, favorites.getType());
        assertEquals("WebComponent", favorites.getPortletDescriptorKey().getPortletName());
        assertEquals("My my-favorites", favorites.getTitle());
        final Map<String, String> expected = new TreeMap<>();
        expected.put("iconUrl", "/icon.png");
        expected.put("webComponent.tagName", "up-favorites");
        expected.put("webComponent.moduleUrl", "up-favorites");
        expected.put(
                "webComponent.preferenceAttributes",
                "max-height-pixels=FavoritesController.maxHeightPixels");
        assertEquals(expected, parameters(favorites));
        verify(dao).savePortletDefinition(favorites);
        verify(types, never()).createPortletType(any(), any());
    }

    @Test
    public void leavesOtherDefinitionsAlone() {
        converter.convertAll();

        assertSame(portletType, other.getType());
        assertSame(portletType, elsewhere.getType());
        verify(dao, never()).savePortletDefinition(other);
        verify(dao, never()).savePortletDefinition(elsewhere);
    }

    @Test
    public void doesNothingTheSecondTime() {
        converter.convertAll();

        assertEquals(Collections.emptyList(), converter.convertAll());
    }

    @Test
    public void createsTheTypeWhenItIsMissing() {
        when(types.getPortletType("Web Component")).thenReturn(null);
        when(types.createPortletType(any(), any())).thenReturn(webComponentType);
        when(types.savePortletType(webComponentType)).thenReturn(webComponentType);

        converter.convertAll();

        verify(types)
                .createPortletType(
                        "Web Component",
                        "/org/apereo/portal/portlets/webcomponent/WebComponent.cpd.xml");
        assertSame(webComponentType, favorites.getType());
    }
}
