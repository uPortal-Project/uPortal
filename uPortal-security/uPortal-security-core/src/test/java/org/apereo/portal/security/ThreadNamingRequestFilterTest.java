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
package org.apereo.portal.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The log names the user of a request by its thread, and never the user of an earlier one. */
public class ThreadNamingRequestFilterTest {

    private final IPersonManager people = mock(IPersonManager.class);
    private final IPerson person = mock(IPerson.class);
    private final ThreadNamingRequestFilter filter = new ThreadNamingRequestFilter();
    private final String nameBefore = Thread.currentThread().getName();
    private String nameDuring;

    @BeforeEach
    public void setUp() {
        Thread.currentThread().setName("http-1");
        filter.setPersonManager(people);
        when(people.getPerson(any(HttpServletRequest.class))).thenReturn(person);
        when(person.getUserName()).thenReturn("student");
    }

    @AfterEach
    public void restoreName() {
        Thread.currentThread().setName(nameBefore);
    }

    private static String name() {
        return Thread.currentThread().getName();
    }

    private void send(FilterChain chain) throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);
    }

    @Test
    public void theThreadHasTheNameOfTheUserDuringTheRequest() throws Exception {
        send((request, response) -> nameDuring = name());
        assertEquals("http-1-student", nameDuring);
        assertEquals("http-1", name());
    }

    @Test
    public void theNameIsRemovedAfterAFailureToo() {
        assertThrows(
                ServletException.class,
                () ->
                        send(
                                (request, response) -> {
                                    throw new ServletException("broken");
                                }));
        assertEquals("http-1", name());
    }

    @Test
    public void aSignInChangesTheNameForTheRestOfTheRequest() throws Exception {
        when(person.getUserName()).thenReturn("guest");
        send(
                (request, response) -> {
                    filter.updateCurrentUsername("student");
                    nameDuring = name();
                });
        assertEquals("http-1-student", nameDuring);
        assertEquals("http-1", name());
    }

    @Test
    public void aSignInOutsideARequestChangesNothing() throws Exception {
        send((request, response) -> {});
        filter.updateCurrentUsername("student");
        assertEquals("http-1", name());
    }

    @Test
    public void withoutAPersonTheNameStays() throws Exception {
        when(people.getPerson(any(HttpServletRequest.class))).thenReturn(null);
        send((request, response) -> nameDuring = name());
        assertEquals("http-1", nameDuring);
    }
}
