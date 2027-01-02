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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalPasswordServiceImplTest {

    IPortalPasswordService passwordService = new PortalPasswordServiceImpl();

    /** Test that new password encryptions are via SHA256. */
    @Test
    public void testSHAPassword() {
        String encrypted = passwordService.encryptPassword("admin");

        assertTrue(
                "Expected encrypted password to start with '(SHA256)' but was [" + encrypted + "]",
                encrypted.startsWith("(SHA256)"));
        assertTrue(passwordService.validatePassword("admin", encrypted));

        assertFalse(passwordService.validatePassword("bob", encrypted));
    }

    /** Test that validating passwords against the legacy, MD5-encoding of passwords still works. */
    @Test
    public void testLegacyPassword() {
        assertTrue(
                passwordService.validatePassword("admin", "(MD5)PfgN2CNzDOPAociIqa31KrWXuxHTgLMp"));
        assertFalse(
                passwordService.validatePassword("admin", "(MD5)PfgN2CNzDOPAociIqa31KrWXuxHTgLMz"));
    }

    private static final String UPORTAL_6_HASH =
            "{pbkdf2-sha256-600000}00112233445566778899aabbccddeeff7c0123695eb46911838d4c16fa259d7280c59060c6031130b8269b624faacd02";

    /** A site that goes back from uPortal 6 has these for users who signed in there. */
    @Test
    public void testPasswordOfUPortal6() {
        assertTrue(
                passwordService.validatePassword("correct horse battery staple", UPORTAL_6_HASH));
        assertFalse(passwordService.validatePassword("another", UPORTAL_6_HASH));
        assertFalse(passwordService.validatePassword(null, UPORTAL_6_HASH));
    }

    /** Both hashes were made by uPortal 6. */
    @Test
    public void testOtherPasswordsOfUPortal6() {
        assertTrue(
                passwordService.validatePassword(
                        "",
                        "{pbkdf2-sha256-600000}c9df58c5fd6d3b3ae0200bfe077bc7219d2a7686fd8273a705bbe06a7f9d2752a5b444edf3450746c6502361c42a333a"));
        final String hash =
                "{pbkdf2-sha256-700000}4402c0f6538d1a4c8213401a9d0086c19cc5f4c9d6f569178055fb294b4f9400007f194fc1efb9c82718070963e336e3";
        assertTrue(
                passwordService.validatePassword(
                        "Zoe\u0308 \u674e\u5c0f\u9f8d \ud83d\ude00", hash));
        assertTrue(
                passwordService.validatePassword("Zo\u00eb \u674e\u5c0f\u9f8d \ud83d\ude00", hash));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testUnknownFormat() {
        passwordService.validatePassword("admin", "{pbkdf2-sha256-10000001}00");
    }

    /** More than uPortal 6 can be set to. Such a hash would take seconds to check. */
    @Test(expected = IllegalArgumentException.class)
    public void testTooManyIterations() {
        passwordService.validatePassword("admin", "{pbkdf2-sha256-10000001}" + "00".repeat(48));
    }
}
