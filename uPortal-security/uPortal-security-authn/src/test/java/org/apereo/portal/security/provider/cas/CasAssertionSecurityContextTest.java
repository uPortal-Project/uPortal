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
package org.apereo.portal.security.provider.cas;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Cipher;
import org.apereo.cas.client.authentication.AttributePrincipal;
import org.apereo.cas.client.authentication.AttributePrincipalImpl;
import org.apereo.cas.client.util.AssertionHolder;
import org.apereo.cas.client.validation.AssertionImpl;
import org.apereo.portal.persondir.support.AdditionalDescriptors;
import org.apereo.portal.persondir.support.IAdditionalDescriptors;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Who is signed in after CAS has validated a ticket, and which attributes the user gets. The CAS
 * client's own classes hold the validated ticket, as in the portal.
 */
public class CasAssertionSecurityContextTest {
    @ClassRule public static final TemporaryFolder FOLDER = new TemporaryFolder();

    /** One for all tests, because the context keeps the first key it reads */
    private static KeyPair keys;

    private static File keyFile;

    private final IAdditionalDescriptors sessionAttributes = new AdditionalDescriptors();
    private GenericApplicationContext beans;
    private ApplicationContextLocator locator;

    @BeforeClass
    public static void createKey() throws Exception {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        keyFile = FOLDER.newFile("private.p8");
        Files.write(keyFile.toPath(), keys.getPrivate().getEncoded());
    }

    @Before
    public void setUp() throws Exception {
        portal(true, false);
    }

    @After
    public void tearDown() throws Exception {
        AssertionHolder.clear();
        locator.destroy();
        beans.close();
    }

    @Test
    public void theUserThatCasNamesIsSignedIn() {
        validated("zoë.student", Collections.emptyMap());
        final ISecurityContext context = new CasAssertionSecurityContext();

        context.authenticate();

        assertTrue(context.isAuthenticated());
        assertEquals("zoë.student", context.getPrincipal().getUID());
    }

    @Test
    public void nobodyIsSignedInWithoutAValidatedTicket() {
        final ISecurityContext context = new CasAssertionSecurityContext();
        context.getPrincipalInstance().setUID("admin");

        context.authenticate();

        assertFalse(context.isAuthenticated());
        assertNull(context.getPrincipal());
    }

    /** A user name in the request must not win over the one from CAS */
    @Test
    public void aTicketOfOneUserDoesNotSignInAnother() {
        validated("student", Collections.emptyMap());
        final ISecurityContext context = new CasAssertionSecurityContext();
        context.getPrincipalInstance().setUID("admin");

        assertThrows(IllegalStateException.class, context::authenticate);

        assertFalse(context.isAuthenticated());
        assertNull(context.getPrincipal());
    }

    @Test
    public void attributesOfCasBecomeUserAttributes() {
        final Map<String, Object> attributes = new HashMap<>();
        attributes.put("displayName", "Zoë Müller 学生");
        attributes.put("eduPersonAffiliation", Arrays.asList("student", "member"));
        validated("student", attributes);

        new CasAssertionSecurityContext().authenticate();

        assertEquals(
                Collections.singletonList("Zoë Müller 学生"),
                sessionAttributes.getAttributeValues("displayName"));
        assertEquals(
                Arrays.asList("student", "member"),
                sessionAttributes.getAttributeValues("eduPersonAffiliation"));
    }

    @Test
    public void attributesOfCasAreLeftOutWhenTheSettingIsOff() throws Exception {
        locator.destroy();
        beans.close();
        portal(false, false);
        validated("student", Collections.singletonMap("displayName", "Zoë"));
        final ISecurityContext context = new CasAssertionSecurityContext();

        context.authenticate();

        assertTrue(context.isAuthenticated());
        assertEquals(Collections.emptyMap(), sessionAttributes.getAttributes());
    }

    @Test
    public void theEncryptedPasswordOfCasBecomesThePasswordAttribute() throws Exception {
        locator.destroy();
        beans.close();
        portal(true, true);
        readKey();
        validated("student", Collections.singletonMap("credential", encrypted("pässwörd")));

        new CasAssertionSecurityContext().authenticate();

        assertEquals("pässwörd", sessionAttributes.getAttributeValue("password"));
    }

    @Test
    public void aPasswordThatCannotBeDecryptedDoesNotStopTheSignIn() throws Exception {
        locator.destroy();
        beans.close();
        portal(true, true);
        readKey();
        validated("student", Collections.singletonMap("credential", "bm90IGVuY3J5cHRlZA=="));
        final ISecurityContext context = new CasAssertionSecurityContext();

        context.authenticate();

        assertTrue(context.isAuthenticated());
        assertNull(sessionAttributes.getAttributeValue("password"));
    }

    @Test
    public void aPortletGetsAProxyTicketOnlyForAUserOfCas() throws Exception {
        final CasAssertionSecurityContext context = new CasAssertionSecurityContext();
        context.authenticate();
        assertNull(context.getCasServiceToken("https://mail.example.edu/"));

        AssertionHolder.setAssertion(new AssertionImpl(new TicketPrincipal("student")));
        context.authenticate();

        assertEquals(
                "PT for https://mail.example.edu/",
                context.getCasServiceToken("https://mail.example.edu/"));
        final CasProxyTicketAcquisitionException refused =
                assertThrows(
                        CasProxyTicketAcquisitionException.class,
                        () -> context.getCasServiceToken("https://refused.example.edu/"));
        assertEquals("https://refused.example.edu/", refused.getService());
        assertEquals("student", refused.getPrincipal().getName());
    }

    /** A session that is stored outside Tomcat, as in Redis, holds the context */
    @Test
    public void theUserIsStillSignedInAfterTheSessionWasStored() throws Exception {
        AssertionHolder.setAssertion(new AssertionImpl(new TicketPrincipal("student")));
        final CasAssertionSecurityContext context = new CasAssertionSecurityContext();
        context.authenticate();

        final ByteArrayOutputStream stored = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(stored)) {
            out.writeObject(context);
        }
        final CasAssertionSecurityContext restored;
        try (ObjectInputStream in =
                new ObjectInputStream(new ByteArrayInputStream(stored.toByteArray()))) {
            restored = (CasAssertionSecurityContext) in.readObject();
        }

        assertTrue(restored.isAuthenticated());
        assertEquals("student", restored.getPrincipal().getUID());
        assertEquals(
                "PT for https://mail.example.edu/",
                restored.getCasServiceToken("https://mail.example.edu/"));
    }

    /** Reads the key and the algorithm, which are static, with the settings of this test. */
    private static void readKey() {
        new CasAssertionSecurityContext();
    }

    private static void validated(String user, Map<String, Object> attributes) {
        AssertionHolder.setAssertion(
                new AssertionImpl(new AttributePrincipalImpl(user, attributes)));
    }

    private static String encrypted(String password) throws Exception {
        final Cipher cipher = Cipher.getInstance("RSA");
        cipher.init(Cipher.ENCRYPT_MODE, keys.getPublic());
        return Base64.getEncoder().encodeToString(cipher.doFinal(password.getBytes(UTF_8)));
    }

    /** The beans that securityContext.xml and PersonDirectoryConfiguration declare */
    private void portal(boolean copyAttributes, boolean decryptPassword) throws Exception {
        beans = new GenericApplicationContext();
        setting("casCopyAssertionAttributesToUserAttributes", copyAttributes);
        setting("decryptCredentialToPassword", decryptPassword);
        setting("decryptCredentialToPasswordPrivateKey", keyFile);
        setting("decryptCredentialToPasswordAlgorithm", "RSA");
        beans.getBeanFactory()
                .registerSingleton("sessionScopeAdditionalDescriptors", sessionAttributes);
        beans.refresh();
        locator = new ApplicationContextLocator(beans);
        locator.afterPropertiesSet();
    }

    private void setting(String bean, Object value) {
        beans.getBeanFactory().registerSingleton(bean, value.toString());
    }

    /** A user for whom CAS gives a proxy ticket to every service but one */
    private static final class TicketPrincipal extends AttributePrincipalImpl
            implements AttributePrincipal {
        TicketPrincipal(String name) {
            super(name);
        }

        @Override
        public String getProxyTicketFor(String service) {
            return service.contains("refused") ? null : "PT for " + service;
        }
    }
}
