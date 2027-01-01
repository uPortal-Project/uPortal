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
package org.apereo.portal.persondir.source;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.naming.CommunicationException;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.persondir.source.MergingAttributeSource.SameAttribute;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

public class MergingAttributeSourceTest {

    private static final Map<String, List<Object>> SMITHS = Map.of("sn", List.of("Smith"));

    private final PersonAttributeSource ldap = mock(PersonAttributeSource.class);
    private final PersonAttributeSource local = mock(PersonAttributeSource.class);
    private final MergingAttributeSource merging = new MergingAttributeSource();

    @BeforeEach
    public void setUp() {
        merging.setSources(List.of(ldap, local));
        final Map<PersonAttributeSource, String> names = new IdentityHashMap<>();
        names.put(ldap, "campusLdap");
        merging.setSourceNames(names);
        when(local.getPerson(any())).thenReturn(person("zoe", "mail", "zoe@example.org"));
    }

    @Test
    public void theFirstSourceCountsAndTheOthersAddTheRest() {
        when(ldap.getPerson("zoe"))
                .thenReturn(
                        new SimplePersonAttributes(
                                "zoe",
                                Map.of("mail", List.of("zoe@ldap.edu"), "sn", List.of("Smith"))));
        when(local.getPerson("zoe"))
                .thenReturn(
                        new SimplePersonAttributes(
                                "zoe",
                                Map.of("mail", List.of("zoe@example.org"), "l", List.of("Bonn"))));

        assertEquals(
                Map.of(
                        "mail", List.of("zoe@ldap.edu"),
                        "sn", List.of("Smith"),
                        "l", List.of("Bonn")),
                merging.getPerson("zoe").getAttributes());
        merging.setSources(List.of(local, ldap));
        assertEquals("zoe@example.org", merging.getPerson("zoe").getAttributeValue("mail"));
    }

    @Test
    public void theLastSourceOrAllCanCount() {
        when(ldap.getPerson("zoe")).thenReturn(person("zoe", "mail", "zoe@ldap.edu"));

        merging.setSameAttribute(SameAttribute.LAST_COUNTS);
        assertEquals(
                List.of("zoe@example.org"), merging.getPerson("zoe").getAttributeValues("mail"));
        merging.setSameAttribute(SameAttribute.ALL_COUNT);
        assertEquals(
                List.of("zoe@ldap.edu", "zoe@example.org"),
                merging.getPerson("zoe").getAttributeValues("mail"));
    }

    /** An empty list says that the person has no value, and so does null from a site's class. */
    @Test
    public void anAttributeWithoutAValueCountsLikeAnyOther() {
        for (final List<Object> noValue : Arrays.asList(List.<Object>of(), null)) {
            final PersonAttributes zoe = mock(PersonAttributes.class);
            when(zoe.getName()).thenReturn("zoe");
            when(zoe.getAttributes()).thenReturn(Collections.singletonMap("mail", noValue));
            when(ldap.getPerson("zoe")).thenReturn(zoe);

            merging.setSources(List.of(ldap, local));
            merging.setSameAttribute(SameAttribute.FIRST_COUNTS);
            assertEquals(List.of(), merging.getPerson("zoe").getAttributeValues("mail"));
            merging.setSameAttribute(SameAttribute.LAST_COUNTS);
            assertEquals("zoe@example.org", merging.getPerson("zoe").getAttributeValue("mail"));
            merging.setSources(List.of(local, ldap));
            assertEquals(List.of(), merging.getPerson("zoe").getAttributeValues("mail"));
            merging.setSameAttribute(SameAttribute.ALL_COUNT);
            assertEquals(
                    List.of("zoe@example.org"),
                    merging.getPerson("zoe").getAttributeValues("mail"));
        }
    }

    @Test
    public void aSearchFindsThePeopleOfAllSourcesOnce() {
        when(ldap.search(SMITHS))
                .thenReturn(
                        PeopleFound.all(
                                Set.of(
                                        person("zoe", "mail", "zoe@ldap.edu"),
                                        person("amy", "l", "Ulm"))));
        when(local.search(SMITHS))
                .thenReturn(
                        PeopleFound.all(
                                Set.of(
                                        person("zoe", "mail", "zoe@example.org"),
                                        person("Zoe", "l", "Bonn"))));

        final PeopleFound found = merging.search(SMITHS);
        final Set<PersonAttributes> people = found.people();
        assertTrue(found.complete());

        assertEquals(3, people.size()); // In a search, each name is a person
        for (final PersonAttributes person : people) {
            if (person.getName().equals("zoe")) {
                assertEquals("zoe@ldap.edu", person.getAttributeValue("mail"));
            }
        }
    }

    @Test
    public void aSearchSaysIfASourceHasMore() {
        when(ldap.search(SMITHS))
                .thenReturn(new PeopleFound(Set.of(person("zoe", "l", "Bonn")), false));
        when(local.search(SMITHS)).thenReturn(PeopleFound.nobody());
        assertFalse(merging.search(SMITHS).complete());
        assertEquals(1, merging.search(SMITHS).people().size());
    }

    @Test
    public void aFailedSourceIsLeftOutAndNoted() {
        when(ldap.getPerson(any())).thenThrow(new IllegalStateException("Connection refused"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals("zoe@example.org", merging.getPerson("zoe").getAttributeValue("mail"));
            assertEquals(Collections.singleton("campusLdap"), failures.getSources());
        }
    }

    @Test
    public void aSourceThatDoesNotKnowThePersonIsNoFailure() {
        when(local.getPerson(any())).thenReturn(null);

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertNull(merging.getPerson("zoe"));
            assertTrue(failures.isEmpty());
        }
    }

    /** The answers and notes are the same as if everybody had asked it. */
    @Test
    public void aSourceThatCannotBeReachedIsAskedOnce() {
        when(ldap.getPerson(any())).thenThrow(unreachable());

        for (int i = 0; i < 3; i++) {
            try (SourceFailures.Recorder failures = SourceFailures.record()) {
                assertEquals("zoe@example.org", merging.getPerson("zoe").getAttributeValue("mail"));
                assertEquals(Collections.singleton("campusLdap"), failures.getSources());
            }
        }

        verify(ldap, times(1)).getPerson(any());
        verify(local, times(3)).getPerson(any());
    }

    @Test
    public void anErrorAboutOnePersonAndASlowSearchDoNotStopOthers() {
        when(ldap.getPerson(any()))
                .thenThrow(new IllegalStateException("Incorrect result size: 2"))
                .thenReturn(null);
        when(ldap.search(any())).thenThrow(unreachable());
        merging.getPerson("two-entries");
        merging.search(SMITHS);

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            merging.getPerson("zoe");
            assertTrue(failures.isEmpty());
        }
        verify(ldap, times(2)).getPerson(any());
    }

    /** The account is "Zoe" and the database finds it for "zoe". Both are one person. */
    @Test
    public void aNameInAnotherCaseIsTheSamePerson() {
        when(ldap.getPerson(any())).thenReturn(person("Zoe", "sn", "Smith"));

        final PersonAttributes zoe = merging.getPerson("zoe");

        assertEquals("Zoe", zoe.getName(), "As the first source has it");
        assertEquals("Smith", zoe.getAttributeValue("sn"));
        assertEquals("zoe@example.org", zoe.getAttributeValue("mail"));
    }

    @Test
    public void aSearchForOneNameFindsItInAnotherCaseToo() {
        when(ldap.search(any())).thenReturn(PeopleFound.all(Set.of(person("Zoe", "l", "Bonn"))));
        when(local.search(any())).thenReturn(PeopleFound.all(Set.of(person("zoe", "sn", "Smith"))));

        final Set<PersonAttributes> one =
                merging.search(Map.of("username", List.of("zoe"))).people();
        assertEquals(1, one.size());
        assertEquals("Zoe", one.iterator().next().getName());
        assertEquals("Smith", one.iterator().next().getAttributeValue("sn"));
        assertEquals(2, merging.search(Map.of("username", List.of("z*"))).people().size());
    }

    @Test
    public void anotherNameIsAnotherPerson() {
        when(ldap.getPerson(any())).thenReturn(person("amy", "sn", "Smith"));

        assertThrows(IncorrectResultSizeDataAccessException.class, () -> merging.getPerson("zoe"));
    }

    private static PersonAttributes person(String name, String attribute, Object value) {
        return new SimplePersonAttributes(name, Map.of(attribute, List.of(value)));
    }

    /** As Spring LDAP reports a refused connection and a missing answer */
    private static RuntimeException unreachable() {
        return new DataAccessResourceFailureException(
                "Failed to borrow DirContext from pool.",
                new CommunicationException("LDAP response read timed out"));
    }
}
