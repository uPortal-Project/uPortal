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
package org.apereo.portal.spring.context.support;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apereo.portal.spring.context.support.PortalPropertySourcesPlaceholderConfigurer.JAYSYPT_ENCRYPTION_KEY_VARIABLE;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.Password;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.text.Normalizer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;
import org.apereo.portal.soffit.service.AesTextEncryptor;
import org.apereo.portal.soffit.service.PasswordBasedTextEncryptor;

/**
 * Encrypts and decrypts single property values for {@link EncryptedProperties}. A new value is a
 * JWE (RFC 7516) with the algorithms {@code PBES2-HS512+A256KW} and {@code A256GCM}: AES-256 with a
 * key made from the password through PBKDF2, with a random salt in each value. A value in the
 * format of jasypt can still be read.
 *
 * <p>Its {@link #main} asks for a value and encrypts it. The key is in the environment variable
 * {@code UP_JASYPT_KEY}:
 *
 * <pre>
 * java -cp "WEB-INF/lib/*" \
 *     org.apereo.portal.spring.context.support.PropertyEncryptor
 * </pre>
 *
 * @since 6.0
 */
public final class PropertyEncryptor {

    /** The number that OWASP advises for HMAC-SHA-512. */
    private static final int ITERATIONS = 220_000;

    private final Password key;
    private final JwtParser parser;
    private final PasswordBasedTextEncryptor jasyptFormat = new PasswordBasedTextEncryptor();

    /** Making the key of a value is slow on purpose, and Spring asks for a value more than once. */
    private final Map<String, String> decrypted = new ConcurrentHashMap<>();

    public PropertyEncryptor(String key) {
        Validate.notEmpty(key);
        // An accented letter may be typed as one character or as two
        this.key = Keys.password(Normalizer.normalize(key, Normalizer.Form.NFC).toCharArray());
        this.parser =
                Jwts.parser()
                        .key()
                        .clear()
                        .add(Jwts.KEY.PBES2_HS512_A256KW)
                        .and()
                        .enc()
                        .clear()
                        .add(Jwts.ENC.A256GCM)
                        .and()
                        .decryptWith(this.key)
                        .build();
        jasyptFormat.setPassword(key);
    }

    /**
     * @param value not empty
     */
    public String encrypt(String value) {
        return Jwts.builder()
                .header()
                .pbes2Count(ITERATIONS)
                .and()
                .content(Validate.notEmpty(value).getBytes(UTF_8))
                .encryptWith(key, Jwts.KEY.PBES2_HS512_A256KW, Jwts.ENC.A256GCM)
                .compact();
    }

    /**
     * @throws IllegalArgumentException if the value was encrypted with another key, or was changed
     */
    public String decrypt(String encrypted) {
        return decrypted.computeIfAbsent(encrypted, this::decryptOnce);
    }

    private String decryptOnce(String encrypted) {
        if (!AesTextEncryptor.isEncryptedText(encrypted)) {
            return jasyptFormat.decrypt(encrypted);
        }
        try {
            return new String(parser.parseEncryptedContent(encrypted).getPayload(), UTF_8);
        } catch (JwtException e) {
            throw new IllegalArgumentException("The value can't be decrypted with this key", e);
        }
    }

    /** Asks for the value on a terminal without showing it, or reads a line from another input. */
    private static String readValue() throws IOException {
        final Console console = System.console();
        if (console != null) {
            final char[] typed = console.readPassword("The value to encrypt: ");
            return typed == null ? null : new String(typed);
        }
        return new BufferedReader(new InputStreamReader(System.in, UTF_8)).readLine();
    }

    public static void main(String[] args) throws IOException {
        final String key = System.getenv(JAYSYPT_ENCRYPTION_KEY_VARIABLE);
        if (StringUtils.isEmpty(key)) {
            System.err.println("Set the environment variable " + JAYSYPT_ENCRYPTION_KEY_VARIABLE);
            System.exit(2);
        }
        final String value = readValue();
        if (StringUtils.isEmpty(value)) {
            System.err.println("No value");
            System.exit(2);
        }
        System.out.println(
                EncryptedProperties.PREFIX
                        + new PropertyEncryptor(key).encrypt(value)
                        + EncryptedProperties.SUFFIX);
    }
}
