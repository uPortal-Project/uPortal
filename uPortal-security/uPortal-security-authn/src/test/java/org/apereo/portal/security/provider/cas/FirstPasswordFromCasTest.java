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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Collections;
import javax.crypto.Cipher;
import org.apereo.cas.client.authentication.AttributePrincipalImpl;
import org.apereo.cas.client.util.AssertionHolder;
import org.apereo.cas.client.validation.AssertionImpl;
import org.apereo.portal.persondir.support.AdditionalDescriptors;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** The first sign-in after a start, when the portal hasn't read the key for the password yet. */
public class FirstPasswordFromCasTest {
    @TempDir public File folder;

    private final AdditionalDescriptors attributes = new AdditionalDescriptors();
    private ApplicationContextLocator locator;

    @BeforeEach
    @AfterEach
    public void forgetTheKey() {
        for (final String field : new String[] {"key", "cipher", "algorithm"}) {
            ReflectionTestUtils.setField(CasAssertionSecurityContext.class, field, null);
        }
    }

    @AfterEach
    public void tearDown() throws Exception {
        AssertionHolder.clear();
        locator.destroy();
    }

    @Test
    public void theFirstUserAfterAStartGetsThePassword() throws Exception {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        final KeyPair keys = generator.generateKeyPair();
        final File keyFile = Files.createFile(folder.toPath().resolve("private.p8")).toFile();
        Files.write(keyFile.toPath(), keys.getPrivate().getEncoded());
        portal(keyFile);
        final Cipher cipher = Cipher.getInstance("RSA");
        cipher.init(Cipher.ENCRYPT_MODE, keys.getPublic());
        final byte[] encrypted = cipher.doFinal("pässwörd".getBytes(StandardCharsets.UTF_8));
        AssertionHolder.setAssertion(
                new AssertionImpl(
                        new AttributePrincipalImpl(
                                "student",
                                Collections.singletonMap(
                                        "credential",
                                        Base64.getEncoder().encodeToString(encrypted)))));

        new CasAssertionSecurityContext().authenticate();

        assertEquals("pässwörd", attributes.getAttributeValue("password"));
    }

    private void portal(File keyFile) throws Exception {
        final GenericApplicationContext beans = new GenericApplicationContext();
        beans.getBeanFactory()
                .registerSingleton("casCopyAssertionAttributesToUserAttributes", "true");
        beans.getBeanFactory().registerSingleton("decryptCredentialToPassword", "true");
        beans.getBeanFactory()
                .registerSingleton("decryptCredentialToPasswordPrivateKey", keyFile.getPath());
        beans.getBeanFactory().registerSingleton("decryptCredentialToPasswordAlgorithm", "RSA");
        beans.getBeanFactory().registerSingleton("sessionScopeAdditionalDescriptors", attributes);
        beans.refresh();
        locator = new ApplicationContextLocator(beans);
        locator.afterPropertiesSet();
    }
}
