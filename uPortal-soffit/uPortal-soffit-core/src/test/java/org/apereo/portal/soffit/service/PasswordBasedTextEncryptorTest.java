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
package org.apereo.portal.soffit.service;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.security.Provider;
import java.util.Arrays;
import java.util.Base64;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Reads and writes the format of jasypt 1.9.3, checked on values that jasypt made. */
public class PasswordBasedTextEncryptorTest {

    private static final String[] TEXTS = {"short", "empty", "block", "unicode", "jwt"};

    private final Properties made = new Properties();

    @BeforeEach
    public void load() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("jasypt-texts.properties")) {
            made.load(in);
        }
    }

    private PasswordBasedTextEncryptor encryptor(String kind, String key) throws Exception {
        final PasswordBasedTextEncryptor encryptor = new PasswordBasedTextEncryptor();
        encryptor.setPassword(made.getProperty("key." + key));
        if (kind.equals("aes")) {
            // The example in securityContext.xml
            encryptor.setAlgorithm("PBEWITHSHA256AND128BITAES-CBC-BC");
            encryptor.setProvider(
                    (Provider)
                            Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider")
                                    .getDeclaredConstructor()
                                    .newInstance());
        } else if (kind.equals("tripledes")) {
            encryptor.setAlgorithm("PBEWithMD5AndTripleDES");
            encryptor.setKeyObtentionIterations(5000);
        }
        return encryptor;
    }

    /** With the same salt, both make the same text, so jasypt also reads what this class writes. */
    private void assertSameFormat(String kind, String key, String text, int saltLength)
            throws Exception {
        final String name = kind + "." + key + "." + text;
        final String encrypted = made.getProperty(name);
        final String plain = made.getProperty("text." + text);
        final PasswordBasedTextEncryptor encryptor = encryptor(kind, key);
        assertEquals(plain, encryptor.decrypt(encrypted), name);
        final byte[] salt = Arrays.copyOf(Base64.getDecoder().decode(encrypted), saltLength);
        assertEquals(encrypted, encryptor.encrypt(plain, salt), name);
        assertEquals(plain, encryptor.decrypt(encryptor.encrypt(plain)), name);
    }

    @Test
    public void theDefaultsAreThoseOfJasypt() throws Exception {
        for (final String text : TEXTS) {
            assertSameFormat("standard", "plain", text, 8);
            assertSameFormat("basic", "plain", text, 8);
        }
    }

    @Test
    public void anotherAlgorithmAndNumberOfIterations() throws Exception {
        for (final String text : TEXTS) {
            assertSameFormat("tripledes", "plain", text, 8);
        }
    }

    @Test
    public void anotherProviderWithLongerBlocks() throws Exception {
        for (final String text : TEXTS) {
            assertSameFormat("aes", "plain", text, 16);
        }
        assertSameFormat("aes", "accented", "short", 16);
        assertSameFormat("aes", "decomposed", "short", 16);
    }

    @Test
    public void lineBreaksInAnEncryptedTextAreSkipped() throws Exception {
        final String encrypted = made.getProperty("standard.plain.jwt");
        assertEquals(
                made.getProperty("text.jwt"),
                encryptor("standard", "plain")
                        .decrypt(encrypted.substring(0, 76) + "\r\n" + encrypted.substring(76)));
    }

    @Test
    public void hexadecimalOutputIsRefusedByName() {
        final PasswordBasedTextEncryptor encryptor = new PasswordBasedTextEncryptor();
        encryptor.setStringOutputType("base64");
        final IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> encryptor.setStringOutputType("hexadecimal"));
        assertTrue(e.getMessage().startsWith("stringOutputType "), e.getMessage());
    }

    @Test
    public void nullStaysNull() throws Exception {
        assertNull(encryptor("standard", "plain").encrypt(null));
        assertNull(encryptor("standard", "plain").decrypt(null));
    }

    @Test
    public void aTextOfAnotherKeyIsRefusedWithoutShowingEither() {
        final PasswordBasedTextEncryptor encryptor = new PasswordBasedTextEncryptor();
        encryptor.setPassword("another key");
        final String encrypted = made.getProperty("standard.plain.short");
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt(encrypted));
        assertFalse(e.toString().contains(encrypted), e.toString());
        assertFalse(e.toString().contains("another key"), e.toString());
        assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt("c2hvcnQ="));
        assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt(""));
    }
}
