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
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class ILocalAccountDaoTest {

    /** A site's own implementation from before 6.0 has no getPeopleByName. */
    @Test
    public void readsOneNameAfterTheOtherByDefault() {
        final Map<String, List<ILocalAccountPerson>> stored =
                Map.of(
                        "ann", List.of(mock(ILocalAccountPerson.class)),
                        "bob", List.of(mock(ILocalAccountPerson.class)));
        final ILocalAccountDao dao = mock(ILocalAccountDao.class);
        when(dao.getPeople(any()))
                .thenAnswer(
                        call ->
                                stored.getOrDefault(
                                        ((LocalAccountQuery) call.getArgument(0)).getName(),
                                        List.of()));
        when(dao.getPeopleByName(anyCollection())).thenCallRealMethod();

        assertEquals(
                List.of(stored.get("bob").get(0), stored.get("ann").get(0)),
                dao.getPeopleByName(List.of("bob", "nobody", "ann")));
    }
}
