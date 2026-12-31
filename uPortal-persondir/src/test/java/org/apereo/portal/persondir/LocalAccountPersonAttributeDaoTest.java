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
package org.apereo.portal.persondir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PeopleFound;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class LocalAccountPersonAttributeDaoTest {

    private static final List<List<Object>> WITHOUT_TEXT =
            List.of(List.of(), Collections.singletonList(null), List.of(""), List.of(" "));

    private final ILocalAccountDao accounts = mock(ILocalAccountDao.class);
    private final LocalAccountPersonAttributeDao source = new LocalAccountPersonAttributeDao();

    @BeforeEach
    public void setUp() {
        final ILocalAccountPerson ann = mock(ILocalAccountPerson.class);
        when(ann.getName()).thenReturn("ann");
        when(accounts.getPeople(any())).thenReturn(List.of(ann));
        source.setLocalAccountDao(accounts);
    }

    @Test
    public void aSearchLeavesOutValuesWithoutText() {
        for (final List<Object> none : WITHOUT_TEXT) {
            search(
                    Map.of(
                            "username",
                            none,
                            "givenName",
                            none,
                            "sn",
                            Arrays.asList(null, " ", "O")));
        }
        verify(accounts, times(WITHOUT_TEXT.size()))
                .getPeople(
                        argThat(
                                query ->
                                        query.getName() == null
                                                && query.getAttributes()
                                                        .equals(Map.of("sn", List.of("O")))));

        search(Map.of("username", Arrays.asList(null, "ann"), "sn", List.of()));
        verify(accounts)
                .getPeople(
                        argThat(
                                query ->
                                        "ann".equals(query.getName())
                                                && query.getAttributes().isEmpty()));
    }

    private void search(Map<String, List<Object>> query) {
        assertEquals(1, source.search(query).people().size());
    }

    @Test
    public void aSearchWithoutAnyTextFindsNobody() {
        for (final List<Object> none : WITHOUT_TEXT) {
            assertEquals(PeopleFound.nobody(), source.search(Map.of("username", none, "sn", none)));
        }
        verify(accounts, never()).getPeople(any());
    }
}
