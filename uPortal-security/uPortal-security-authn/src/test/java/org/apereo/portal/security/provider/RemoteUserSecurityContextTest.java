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
package org.apereo.portal.security.provider;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;

/** The part of the security context chain that signs in the user of the web server. */
public class RemoteUserSecurityContextTest {

    private static final String ENABLED =
            "org.apereo.portal.security.provider.RemoteUserSecurityContextFactory.enabled";

    @Test
    public void userIsAuthenticated() throws Exception {
        final RemoteUserSecurityContext context = authenticate("jdoe");

        assertTrue(context.isAuthenticated());
        assertEquals("jdoe", context.getPrincipal().getUID());
    }

    @Test
    public void noUserIsNotAuthenticated() throws Exception {
        assertNotAuthenticated(authenticate(null));
    }

    /** The user name is used as the web server gives it: a site may use scoped names. */
    @Test
    public void userNameIsNotChanged() throws Exception {
        assertEquals(
                "Zoë.M@example.edu", authenticate("Zoë.M@example.edu").getPrincipal().getUID());
    }

    /** A user name from the request, such as from a login form, can't stand in for the user. */
    @Test
    public void anotherUserNameInThePrincipalIsNotAuthenticated() throws Exception {
        final RemoteUserSecurityContext context = new RemoteUserSecurityContext("jdoe");
        context.getPrincipalInstance().setUID("admin");
        context.authenticate();

        assertNotAuthenticated(context);
    }

    @Test
    public void factoryIsOffUnlessTheSiteTurnsItOn() {
        assertFalse(factory(Map.of()).isEnabled());
        assertFalse(factory(Map.of(ENABLED, "false")).isEnabled());
        assertTrue(factory(Map.of(ENABLED, "true")).isEnabled());
    }

    /** The factory's context has no user of its own. */
    @Test
    public void contextOfTheFactoryHasNoUser() throws Exception {
        final RemoteUserSecurityContext context =
                (RemoteUserSecurityContext) factory(Map.of(ENABLED, "true")).getSecurityContext();
        context.authenticate();
        assertNotAuthenticated(context);
    }

    private static RemoteUserSecurityContext authenticate(String remoteUser) throws Exception {
        final RemoteUserSecurityContext context = new RemoteUserSecurityContext();
        context.setRemoteUser(remoteUser);
        context.authenticate();
        return context;
    }

    private static void assertNotAuthenticated(RemoteUserSecurityContext context) {
        assertFalse(context.isAuthenticated());
        assertNull(context.getPrincipal());
    }

    /** The factory as the portal's Spring context sets it up from the portal's properties. */
    private static RemoteUserSecurityContextFactory factory(Map<String, Object> properties) {
        try (AnnotationConfigApplicationContext spring = new AnnotationConfigApplicationContext()) {
            spring.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("portal", properties));
            spring.register(
                    PropertySourcesPlaceholderConfigurer.class,
                    RemoteUserSecurityContextFactory.class);
            spring.refresh();
            return spring.getBean(RemoteUserSecurityContextFactory.class);
        }
    }
}
