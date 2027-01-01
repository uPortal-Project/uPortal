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
package org.apereo.portal.adminpages.portletadministration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

public class PortletListTest {

    private final List<IPortletDefinition> all = new ArrayList<>();
    private final IPortletCategoryRegistry categories = mock(IPortletCategoryRegistry.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final PortletAdministrationHelper helper = mock(PortletAdministrationHelper.class);
    private final IPerson person = mock(IPerson.class);
    private final PortletQuery query = new PortletQuery();
    private PortletList list;

    @BeforeEach
    public void setUp() {
        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        when(definitions.getAllPortletDefinitions()).thenReturn(all);
        when(person.getEntityIdentifier()).thenReturn(new EntityIdentifier("amy", IPerson.class));
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("amy", IPerson.class)).thenReturn(principal);
        when(principal.canManage(anyString())).thenReturn(true);
        final StaticMessageSource messages = new StaticMessageSource();
        for (final PortletLifecycleState state : PortletLifecycleState.values()) {
            messages.addMessage("lifecycle.name." + state, Locale.FRENCH, "fr " + state);
        }
        messages.addMessage("lifecycle.name.UNKNOWN", Locale.FRENCH, "fr UNKNOWN");
        list =
                new PortletList(
                        definitions,
                        authorizationService,
                        new PortletAccess(helper, definitions, categories),
                        messages);
        publish("1", "weather", "Portlet", PortletLifecycleState.PUBLISHED, "Campus");
        publish("2", "Bookmarks", "Portlet", PortletLifecycleState.EXPIRED, "Library", "Campus");
        publish("3", "Hours", "CMS", PortletLifecycleState.PUBLISHED, "Library");
        publish("4", "Broken", "CMS", null);
    }

    private void publish(
            String id, String name, String type, PortletLifecycleState state, String... in) {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        when(definitionId.getStringId()).thenReturn(id);
        when(portlet.getPortletDefinitionId()).thenReturn(definitionId);
        when(portlet.getName()).thenReturn(name);
        final IPortletType portletType = mock(IPortletType.class);
        when(portletType.getName()).thenReturn(type);
        when(portlet.getType()).thenReturn(portletType);
        when(portlet.getLifecycleState()).thenReturn(state);
        when(categories.getParentCategories(portlet))
                .thenReturn(
                        Set.of(in).stream()
                                .map(
                                        key -> {
                                            final PortletCategory category =
                                                    new PortletCategory(key);
                                            category.setName("The " + key);
                                            return category;
                                        })
                                .collect(Collectors.toSet()));
        all.add(portlet);
    }

    private String find() {
        return list.find(query, person, Locale.FRENCH).getRows().stream()
                .map(PortletList.Row::getName)
                .collect(Collectors.joining(","));
    }

    @Test
    public void listsOnlyWhatTheUserMayManage() {
        assertEquals("Bookmarks,Broken,Hours,weather", find());

        when(principal.canManage("2")).thenReturn(false);
        when(principal.canManage("1")).thenReturn(false);

        assertEquals("Broken,Hours", find());
        final PortletList.View view = list.find(query, person, Locale.FRENCH);
        assertEquals(2, view.getTotal());
        assertEquals("{Library=The Library}", view.getCategories().toString());
        assertEquals("{PUBLISHED=fr PUBLISHED, UNKNOWN=fr UNKNOWN}", view.getStates().toString());
    }

    @Test
    public void searchesForWordsInTheNameTheTypeAndTheState() {
        query.setQ("  CMS hour ");
        assertEquals("Hours", find());
        query.setQ("fr published");
        assertEquals("Hours,weather", find());
        query.setQ("nothing");
        assertEquals("", find());
    }

    @Test
    public void filters() {
        query.setState("PUBLISHED");
        assertEquals("Hours,weather", find());
        query.setCategory(List.of("Campus", "other"));
        assertEquals("weather", find());
        query.setState("");
        assertEquals("Bookmarks,weather", find());
        query.setCategory(List.of("Campus", "Library"));
        assertEquals("Bookmarks,Hours,weather", find());
        query.setCategory(List.of());
        query.setState("UNKNOWN");
        assertEquals("Broken", find());
    }

    @Test
    public void sorts() {
        query.setSort("type");
        assertEquals("Broken,Hours,Bookmarks,weather", find());
        query.setSort("state");
        assertEquals("Bookmarks,Hours,weather,Broken", find());
        query.setSort("name");
        query.setDescending("true");
        assertEquals("weather,Hours,Broken,Bookmarks", find());
    }

    @Test
    public void showsAPageAtATime() {
        for (int i = 10; i < 18; i++) {
            publish("" + i, "x" + i, "CMS", PortletLifecycleState.CREATED);
        }
        query.setSize("5");
        assertEquals("Bookmarks,Broken,Hours,weather,x10", find());
        query.setPage("3");
        assertEquals("x16,x17", find());
        final PortletList.View view = list.find(query, person, Locale.FRENCH);
        assertEquals("11 12 12", view.getFirst() + " " + view.getLast() + " " + view.getTotal());

        for (final String page : List.of("9", "2147483647")) {
            query.setPage(page);
            assertEquals("x16,x17", find());
        }
        for (final String page : List.of("0", "-1", "x", "")) {
            query.setPage(page);
            assertEquals(1, list.find(query, person, Locale.FRENCH).getPage());
        }
        query.setSize("100000");
        assertEquals(10, query.getSize());
    }

    @Test
    public void linksToWhatTheUserMayDo() {
        when(helper.hasLifecyclePermission(any(), eq(PortletLifecycleState.CREATED), any()))
                .thenReturn(true);

        final PortletList.Row hours = list.find(query, person, Locale.FRENCH).getRows().get(2);

        assertTrue(hours.isEditable());
        assertFalse(hours.isDeletable());
    }
}
