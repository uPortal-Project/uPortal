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

import jakarta.annotation.PostConstruct;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts and decrypts the signed tokens that the portal sends to soffits. A token is a JWE with
 * AES-256-GCM. Up to 5.17 it had the format of jasypt, which can still be read. It can also be
 * written, for soffits that were built with an older version of {@code uPortal-soffit-renderer}.
 *
 * @since 5.7.0
 */
@Slf4j
@Component
public class JwtEncryptor {
    public static final String ENCRYPT_JWT_YN = "org.apereo.portal.soffit.jwt.encrypt";
    public static final String DEFAULT_ENCRYPT_JWT_YN = "true";

    public static final String ENCRYPTION_PASSWORD_PROPERTY =
            "org.apereo.portal.soffit.jwt.encryptionPassword";
    public static final String DEFAULT_ENCRYPTION_PASSWORD = "CHANGEME";

    /** What to write: {@code aes256gcm}, or {@code uportal5}. Both can be read. */
    public static final String ENCRYPTION_FORMAT_PROPERTY =
            "org.apereo.portal.soffit.jwt.encryptionFormat";

    @Value("${" + ENCRYPTION_FORMAT_PROPERTY + ":aes256gcm}")
    private String encryptionFormat;

    @Value("${" + ENCRYPTION_PASSWORD_PROPERTY + ":" + DEFAULT_ENCRYPTION_PASSWORD + "}")
    private String encryptionPassword;

    // BASE64url encoding, per RFC7519
    public static final String BASE64_REGEX = "[\\p{Alnum}-_=]+";
    public static final Pattern JWT_PATTERN =
            Pattern.compile("^" + BASE64_REGEX + "\\." + BASE64_REGEX + "\\." + BASE64_REGEX + "$");

    @Value("${" + ENCRYPT_JWT_YN + ":" + DEFAULT_ENCRYPT_JWT_YN + "}")
    private boolean encryptJwtYN;

    private final PasswordBasedTextEncryptor uPortal5Encryptor = new PasswordBasedTextEncryptor();
    private final AtomicBoolean uPortal5TokenLogged = new AtomicBoolean();
    private AesTextEncryptor encryptor;
    private volatile boolean writeUPortal5Format;

    @PostConstruct
    public void init() {
        if (encryptJwtYN) {
            // log.info("Encrypting Soffit JWTs");
            // Encryption Password
            if (StringUtils.isBlank(encryptionPassword)) {
                log.error(
                        "The value of required property {} is blank", ENCRYPTION_PASSWORD_PROPERTY);
                throw new IllegalStateException("Missing property " + ENCRYPTION_PASSWORD_PROPERTY);
            } else if (DEFAULT_ENCRYPTION_PASSWORD.equals(encryptionPassword)) {
                log.warn(
                        "Property {} is using the default value;  please change it",
                        ENCRYPTION_PASSWORD_PROPERTY);
            }
            encryptor = new AesTextEncryptor(encryptionPassword, "soffit-jwt");
            uPortal5Encryptor.setPassword(encryptionPassword);
            writeUPortal5Format = isUPortal5(encryptionFormat);
            if (writeUPortal5Format) {
                log.warn(
                        "Property {} is uportal5, so soffits get tokens in the format of uPortal 5",
                        ENCRYPTION_FORMAT_PROPERTY);
            }
        }
    }

    private static boolean isUPortal5(String format) {
        return switch (format.trim().toLowerCase(Locale.ROOT)) {
            case "aes256gcm" -> false;
            case "uportal5" -> true;
            default ->
                    throw new IllegalStateException(
                            ENCRYPTION_FORMAT_PROPERTY
                                    + " must be aes256gcm or uportal5, but is "
                                    + format);
        };
    }

    private String encrypt(String jwt) {
        return writeUPortal5Format ? uPortal5Encryptor.encrypt(jwt) : encryptor.encrypt(jwt);
    }

    private String decrypt(String jwt) {
        if (AesTextEncryptor.isEncryptedText(jwt)) {
            return encryptor.decrypt(jwt);
        }
        final String result = uPortal5Encryptor.decrypt(jwt);
        if (!writeUPortal5Format && !uPortal5TokenLogged.getAndSet(true)) {
            log.warn(
                    "A token has the format of uPortal 5. Its sender has an older version of"
                            + " uPortal, or {} is uportal5 there",
                    ENCRYPTION_FORMAT_PROPERTY);
        }
        return result;
    }

    public String encryptIfConfigured(String jwt) {
        if (encryptJwtYN) {
            return encrypt(jwt);
        } else {
            return jwt;
        }
    }

    public String decryptIfConfigured(String jwt) {
        if (encryptJwtYN) {
            return decrypt(jwt);
        }
        return jwt;
    }

    /**
     * Special decrypt testing method used by OIDC code that does not support encryption but may
     * receive Soffit JWTs that do support encryption.
     *
     * <p>OIDC code will support encryption in a future patch. This is to address retain
     * compatibility before the next major release.
     *
     * @param jwt the {code String} from AUTHORIZATION header
     * @return jwt string if it matches the spec; otherwise an attempt to decrypt the string is made
     *     before returning the value
     */
    public String decryptIfInvalidFormat(String jwt) {
        if (encryptJwtYN) {
            Matcher m = JWT_PATTERN.matcher(jwt);
            if (!m.matches()) {
                return decrypt(jwt);
            }
        }
        return jwt;
    }
}
