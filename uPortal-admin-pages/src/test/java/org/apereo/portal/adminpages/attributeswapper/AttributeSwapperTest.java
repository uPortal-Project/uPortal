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
package org.apereo.portal.adminpages.attributeswapper;

import static org.apereo.portal.adminpages.attributeswapper.AttributeSwapper.ATTRIBUTES;
import static org.apereo.portal.adminpages.attributeswapper.AttributeSwapper.EXCLUDED_ATTRIBUTES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.portlet.PortletPreferences;
import org.apache.commons.lang.SerializationUtils;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** With the portal's own attribute DAO, whose stored attributes come from a mock. */
public class AttributeSwapperTest {

    private final PortletPreferences preferences = mock(PortletPreferences.class);
    private final IPerson person = new PersonImpl();
    private final IPersonAttributeDao stored = mock(IPersonAttributeDao.class);
    private final PortalRootPersonAttributeDao dao = new PortalRootPersonAttributeDao(stored);
    private AttributeSwapper swapper;

    @BeforeEach
    public void setUp() {
        final Map<String, List<Object>> attributes =
                Map.of(
                        "username", List.of("amy"),
                        "displayName", List.of("Amy"),
                        "department", List.of("Physics", "Chemistry"));
        when(stored.getPerson(eq("amy"), any())).thenReturn(new NamedPersonImpl("amy", attributes));
        when(stored.getPossibleUserAttributeNames(any()))
                .thenReturn(Set.of("username", "title", "displayName", "department"));
        dao.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        person.setAttributes(attributes);
        swapper = new AttributeSwapper(dao);
    }

    @Test
    public void offersThePortalsAttributesByName() {
        assertEquals(List.of("department", "displayName", "title"), swappable());
    }

    @Test
    public void offersTheConfiguredAttributesInTheirOrder() {
        when(preferences.getValues(ATTRIBUTES, null))
                .thenReturn(new String[] {"title", "username", "mail", "department"});
        when(preferences.getValues(EXCLUDED_ATTRIBUTES, null)).thenReturn(new String[] {"mail"});

        assertEquals(List.of("title", "department"), swappable());
    }

    @Test
    public void changesThePersonAndNotTheStoredValues() {
        swapper.swap(
                person, Map.of("department", "\u65e5\u672c \ud83d\ude00", "displayName", "Amy"));

        assertEquals("\u65e5\u672c \ud83d\ude00", person.getAttribute("department"));
        assertEquals("Amy", person.getAttribute("displayName"));
        assertEquals("\u65e5\u672c \ud83d\ude00", current("department"));
        assertEquals(
                "Physics", AttributeSwapper.first(swapper.getStoredValues(person), "department"));
    }

    @Test
    public void keepsEveryStoredValueOfAnUnchangedAttribute() {
        swapper.swap(person, Map.of("department", "Physics", "title", ""));

        assertEquals(
                List.of("Physics", "Chemistry"), List.of(person.getAttributeValues("department")));
        assertNull(person.getAttribute("title"));
    }

    /** The person of the session keeps only the values of the last update. */
    @Test
    public void takesBackAValueThatTheNextUpdateDoesNotHave() {
        swapper.swap(person, Map.of("displayName", "Sigrid", "title", "Dean"));
        swapper.swap(person, Map.of("displayName", "Amy", "department", "Law"));

        assertEquals("Amy", person.getAttribute("displayName"));
        assertNull(person.getAttribute("title"));
        assertEquals("Law", person.getAttribute("department"));
    }

    /** Web Flow serializes the session's flows, and those hold the person */
    @Test
    public void personCanBeSerializedAfterASwap() {
        swapper.swap(person, Map.of("department", "Law"));

        final IPerson copy = (IPerson) SerializationUtils.clone(person);

        assertEquals("Law", copy.getAttribute("department"));
    }

    @Test
    public void resetsEveryAttribute() {
        swapper.swap(person, Map.of("department", "Law", "title", "Dean"));
        swapper.reset(person);

        assertEquals("Physics", person.getAttribute("department"));
        assertNull(person.getAttribute("title"));
        assertEquals("Physics", current("department"));
        assertEquals("amy", person.getUserName());
    }

    private String current(String name) {
        return AttributeSwapper.first(swapper.getCurrentValues(person), name);
    }

    private List<String> swappable() {
        return new ArrayList<>(swapper.getSwappableAttributes(preferences, person));
    }
}
