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
package org.apereo.portal.groups.pags.testers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockStatic;

import java.util.Arrays;
import org.apereo.portal.groups.pags.TestPersonAttributesGroupTestDefinition;
import org.apereo.portal.properties.PropertiesManager;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

public class PropertyInvertedRegexTesterTest {

    /** Whether a person with these values passes a test for "phone.*". */
    private static boolean passes(Object... values) {
        try (MockedStatic<PropertiesManager> properties = mockStatic(PropertiesManager.class)) {
            properties
                    .when(() -> PropertiesManager.getProperty("pattern", ""))
                    .thenReturn("phone.*");
            final IPerson person = new PersonImpl();
            person.setAttribute("device", Arrays.asList(values));
            return new PropertyInvertedRegexTester(
                            new TestPersonAttributesGroupTestDefinition("device", "pattern"))
                    .test(person);
        }
    }

    @Test
    public void aPersonPassesIfNoValueMatches() {
        assertEquals(true, passes("laptop"));
        assertEquals(true, passes("laptop", "desktop"));
        assertEquals(false, passes("phone 1"));
        assertEquals(false, passes("phone 1", "phone 2"));
        assertEquals(false, passes("laptop", "phone 1"));
        assertEquals(false, passes("phone 1", "laptop"));
    }
}
