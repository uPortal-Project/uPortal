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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpSession;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

public class IdentitySwapperManagerImplTest {

    private final HttpSession session = new MockHttpSession();
    private final IdentitySwapperManagerImpl manager = new IdentitySwapperManagerImpl();

    @BeforeEach
    public void setUp() {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.IMPERSONATE_USER_ACTIVITY,
                        "staff-lo"))
                .thenReturn(true);
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("amy", IPerson.class)).thenReturn(principal);
        manager.setAuthorizationService(authorizationService);
    }

    @Test
    public void preparesTheSessionForTheNextSignIn() {
        manager.impersonateUser(session, "amy", "staff-lo");

        assertEquals("staff-lo", manager.getTargetUsername(session));
        assertEquals("default", manager.getTargetProfile(session));
        // The sign-in sets this one
        assertNull(manager.getOriginalUsername(session));
    }

    @Test
    public void signsInWithTheChosenProfile() {
        manager.impersonateUser(session, "amy", "staff-lo", "mobileDefault");

        assertEquals("staff-lo", manager.getTargetUsername(session));
        assertEquals("mobileDefault", manager.getTargetProfile(session));
    }

    @Test
    public void keepsTheIdOfTheOriginalUser() {
        assertNull(manager.getOriginalUserId(session));
        manager.setOriginalUserId(session, 7);
        assertEquals(Integer.valueOf(7), manager.getOriginalUserId(session));
    }

    @Test
    public void refusesATargetWithoutPermission() {
        assertThrows(
                RuntimeAuthorizationException.class,
                () -> manager.impersonateUser(session, "amy", "admin"));
        assertThrows(
                RuntimeAuthorizationException.class,
                () -> manager.impersonateUser(session, "amy", "admin", "mobileDefault"));

        assertEquals(Collections.emptyList(), Collections.list(session.getAttributeNames()));
    }
}
