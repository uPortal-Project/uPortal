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
package org.apereo.portal.soffit.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

public class SoffitApiAuthenticationManagerTest {

    private final SoffitApiAuthenticationManager manager = new SoffitApiAuthenticationManager();

    @Test
    public void theUserOfTheTokenIsSignedInWithItsGroups() {
        final Authentication result =
                manager.authenticate(
                        unauthenticated(
                                new SoffitApiUserDetails("student", Arrays.asList("Students"))));

        assertTrue(result.isAuthenticated());
        assertEquals("student", result.getName());
        assertEquals(1, result.getAuthorities().size());
    }

    @Test
    public void anotherKindOfPrincipalIsRefused() {
        for (Object principal : new Object[] {"student", null}) {
            assertThrows(
                    BadCredentialsException.class,
                    () -> manager.authenticate(unauthenticated(principal)));
        }
    }

    @Test
    public void aUserWithoutANameIsRefused() {
        assertThrows(
                BadCredentialsException.class,
                () ->
                        manager.authenticate(
                                unauthenticated(
                                        new SoffitApiUserDetails("", Collections.emptyList()))));
    }

    private static Authentication unauthenticated(Object principal) {
        return new UsernamePasswordAuthenticationToken(principal, "N/A");
    }
}
