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

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm;

/**
 * Password hashes of PBKDF2 with HMAC-SHA-256: {@code {pbkdf2-sha256-<iterations>}}, then a 16 byte
 * salt and the 32 byte result in hexadecimal. The name in front has everything that is needed to
 * check the hash, so hashes with other numbers of iterations can still be checked.
 *
 * <p>PBKDF2 takes a password of any length, where bcrypt stops at 72 bytes.
 */
class Pbkdf2HashEncoder implements PasswordEncoder {

    /** The number that OWASP advises. */
    static final int DEFAULT_ITERATIONS = 600_000;

    /** A sign-in would take several seconds. A stored hash with more is refused. */
    static final int MAX_ITERATIONS = 10_000_000;

    private static final int SALT_BYTES = 16;

    private static final Pattern STORED =
            Pattern.compile("\\{pbkdf2-sha256-([1-9][0-9]{0,7})\\}([0-9a-f]{96})");

    private final int iterations;

    Pbkdf2HashEncoder(int iterations) {
        this.iterations = iterations;
    }

    /** For new hashes. A setting outside of the range is refused, and the message has its name. */
    static Pbkdf2HashEncoder withSetting(String name, int iterations) {
        if (iterations < DEFAULT_ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new IllegalArgumentException(
                    name
                            + " must be from "
                            + DEFAULT_ITERATIONS
                            + " to "
                            + MAX_ITERATIONS
                            + ", but is "
                            + iterations);
        }
        return new Pbkdf2HashEncoder(iterations);
    }

    int getIterations() {
        return iterations;
    }

    /**
     * @return 0 for null and for a hash of another format
     */
    static int iterationsOf(String encoded) {
        final Matcher stored = STORED.matcher(encoded == null ? "" : encoded);
        if (!stored.matches()) {
            return 0;
        }
        final int iterations = Integer.parseInt(stored.group(1));
        return iterations > MAX_ITERATIONS ? 0 : iterations;
    }

    @Override
    public String encode(CharSequence password) {
        return "{pbkdf2-sha256-" + iterations + "}" + pbkdf2(iterations).encode(password);
    }

    @Override
    public boolean matches(CharSequence password, String encoded) {
        final int stored = iterationsOf(encoded);
        return stored > 0
                && pbkdf2(stored).matches(password, encoded.substring(encoded.indexOf('}') + 1));
    }

    private static PasswordEncoder pbkdf2(int iterations) {
        return new Pbkdf2PasswordEncoder(
                "", SALT_BYTES, iterations, SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    }
}
