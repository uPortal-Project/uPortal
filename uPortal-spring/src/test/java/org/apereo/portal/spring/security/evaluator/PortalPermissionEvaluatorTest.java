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
package org.apereo.portal.spring.security.evaluator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;

public class PortalPermissionEvaluatorTest {

    /** A controller answers null for an entity that doesn't exist. */
    @Test
    public void nobodyMayViewWhatDoesNotExist() {
        final UserDetails user = mock(UserDetails.class);
        when(user.getUsername()).thenReturn("jdoe");
        final Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(user);
        final AuthorizationServiceFacade facade = mock(AuthorizationServiceFacade.class);

        try (MockedStatic<AuthorizationServiceFacade> facades =
                mockStatic(AuthorizationServiceFacade.class)) {
            facades.when(AuthorizationServiceFacade::instance).thenReturn(facade);

            assertFalse(
                    new PortalPermissionEvaluator().hasPermission(authentication, null, "VIEW"));
        }
        verify(facade).newPrincipal("jdoe", IPerson.class);
    }
}
