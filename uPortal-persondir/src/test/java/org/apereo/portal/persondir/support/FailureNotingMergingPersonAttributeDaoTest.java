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
package org.apereo.portal.persondir.support;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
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
import javax.naming.CommunicationException;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.Before;
import org.junit.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

public class FailureNotingMergingPersonAttributeDaoTest {

    private final IPersonAttributeDao ldap = mock(IPersonAttributeDao.class);
    private final IPersonAttributeDao local = mock(IPersonAttributeDao.class);
    private final FailureNotingMergingPersonAttributeDao dao =
            new FailureNotingMergingPersonAttributeDao();

    @Before
    public void setUp() {
        dao.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        dao.setPersonAttributeDaos(Arrays.asList(ldap, local));
        final Map<IPersonAttributeDao, String> names = new IdentityHashMap<>();
        names.put(ldap, "campusLdap");
        dao.setSourceNames(names);
        final Map<String, List<Object>> attributes =
                Collections.singletonMap("mail", Collections.singletonList("zoe@example.org"));
        when(local.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(Collections.singleton(new NamedPersonImpl("zoe", attributes)));
    }

    @Test
    public void aFailedSourceIsLeftOutAndNoted() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenThrow(new IllegalStateException("Connection refused"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final IPersonAttributes zoe = dao.getPerson("zoe", null);

            assertEquals("zoe@example.org", zoe.getAttributeValue("mail"));
            assertEquals(Collections.singleton("campusLdap"), failures.getSources());
        }
    }

    @Test
    public void aSourceThatDoesNotKnowThePersonIsNoFailure() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any())).thenReturn(null);
        when(local.getPeopleWithMultivaluedAttributes(any(), any())).thenReturn(null);

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertNull(dao.getPerson("zoe", null));
            assertTrue(failures.isEmpty());
        }
    }

    /** The answers and notes are the same as if everybody had asked it. */
    @Test
    public void aSourceThatCannotBeReachedIsAskedOnce() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any())).thenThrow(unreachable());

        for (final String person : new String[] {"zoe", "amy", "zoe"}) {
            try (SourceFailures.Recorder failures = SourceFailures.record()) {
                final IPersonAttributes attributes = dao.getPerson(person, null);
                assertEquals("zoe@example.org", attributes.getAttributeValue("mail"));
                assertEquals(Collections.singleton("campusLdap"), failures.getSources());
            }
        }

        verify(ldap, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
        verify(local, times(3)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    @Test
    public void anErrorAboutOnePersonAndASlowSearchDoNotStopOthers() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenThrow(new IllegalStateException("Incorrect result size: 2"))
                .thenThrow(unreachable())
                .thenReturn(null);
        dao.getPerson("two-entries", null);
        dao.getPeople(Collections.singletonMap("sn", "a*"), null);

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            dao.getPerson("zoe", null);
            assertTrue(failures.isEmpty());
        }
        verify(ldap, times(3)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    /** The account is "Zoe" and the database finds it for "zoe". Both are one person. */
    @Test
    public void aNameInAnotherCaseIsTheSamePerson() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(Collections.singleton(person("Zoe", "sn", "Smith")));

        final IPersonAttributes zoe = dao.getPerson("zoe", null);

        assertEquals("As the first source has it", "Zoe", zoe.getName());
        assertEquals("Smith", zoe.getAttributeValue("sn"));
        assertEquals("zoe@example.org", zoe.getAttributeValue("mail"));
    }

    @Test
    public void anotherNameIsAnotherPerson() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(Collections.singleton(person("amy", "sn", "Smith")));

        assertThrows(
                IncorrectResultSizeDataAccessException.class, () -> dao.getPerson("zoe", null));
    }

    @Test
    public void aSearchKeepsEachName() {
        when(ldap.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(Collections.singleton(person("Zoe", "sn", "Smith")));

        assertEquals(2, dao.getPeople(Collections.singletonMap("sn", "Smith"), null).size());
    }

    private static IPersonAttributes person(String name, String attribute, Object value) {
        return new NamedPersonImpl(
                name, Collections.singletonMap(attribute, Collections.singletonList(value)));
    }

    /** As Spring LDAP reports a refused connection and a missing answer */
    private static RuntimeException unreachable() {
        return new DataAccessResourceFailureException(
                "Failed to borrow DirContext from pool.",
                new CommunicationException("LDAP response read timed out"));
    }
}
