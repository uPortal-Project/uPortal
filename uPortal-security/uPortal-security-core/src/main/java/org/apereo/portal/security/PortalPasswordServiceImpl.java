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

import java.text.Normalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Hashes the passwords of local accounts with PBKDF2. The hashes that uPortal 5 stored can still be
 * checked.
 */
@Component("portalPasswordService")
public class PortalPasswordServiceImpl implements IPortalPasswordService {

    /** Which hash a password gets: {@code pbkdf2}, or {@code sha256} as in uPortal 5. */
    public static final String PASSWORD_HASH_PROPERTY = "org.apereo.portal.security.passwordHash";

    /** How many iterations of PBKDF2 a new hash gets. */
    public static final String ITERATIONS_PROPERTY =
            "org.apereo.portal.security.passwordHash.iterations";

    private static final Logger logger = LoggerFactory.getLogger(PortalPasswordServiceImpl.class);

    private final DigestPasswordEncoder uPortal5Encoder = new DigestPasswordEncoder();
    private final Pbkdf2HashEncoder encoder;
    private final Format format;

    /** Makes new hashes with PBKDF2 and the default number of iterations. */
    public PortalPasswordServiceImpl() {
        this(Format.PBKDF2.name(), Pbkdf2HashEncoder.DEFAULT_ITERATIONS);
    }

    /**
     * With {@code sha256}, new and changed passwords get the hash of uPortal 5, and a sign-in
     * replaces no hash. Another program that reads the hashes from the database may need this.
     *
     * @param iterations for new hashes. A sign-in replaces a hash that has fewer
     */
    @Autowired
    public PortalPasswordServiceImpl(
            @Value("${" + PASSWORD_HASH_PROPERTY + ":pbkdf2}") String format,
            @Value("${" + ITERATIONS_PROPERTY + ":" + Pbkdf2HashEncoder.DEFAULT_ITERATIONS + "}")
                    int iterations) {
        this.format = Format.of(format);
        if (this.format == Format.SHA256) {
            logger.warn(
                    "{} is sha256. Passwords get the hash of uPortal 5.", PASSWORD_HASH_PROPERTY);
        }
        encoder = Pbkdf2HashEncoder.withSetting(ITERATIONS_PROPERTY, iterations);
    }

    @Override
    public String encryptPassword(String cleartext) {
        return (format == Format.SHA256 ? uPortal5Encoder : encoder).encode(normalize(cleartext));
    }

    @Override
    public boolean validatePassword(String cleartext, String encrypted) {
        // An empty password never matches, whatever the hash. Spring Security 7 has the same rule.
        // It takes the same time for every name, because no hash is made.
        if (cleartext == null || cleartext.isEmpty()) {
            return false;
        }
        final String password = normalize(cleartext);
        // If local account has no password, do not allow login.
        final boolean valid;
        if (Pbkdf2HashEncoder.iterationsOf(encrypted) > 0) {
            valid = encoder.matches(password, encrypted);
        } else if (uPortal5Encoder.reads(encrypted)) {
            valid = uPortal5Encoder.matches(password, encrypted);
        } else {
            valid = false;
            if (encrypted != null) {
                logger.warn("A stored password has an unknown format and was refused");
            }
        }
        if (!valid) {
            spendTheRest(password, encrypted);
        }
        return valid;
    }

    /** A refused password takes as long as making a new hash, whatever is stored. */
    private void spendTheRest(String password, String encrypted) {
        final int iterations = Pbkdf2HashEncoder.iterationsOf(encrypted);
        if (format == Format.PBKDF2) {
            if (iterations < encoder.getIterations()) {
                spend(new Pbkdf2HashEncoder(encoder.getIterations() - iterations), password);
            }
        } else if (iterations == 0 && !uPortal5Encoder.reads(encrypted)) {
            spend(uPortal5Encoder, password);
        }
    }

    /* package-private for testing */ void spend(PasswordEncoder encoder, String password) {
        encoder.encode(password);
    }

    @Override
    public boolean isUpgradeNeeded(String encrypted) {
        return format == Format.PBKDF2
                && encrypted != null
                && Pbkdf2HashEncoder.iterationsOf(encrypted) < encoder.getIterations();
    }

    private enum Format {
        PBKDF2,
        SHA256;

        static Format of(String value) {
            for (Format format : values()) {
                if (format.name().equalsIgnoreCase(value.trim())) {
                    return format;
                }
            }
            throw new IllegalArgumentException(
                    PASSWORD_HASH_PROPERTY + " must be pbkdf2 or sha256, but is " + value);
        }
    }

    /** An accented letter may be typed as one character or as two. uPortal 5 did this too. */
    private static String normalize(String cleartext) {
        return Normalizer.normalize(cleartext, Normalizer.Form.NFC);
    }
}
