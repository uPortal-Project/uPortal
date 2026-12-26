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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.security.crypto.password.AbstractValidatingPasswordEncoder;

/**
 * The password hashes that uPortal stored up to 5.17: the Base64 form of an 8 byte salt and the
 * digest of the salt and the password, after a prefix that names the algorithm.
 */
class DigestPasswordEncoder extends AbstractValidatingPasswordEncoder {

    static final String MD5_PREFIX = "(MD5)";
    static final String SHA256_PREFIX = "(SHA256)";

    private static final int SALT_BYTES = 8;

    private static final int SHA256_ITERATIONS = 1000;

    private final SecureRandom random = new SecureRandom();

    /** Makes an {@code (SHA256)} hash, as uPortal 5 did. */
    @Override
    protected String encodeNonNullPassword(String password) {
        final byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        final byte[] hash = hash(password, salt, "SHA-256", SHA256_ITERATIONS);
        final byte[] stored = Arrays.copyOf(salt, SALT_BYTES + hash.length);
        System.arraycopy(hash, 0, stored, SALT_BYTES, hash.length);
        return SHA256_PREFIX + Base64.getEncoder().encodeToString(stored);
    }

    /** Whether this has one of the two formats: a prefix, then a salt and a digest in Base64. */
    boolean reads(String encoded) {
        final String prefix;
        if (encoded != null && encoded.startsWith(MD5_PREFIX)) {
            prefix = MD5_PREFIX;
        } else if (encoded != null && encoded.startsWith(SHA256_PREFIX)) {
            prefix = SHA256_PREFIX;
        } else {
            return false;
        }
        try {
            final String body = encoded.substring(prefix.length());
            return Base64.getMimeDecoder().decode(body).length > SALT_BYTES;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    protected boolean matchesNonNull(String password, String encoded) {
        if (encoded.startsWith(MD5_PREFIX)) {
            return matches(password, encoded.substring(MD5_PREFIX.length()), "MD5", 1);
        }
        if (encoded.startsWith(SHA256_PREFIX)) {
            return matches(
                    password,
                    encoded.substring(SHA256_PREFIX.length()),
                    "SHA-256",
                    SHA256_ITERATIONS);
        }
        throw new IllegalArgumentException("The stored password has an unknown format");
    }

    private static boolean matches(
            String password, String encoded, String algorithm, int iterations) {
        final byte[] stored = Base64.getMimeDecoder().decode(encoded);
        if (stored.length <= SALT_BYTES) {
            return false;
        }
        final byte[] hash =
                hash(password, Arrays.copyOf(stored, SALT_BYTES), algorithm, iterations);
        return MessageDigest.isEqual(Arrays.copyOfRange(stored, SALT_BYTES, stored.length), hash);
    }

    private static byte[] hash(String password, byte[] salt, String algorithm, int iterations) {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        digest.update(salt);
        byte[] hash = digest.digest(password.getBytes(UTF_8));
        for (int i = 1; i < iterations; i++) {
            hash = digest.digest(hash);
        }
        return hash;
    }
}
