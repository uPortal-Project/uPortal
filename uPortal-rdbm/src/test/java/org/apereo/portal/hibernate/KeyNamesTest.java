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
package org.apereo.portal.hibernate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class KeyNamesTest {

    @Test
    public void theNameHasTheTableAndTheColumns() {
        assertEquals(
                "UK_UP_MESSAGE__CODE_LOCALE",
                KeyNames.name("UK_", "UP_MESSAGE", List.of("CODE", "LOCALE")));
    }

    @Test
    public void columnOrderDoesNotMatter() {
        assertEquals(
                KeyNames.name("UK_", "T", List.of("A", "B")),
                KeyNames.name("UK_", "T", List.of("B", "A")));
    }

    @Test
    public void aLongNameIsCutAndStaysDistinct() {
        final String table = "T".repeat(50);
        final String first = KeyNames.name("FK_", table, List.of("OWNER_ID_1"));
        final String second = KeyNames.name("FK_", table, List.of("OWNER_ID_2"));

        assertEquals(KeyNames.MAX_LENGTH, first.length());
        assertTrue(first, first.startsWith("FK_" + table + "_"));
        assertNotEquals(first, second);
    }

    @Test
    public void aNameOfTheFullLengthIsKept() {
        final String table = "T".repeat(57);
        assertEquals("FK_" + table + "__C", KeyNames.name("FK_", table, List.of("C")));
    }
}
