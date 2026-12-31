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
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.jupiter.api.Test;

/** What was read ahead answers only the question for a name, and nothing that asks for more. */
public class ReadAheadSourcesTest {

    private static final Map<String, List<Object>> BY_NAME = Map.of("username", List.of("ann"));
    private static final Map<String, List<Object>> BY_NAME_AND_MORE =
            Map.of("username", List.of("ann"), "sn", List.of("Other"));

    @Test
    public void localAccountsByNameAndAttributeAreNotReadAhead() {
        final ILocalAccountDao accounts = mock(ILocalAccountDao.class);
        final ILocalAccountPerson ann = mock(ILocalAccountPerson.class);
        when(ann.getName()).thenReturn("ann");
        when(accounts.getPeopleByName(anyCollection())).thenReturn(List.of(ann));
        final LocalAccountPersonAttributeDao source = new LocalAccountPersonAttributeDao();
        source.setLocalAccountDao(accounts);
        source.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));
        source.setQueryAttributeMapping(Map.of("username", "username", "sn", "sn"));
        source.setResultAttributeMapping(Map.of("username", "username"));

        try (ReadAhead ahead = ReadAhead.of(List.of("ann"))) {
            assertEquals(
                    Set.of(), source.getPeopleWithMultivaluedAttributes(BY_NAME_AND_MORE, null));
            verify(accounts, never()).getPeopleByName(anyCollection());

            assertEquals(1, source.getPeopleWithMultivaluedAttributes(BY_NAME, null).size());
            verify(accounts).getPeopleByName(List.of("ann"));
        }
    }

    @Test
    public void theUserTableByNameAndAttributeIsNotReadAhead() {
        final Set<IPersonAttributes> answer = Set.of(new NamedPersonImpl("other", Map.of()));
        final IPersonAttributeDao delegate = mock(IPersonAttributeDao.class);
        when(delegate.getPeopleWithMultivaluedAttributes(any(), any())).thenReturn(answer);
        final DataSource dataSource = mock(DataSource.class);
        final UserTablePersonAttributeDao source =
                new UserTablePersonAttributeDao(delegate, dataSource, Set.of("username"));
        source.setUsernameAttributeProvider(new SimpleUsernameAttributeProvider("username"));

        try (ReadAhead ahead = ReadAhead.of(List.of("ann"))) {
            assertEquals(answer, source.getPeopleWithMultivaluedAttributes(BY_NAME_AND_MORE, null));
        }
        verifyNoInteractions(dataSource);
    }
}
