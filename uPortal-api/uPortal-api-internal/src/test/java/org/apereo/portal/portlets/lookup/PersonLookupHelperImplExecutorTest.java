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
package org.apereo.portal.portlets.lookup;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** The person search thread pool must not outlive the Spring context that owns the helper. */
public class PersonLookupHelperImplExecutorTest {

    private static final int SEARCH_RESULTS = 3;

    private AnnotationConfigApplicationContext context;
    private ThreadRecordingPersonLookupHelper helper;

    @BeforeEach
    public void setUp() {
        final Set<PersonAttributes> people = new HashSet<>();
        for (int i = 0; i < SEARCH_RESULTS; i++) {
            final Map<String, List<Object>> attributes =
                    Collections.singletonMap(
                            "displayName", Collections.<Object>singletonList("User " + i));
            people.add(new SimplePersonAttributes("user" + i, attributes));
        }
        final PersonAttributeSource personAttributeDao = mock(PersonAttributeSource.class);
        when(personAttributeDao.search(anyMap())).thenReturn(PeopleFound.all(people));

        context = new AnnotationConfigApplicationContext();
        context.registerBeanDefinition(
                "personLookupHelper",
                BeanDefinitionBuilder.genericBeanDefinition(ThreadRecordingPersonLookupHelper.class)
                        .addPropertyValue("personAttributeDao", personAttributeDao)
                        .getBeanDefinition());
        context.refresh();
        helper = context.getBean(ThreadRecordingPersonLookupHelper.class);

        final List<PersonAttributes> results =
                helper.searchForPeople(
                        mock(IPerson.class), Collections.<String, Object>singletonMap("sn", "x"));
        assertEquals(SEARCH_RESULTS, results.size());
        assertFalse(helper.workerThreads.isEmpty());
    }

    @AfterEach
    public void tearDown() {
        context.close();
    }

    @Test
    public void testClosingContextStopsSearchThreads() throws InterruptedException {
        context.close();

        for (Thread thread : helper.workerThreads) {
            thread.join(5000);
            assertFalse(thread.isAlive(), thread.getName() + " is still running");
        }
    }

    @Test
    public void testSearchThreadsHaveMeaningfulNames() {
        for (Thread thread : helper.workerThreads) {
            assertTrue(thread.getName().startsWith("uP-PersonLookup-"), thread.getName());
        }
    }

    /** Records the threads that run the per-person visibility checks. */
    public static class ThreadRecordingPersonLookupHelper extends PersonLookupHelperImpl {
        final Set<Thread> workerThreads = ConcurrentHashMap.newKeySet();

        @Override
        protected IAuthorizationPrincipal getPrincipalForUser(IPerson person) {
            return mock(IAuthorizationPrincipal.class);
        }

        @Override
        protected Set<String> getPermittedAttributes(IAuthorizationPrincipal principal) {
            return Collections.singleton("sn");
        }

        @Override
        protected PersonAttributes getVisiblePerson(
                IAuthorizationPrincipal principal,
                PersonAttributes person,
                Set<String> generallyPermittedAttributes) {
            workerThreads.add(Thread.currentThread());
            return person;
        }
    }
}
