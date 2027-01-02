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
package org.apereo.portal.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Testcase for PersonDirNameFinder */
public class PersonDirNameFinderTest {

    /** Test PersonDirNameFinder instance backed by a stub PersonAttributeSource. */
    PersonDirNameFinder finder;

    @BeforeEach
    public void setUp() throws Exception {

        Map<String, List<Object>> userWithDisplayNameAttributes =
                new HashMap<String, List<Object>>();
        userWithDisplayNameAttributes.put("phone", Arrays.asList((Object) "777-7777"));
        userWithDisplayNameAttributes.put("displayName", Arrays.asList((Object) "Display Name"));

        Map<String, List<Object>> userWithEmptyDisplayNameAttributes =
                new HashMap<String, List<Object>>();
        userWithEmptyDisplayNameAttributes.put("phone", Arrays.asList((Object) "888-8888"));
        userWithEmptyDisplayNameAttributes.put("displayName", Arrays.asList((Object) ""));

        Map<String, List<Object>> userWithoutDisplayNameAttributes =
                new HashMap<String, List<Object>>();
        userWithoutDisplayNameAttributes.put("phone", Arrays.asList((Object) "666-6666"));
        userWithoutDisplayNameAttributes.put("givenName", Arrays.asList((Object) "Howard"));

        Map<String, Map<String, List<Object>>> daoBackingMap =
                new HashMap<String, Map<String, List<Object>>>();

        daoBackingMap.put("userWithDisplayName", userWithDisplayNameAttributes);
        daoBackingMap.put("userWithEmptyDisplayName", userWithEmptyDisplayNameAttributes);
        daoBackingMap.put("userWithoutDisplayName", userWithoutDisplayNameAttributes);

        PersonAttributeSource paDao = sourceOf(daoBackingMap);

        this.finder = new PersonDirNameFinder(paDao);
    }

    @AfterEach
    public void tearDown() throws Exception {}

    private static PersonAttributeSource sourceOf(Map<String, Map<String, List<Object>>> people) {
        final PersonAttributeSource source = mock(PersonAttributeSource.class);
        people.forEach(
                (name, attributes) ->
                        when(source.getPerson(name))
                                .thenReturn(new SimplePersonAttributes(name, attributes)));
        return source;
    }

    /** Test getting the display name for a user. */
    @Test
    public void testGetName() {
        assertEquals("Display Name", this.finder.getName("userWithDisplayName"));
    }

    @Test
    public void testGetNameWhereDisplayNameEmpty() {
        assertEquals("userWithEmptyDisplayName", this.finder.getName("userWithEmptyDisplayName"));
    }

    @Test
    public void testGetNameWhereDisplayNameShowsNothing() {
        for (String blank : new String[] {" ", "\u00a0"}) {
            final Map<String, List<Object>> attributes = new HashMap<>();
            attributes.put("displayName", Arrays.asList((Object) blank));
            final Map<String, Map<String, List<Object>>> people = new HashMap<>();
            people.put("kim", attributes);
            assertEquals("kim", new PersonDirNameFinder(sourceOf(people)).getName("kim"));
        }
    }

    /** Test that getting the name for a user without a display name returns the uid. */
    @Test
    public void testGetNameWhereNoDisplayName() {
        assertEquals("userWithoutDisplayName", this.finder.getName("userWithoutDisplayName"));
    }

    /** Test that getting the name for an unknown user returns the uid. */
    @Test
    public void testGetNameUnknownUser() {
        assertEquals("unknownUser", this.finder.getName("unknownUser"));
    }

    @Test
    public void testGetNameOfNobody() {
        assertNull(this.finder.getName(null));
    }

    @Test
    public void testGetNameAsksTheSourceOnce() {
        final PersonAttributeSource source =
                sourceOf(Map.of("kim", Map.of("displayName", List.<Object>of("Kim"))));
        final PersonDirNameFinder names = new PersonDirNameFinder(source);

        assertEquals("Kim", names.getName("kim"));
        assertEquals("Kim", names.getName("kim"));

        verify(source, times(1)).getPerson("kim");
    }

    /** Test that PersonDirNameFinders report their type as being IPerson. */
    @Test
    public void testGetType() {
        assertEquals(IPerson.class, this.finder.getType());
    }
}
