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
package org.apereo.portal.ldap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import com.unboundid.ldap.sdk.Attribute;
import com.unboundid.ldap.sdk.Entry;
import java.util.HashMap;
import java.util.Map;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.provider.SimpleLdapSecurityContextFactory;
import org.apereo.portal.utils.PortalApplicationContextLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;

/**
 * The sign-in that checks a password against an LDAP directory by binding as the user
 * (SimpleLdapSecurityContext). It uses the directory wired in ldapContext.xml and an in-memory
 * directory server, so the real search and bind run.
 */
public class SimpleLdapSecurityContextTest {

    private InMemoryDirectoryServer directory;
    private GenericXmlApplicationContext context;
    private MockedStatic<PortalApplicationContextLocator> locator;

    @BeforeEach
    public void setUp() throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addAdditionalBindCredentials("cn=portal", "portal");
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add(
                "dn: ou=people,dc=example,dc=edu", "objectClass: organizationalUnit", "ou: people");
        person("student", "Steven", "Student", "student-pw");
        person("accented", "Zoë", "Müller", "pässwörd-学生");
        directory.startListening();

        context = ldapContext(directory.getListenPort());
        locator = mockStatic(PortalApplicationContextLocator.class);
        locator.when(PortalApplicationContextLocator::getApplicationContext).thenReturn(context);
    }

    @AfterEach
    public void tearDown() {
        if (locator != null) {
            locator.close();
        }
        if (context != null) {
            context.close();
        }
        if (directory != null) {
            directory.shutDown(true);
        }
    }

    @Test
    public void theRightPasswordSignsTheUserIn() {
        assertTrue(signIn("student", "student-pw"));
    }

    @Test
    public void aWrongPasswordIsRefused() {
        assertFalse(signIn("student", "not-the-password"));
    }

    @Test
    public void anUnknownUserIsRefused() {
        assertFalse(signIn("nobody", "any-password"));
    }

    @Test
    public void anEmptyPasswordIsRefused() {
        assertFalse(signIn("student", ""));
    }

    @Test
    public void aBlankPasswordIsRefused() {
        assertFalse(signIn("student", "   "));
    }

    @Test
    public void theUserNameIsNotCaseSensitive() {
        assertTrue(signIn("STUDENT", "student-pw"));
    }

    @Test
    public void aPasswordWithAccentsAndOtherScriptsWorks() {
        assertTrue(signIn("accented", "pässwörd-学生"));
    }

    @Test
    public void theFullNameComesFromTheDirectory() {
        final ISecurityContext securityContext = authenticate("student", "student-pw");
        assertTrue(securityContext.isAuthenticated());
        assertEquals("Steven Student", securityContext.getPrincipal().getFullName());
    }

    /** The user name is stored in lower case, because the directory matches it either way. */
    @Test
    public void theStoredUserNameIsLowerCase() {
        final ISecurityContext securityContext = authenticate("STUDENT", "student-pw");
        assertEquals("student", securityContext.getPrincipal().getUID());
    }

    private boolean signIn(String username, String password) {
        return authenticate(username, password).isAuthenticated();
    }

    private ISecurityContext authenticate(String username, String password) {
        final ISecurityContext securityContext =
                new SimpleLdapSecurityContextFactory().getSecurityContext();
        securityContext.getPrincipalInstance().setUID(username);
        securityContext.getOpaqueCredentialsInstance().setCredentials(password);
        securityContext.authenticate();
        return securityContext;
    }

    private void person(String uid, String givenName, String sn, String password) throws Exception {
        directory.add(
                new Entry(
                        "uid=" + uid + ",ou=people,dc=example,dc=edu",
                        new Attribute("objectClass", "inetOrgPerson"),
                        new Attribute("uid", uid),
                        new Attribute("cn", givenName + " " + sn),
                        new Attribute("givenName", givenName),
                        new Attribute("sn", sn),
                        new Attribute("userPassword", password)));
    }

    private static GenericXmlApplicationContext ldapContext(int port) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("ldap.defaultLdapContext.url", "ldap://localhost:" + port);
        properties.put("ldap.defaultLdapContext.baseDn", "dc=example,dc=edu");
        properties.put("ldap.defaultLdapContext.user", "cn=portal");
        properties.put("ldap.defaultLdapContext.password", "portal");
        final GenericXmlApplicationContext context = new GenericXmlApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("test", properties));
        context.registerBean(PropertySourcesPlaceholderConfigurer.class);
        context.load("classpath:/properties/contexts/ldapContext.xml");
        context.refresh();
        return context;
    }
}
