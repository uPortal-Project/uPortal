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

import static java.nio.charset.StandardCharsets.UTF_8;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import java.security.GeneralSecurityException;
import java.text.Normalizer;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.lang3.Validate;

/**
 * Encrypts a text with AES-256-GCM. The result is a JWE (RFC 7516) in its compact form, with the
 * algorithms {@code A256KW} and {@code A256GCM}: each text has a random key of its own, which is
 * wrapped with the key made from the password. A changed text is refused.
 *
 * <p>The key comes from the password through PBKDF2 with HMAC-SHA-512, once for each instance. Both
 * sides have to get the same key without an exchange, so the salt is fixed. It names what the key
 * is for, and the same password makes another key for another purpose.
 *
 * <p>An instance is safe for use by several threads.
 *
 * @since 6.0
 */
public final class AesTextEncryptor {

    /** The number that OWASP advises for HMAC-SHA-512. */
    private static final int ITERATIONS = 220_000;

    private static final int KEY_BITS = 256;

    private final SecretKey key;
    private final JwtParser parser;

    /**
     * @param purpose what the texts are, such as {@code soffit-jwt}. A change makes another key
     */
    public AesTextEncryptor(String password, String purpose) {
        this.key = key(Validate.notEmpty(password), Validate.notEmpty(purpose));
        this.parser =
                Jwts.parser()
                        .key()
                        .clear()
                        .add(Jwts.KEY.A256KW)
                        .and()
                        .enc()
                        .clear()
                        .add(Jwts.ENC.A256GCM)
                        .and()
                        .decryptWith(key)
                        .build();
    }

    private static SecretKey key(String password, String purpose) {
        final PBEKeySpec spec =
                new PBEKeySpec(
                        // An accented letter may be typed as one character or as two
                        Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(),
                        ("org.apereo.portal/" + purpose).getBytes(UTF_8),
                        ITERATIONS,
                        KEY_BITS);
        try {
            final byte[] bytes =
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
                            .generateSecret(spec)
                            .getEncoded();
            return new SecretKeySpec(bytes, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The key can't be made", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Whether this is a JWE. The Base64 text of {@link PasswordBasedTextEncryptor} has no dots. */
    public static boolean isEncryptedText(String text) {
        return text.chars().filter(c -> c == '.').count() == 4;
    }

    /**
     * @param text not empty
     */
    public String encrypt(String text) {
        return Jwts.builder()
                .content(Validate.notEmpty(text).getBytes(UTF_8))
                .encryptWith(key, Jwts.KEY.A256KW, Jwts.ENC.A256GCM)
                .compact();
    }

    /**
     * @throws IllegalArgumentException if the text wasn't encrypted with this password for this
     *     purpose, or was changed. The message has neither the text nor the password.
     */
    public String decrypt(String encrypted) {
        try {
            return new String(parser.parseEncryptedContent(encrypted).getPayload(), UTF_8);
        } catch (JwtException e) {
            throw new IllegalArgumentException("The text can't be decrypted with this password", e);
        }
    }
}
