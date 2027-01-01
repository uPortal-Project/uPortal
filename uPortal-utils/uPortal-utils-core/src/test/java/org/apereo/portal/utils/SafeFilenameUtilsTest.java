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
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class SafeFilenameUtilsTest {

    /** Windows refuses these, and the key of a Grouper group has a colon. */
    @Test
    public void charactersThatWindowsRefusesAreReplaced() {
        assertEquals(
                "grouper.test_lab__VIEW",
                SafeFilenameUtils.makeSafeFilename("grouper.test:lab__VIEW"));
        assertEquals("a______b", SafeFilenameUtils.makeSafeFilename("a<>\"?*|b"));
        assertEquals("a.b.c", SafeFilenameUtils.makeSafeFilename("a/b\\c"));
    }

    @Test
    public void usualNamesStay() {
        assertEquals("weather-1.0_(new)", SafeFilenameUtils.makeSafeFilename("weather-1.0_(new)"));
    }

    @Test
    public void aReservedNameGetsAPrefix() {
        assertEquals("uP-con", SafeFilenameUtils.makeSafeFilename("con"));
        assertEquals("console", SafeFilenameUtils.makeSafeFilename("console"));
    }
}
