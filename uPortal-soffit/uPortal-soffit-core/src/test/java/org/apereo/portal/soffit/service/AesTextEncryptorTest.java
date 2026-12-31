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

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.AeadAlgorithm;
import io.jsonwebtoken.security.SecretKeyAlgorithm;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

public class AesTextEncryptorTest {

    /**
     * Made without this class: openssl kdf -keylen 32 -kdfopt digest:SHA512 -kdfopt pass:CHANGEME
     * -kdfopt salt:org.apereo.portal/test -kdfopt iter:220000 PBKDF2
     */
    private static final String KEY =
            "33E920EC621234CEFE779B9F7554962379B521E8FF1969A262C50118A051CF10";

    private final AesTextEncryptor encryptor = new AesTextEncryptor("CHANGEME", "test");

    @Test
    public void aTextComesBack() {
        for (final String text : new String[] {"secret", "Zoë 李小龍 😀", "a.b.c"}) {
            assertEquals(text, encryptor.decrypt(encryptor.encrypt(text)));
        }
    }

    @Test
    public void anEmptyTextIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> encryptor.encrypt(""));
        assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt(""));
    }

    @Test
    public void theFormatIsAJweWithAes256() {
        final String encrypted = encryptor.encrypt("secret");

        final String[] parts = encrypted.split("\\.", -1);
        assertEquals(5, parts.length);
        assertEquals(
                "{\"alg\":\"A256KW\",\"enc\":\"A256GCM\"}",
                new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8));
        assertTrue(AesTextEncryptor.isEncryptedText(encrypted));
        assertNotEquals(encrypted, encryptor.encrypt("secret"));
    }

    /** The portal and a soffit have to make the same key, whatever version they are. */
    @Test
    public void theKeyIsPbkdf2OfThePassword() {
        final SecretKey key = new SecretKeySpec(HexFormat.of().parseHex(KEY), "AES");
        final byte[] text =
                Jwts.parser()
                        .decryptWith(key)
                        .build()
                        .parseEncryptedContent(encryptor.encrypt("secret"))
                        .getPayload();
        assertEquals("secret", new String(text, StandardCharsets.UTF_8));
    }

    @Test
    public void anotherPasswordOrPurposeIsRefused() {
        final String encrypted = encryptor.encrypt("secret");
        for (final AesTextEncryptor other :
                new AesTextEncryptor[] {
                    new AesTextEncryptor("another", "test"),
                    new AesTextEncryptor("CHANGEME", "another")
                }) {
            final IllegalArgumentException e =
                    assertThrows(IllegalArgumentException.class, () -> other.decrypt(encrypted));
            assertEquals("The text can't be decrypted with this password", e.getMessage());
        }
    }

    @Test
    public void aChangedTextIsRefused() {
        final String[] parts = encryptor.encrypt("a longer secret").split("\\.");
        for (int i = 0; i < parts.length; i++) {
            final String[] changed = parts.clone();
            changed[i] = (changed[i].charAt(0) == 'A' ? 'B' : 'A') + changed[i].substring(1);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> encryptor.decrypt(String.join(".", changed)),
                    "part " + i);
        }
    }

    @Test
    public void otherAlgorithmsAreRefused() {
        final SecretKey key = new SecretKeySpec(HexFormat.of().parseHex(KEY), "AES");
        final SecretKeyAlgorithm[] keys = {Jwts.KEY.A256GCMKW, Jwts.KEY.A256KW};
        final AeadAlgorithm[] encryptions = {Jwts.ENC.A256GCM, Jwts.ENC.A128CBC_HS256};
        for (int i = 0; i < keys.length; i++) {
            final String other =
                    Jwts.builder()
                            .content("secret".getBytes(StandardCharsets.UTF_8))
                            .encryptWith(key, keys[i], encryptions[i])
                            .compact();
            assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt(other));
        }
    }

    @Test
    public void otherTextsAreNoJwe() {
        assertFalse(AesTextEncryptor.isEncryptedText("r9uNcs1Bv6Nc0RtaDD/clA=="));
        assertFalse(AesTextEncryptor.isEncryptedText("a.b.c"));
    }
}
