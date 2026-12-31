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
package org.apereo.portal.groups.pags.dao.jpa;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PersonAttributesGroupDefinitionImplTest {

    PersonAttributesGroupDefinitionImpl a;
    PersonAttributesGroupDefinitionImpl b;
    PersonAttributesGroupDefinitionImpl c;
    PersonAttributesGroupDefinitionImpl d;
    Set<IPersonAttributesGroupDefinition> setOfA;

    @BeforeEach
    public void initTestVars() {
        a = new PersonAttributesGroupDefinitionImpl("a", "An a");
        b = new PersonAttributesGroupDefinitionImpl("b", "An b");
        c = new PersonAttributesGroupDefinitionImpl("c", "An c");
        d = new PersonAttributesGroupDefinitionImpl("d", "An d");
        setOfA = new HashSet<>(1);
        setOfA.add(a);
    }

    @Test
    public void testSetMember() {
        b.setMembers(setOfA);
        assertNotNull(b.getMembers(), "member set null");
        assertEquals(1, b.getMembers().size(), "member is not one");
        assertTrue(b.getMembers().contains(a), "member is 'a'");
    }

    @Test
    public void testGetDeepMembers() {
        Set<IPersonAttributesGroupDefinition> setOfB = new HashSet<>(1);
        setOfB.add(b);
        b.setMembers(setOfA);
        c.setMembers(setOfB);
        assertNotNull(b.getDeepMembers(), "member set null");
        assertEquals(1, b.getDeepMembers().size(), "member is not 1");
        assertTrue(b.getDeepMembers().contains(a), "member is 'a'");
        assertNotNull(c.getDeepMembers(), "member set null");
        assertEquals(2, c.getDeepMembers().size(), "member is not 2");
        assertTrue(c.getDeepMembers().contains(a), "member is 'a'");
        assertTrue(c.getDeepMembers().contains(b), "member is 'b'");
        Set<IPersonAttributesGroupDefinition> setOfBC = new HashSet<>(1);
        setOfBC.add(b);
        setOfBC.add(c);
        c.setMembers(setOfB);
        d.setMembers(setOfBC);
        assertNotNull(d.getDeepMembers(), "member set null");
        assertEquals(3, d.getDeepMembers().size(), "member is not 3");
        assertTrue(d.getDeepMembers().contains(a), "member is 'a'");
        assertTrue(d.getDeepMembers().contains(b), "member is 'b'");
        assertTrue(d.getDeepMembers().contains(c), "member is 'b'");
    }

    @Test
    public void testExceptionSelfMemberRef() {
        assertThrows(AssertionError.class, () -> a.setMembers(setOfA));
    }

    @Test
    public void testMembersRecursion() {
        Set<IPersonAttributesGroupDefinition> setOfB = new HashSet<>(1);
        setOfB.add(b);
        Set<IPersonAttributesGroupDefinition> setOfC = new HashSet<>(1);
        setOfC.add(c);

        b.setMembers(setOfA);
        c.setMembers(setOfB);
        System.out.println("Count: " + c.getDeepMembers().size());
        System.out.println("Count: " + c.getDeepMembers().size());
        assertThrows(IllegalArgumentException.class, () -> a.setMembers(setOfC));
    }

    /**
     * Oracle stores an empty string as NULL, so a group, test or test value saved empty reads back
     * as null there. The export writes an empty element for it.
     */
    @Test
    public void testToElementWritesNullColumnsAsEmptyElements() {
        final PersonAttributesGroupDefinitionImpl group =
                new PersonAttributesGroupDefinitionImpl("All Users", null);
        final PersonAttributesGroupTestGroupDefinitionImpl testGroup =
                new PersonAttributesGroupTestGroupDefinitionImpl(group);
        final IPersonAttributesGroupTestDefinition test =
                new PersonAttributesGroupTestDefinitionImpl(testGroup, null, null, null);
        testGroup.setTests(Collections.singleton(test));
        group.setTestGroups(
                Collections.<IPersonAttributesGroupTestGroupDefinition>singleton(testGroup));

        final Element root = DocumentHelper.createElement("pags-group");
        group.toElement(root);

        assertEquals("All Users", root.elementText("name"));
        assertEquals("", root.elementText("description"));
        final Element exported =
                root.element("selection-test").element("test-group").element("test");
        assertEquals("", exported.elementText("attribute-name"));
        assertEquals("", exported.elementText("tester-class"));
        assertEquals("", exported.elementText("test-value"));
    }

    /** Hibernate reads the tests of a test group after it has put the test group in a set. */
    @Test
    public void testTestGroupStaysInItsSetWhenItsTestsChange() {
        final PersonAttributesGroupTestGroupDefinitionImpl testGroup =
                new PersonAttributesGroupTestGroupDefinitionImpl(
                        new PersonAttributesGroupDefinitionImpl("Staff", null));
        final Set<IPersonAttributesGroupTestGroupDefinition> testGroups = new HashSet<>();
        testGroups.add(testGroup);

        testGroup.setTests(
                Collections.singleton(
                        new PersonAttributesGroupTestDefinitionImpl(
                                testGroup, "affiliation", "tester", "staff")));

        assertTrue(testGroups.contains(testGroup));
    }

    /** The order that uPortal 5.17.9 exported these test groups in. */
    @Test
    public void testTestGroupsAreExportedInTheOrderOfUPortal5() throws Exception {
        final Set<IPersonAttributesGroupTestGroupDefinition> testGroups = new LinkedHashSet<>();
        for (int i = 0; i < 7; i++) {
            final PersonAttributesGroupTestGroupDefinitionImpl testGroup =
                    new PersonAttributesGroupTestGroupDefinitionImpl(a);
            final Field id =
                    PersonAttributesGroupTestGroupDefinitionImpl.class.getDeclaredField("id");
            id.setAccessible(true);
            id.setLong(testGroup, i);
            final Set<IPersonAttributesGroupTestDefinition> tests = new LinkedHashSet<>();
            for (String value :
                    i % 3 == 1
                            ? new String[] {"student" + i, "faculty" + i, "staff" + i, "x" + i}
                            : new String[] {"value" + i}) {
                tests.add(
                        new PersonAttributesGroupTestDefinitionImpl(
                                testGroup,
                                "username",
                                "org.apereo.portal.groups.pags.testers.StringEqualsTester",
                                value));
            }
            testGroup.setTests(tests);
            testGroups.add(testGroup);
        }
        a.setTestGroups(testGroups);

        final Element parent = DocumentHelper.createElement("parent");
        a.toElement(parent);

        final List<String> exported = new ArrayList<>();
        for (Element testGroup : parent.element("selection-test").elements()) {
            final List<String> values = new ArrayList<>();
            for (Element test : testGroup.elements()) {
                values.add(test.elementText("test-value"));
            }
            exported.add(String.join(" ", values));
        }
        assertEquals(
                Arrays.asList(
                        "student1 staff1 faculty1 x1",
                        "value6",
                        "value5",
                        "value3",
                        "value2",
                        "x4 staff4 faculty4 student4",
                        "value0"),
                exported);
    }
}
