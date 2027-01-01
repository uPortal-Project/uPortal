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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

public class PersonManagerCurrentUserProviderTest {

    @InjectMocks private PersonManagerCurrentUserProvider personManagerCurrentUserProvider;

    @Mock IPersonManager personManager;

    @Mock IPortalRequestUtils portalRequestUtils;

    @Mock HttpServletRequest httpServletRequest;

    @Mock IPerson person;

    @BeforeEach
    public void setup() throws Exception {
        MockitoAnnotations.initMocks(this);
        when(portalRequestUtils.getCurrentPortalRequest()).thenReturn(httpServletRequest);
        when(person.getID()).thenReturn(1010);
        when(person.getFullName()).thenReturn("John Doe");
        when(person.getUserName()).thenReturn("John1");
        when(personManager.getPerson(httpServletRequest)).thenReturn(person);
    }

    @Test
    public void testGetCurrentUserName() {
        String userName = personManagerCurrentUserProvider.getCurrentUserName();
        assertNotNull(userName);
        assertEquals(userName, "John1");
    }
}
