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

import java.security.GeneralSecurityException;
import java.security.Provider;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PBEParameterSpec;
import org.apache.commons.lang3.Validate;

/**
 * Encrypts a text with a password. The result is the Base64 form of a random salt followed by the
 * encrypted UTF-8 text. Jasypt's {@code StandardPBEStringEncryptor} and {@code BasicTextEncryptor}
 * write the same format, and uPortal used them up to 5.17, so each side reads what the other wrote.
 * A site's encrypted property values and stored credentials, and soffits built with an older
 * version of uPortal, depend on this format.
 *
 * <p>The properties have the names and defaults of jasypt's. An instance is safe for use by several
 * threads once its properties are set.
 *
 * @since 6.0
 */
public class PasswordBasedTextEncryptor {

    private static final String DEFAULT_ALGORITHM = "PBEWithMD5AndDES";
    private static final int DEFAULT_KEY_ITERATIONS = 1000;

    /** Of an algorithm that has no blocks. */
    private static final int DEFAULT_SALT_BYTES = 8;

    private final SecureRandom random = new SecureRandom();
    private String algorithm = DEFAULT_ALGORITHM;
    private int keyObtentionIterations = DEFAULT_KEY_ITERATIONS;
    private Provider provider;
    private String password;

    /** The algorithm's name for {@link SecretKeyFactory} and {@link Cipher}. */
    public void setAlgorithm(String algorithm) {
        this.algorithm = Validate.notEmpty(algorithm);
    }

    /** How many times the password is hashed to make the key. */
    public void setKeyObtentionIterations(int keyObtentionIterations) {
        Validate.isTrue(keyObtentionIterations > 0, "The number of iterations must be positive");
        this.keyObtentionIterations = keyObtentionIterations;
    }

    /** Where the algorithm comes from, if not from one of the JVM's own providers. */
    public void setProvider(Provider provider) {
        this.provider = provider;
    }

    /**
     * For a configuration that was written for jasypt, which could also write hexadecimal text.
     *
     * @throws IllegalArgumentException for anything but {@code base64}
     */
    public void setStringOutputType(String stringOutputType) {
        Validate.isTrue(
                "base64".equalsIgnoreCase(stringOutputType),
                "stringOutputType can only be base64, but is %s",
                stringOutputType);
    }

    public void setPassword(String password) {
        this.password = Normalizer.normalize(Validate.notEmpty(password), Normalizer.Form.NFC);
    }

    public String encrypt(String text) {
        if (text == null) {
            return null;
        }
        try {
            final Cipher cipher = cipher();
            final byte[] salt = new byte[saltLength(cipher)];
            random.nextBytes(salt);
            return encrypt(text, cipher, salt);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The text can't be encrypted with " + algorithm, e);
        }
    }

    /* package-private for testing */ String encrypt(String text, byte[] salt)
            throws GeneralSecurityException {
        return encrypt(text, cipher(), salt);
    }

    private String encrypt(String text, Cipher cipher, byte[] salt)
            throws GeneralSecurityException {
        cipher.init(Cipher.ENCRYPT_MODE, key(), new PBEParameterSpec(salt, keyObtentionIterations));
        final byte[] encrypted = cipher.doFinal(text.getBytes(UTF_8));
        final byte[] result = Arrays.copyOf(salt, salt.length + encrypted.length);
        System.arraycopy(encrypted, 0, result, salt.length, encrypted.length);
        return Base64.getEncoder().encodeToString(result);
    }

    /**
     * @throws IllegalArgumentException if the text wasn't encrypted with this password and
     *     algorithm. The message has neither the text nor the password.
     */
    public String decrypt(String encrypted) {
        if (encrypted == null) {
            return null;
        }
        try {
            final Cipher cipher = cipher();
            // As jasypt did, skip line breaks
            final byte[] bytes = Base64.getMimeDecoder().decode(encrypted);
            final int saltLength = saltLength(cipher);
            Validate.isTrue(bytes.length > saltLength, "The encrypted text is too short");
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    key(),
                    new PBEParameterSpec(Arrays.copyOf(bytes, saltLength), keyObtentionIterations));
            return new String(cipher.doFinal(bytes, saltLength, bytes.length - saltLength), UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException(
                    "The text can't be decrypted with this password and " + algorithm, e);
        }
    }

    private Cipher cipher() throws GeneralSecurityException {
        return provider == null
                ? Cipher.getInstance(algorithm)
                : Cipher.getInstance(algorithm, provider);
    }

    private static int saltLength(Cipher cipher) {
        return cipher.getBlockSize() > 0 ? cipher.getBlockSize() : DEFAULT_SALT_BYTES;
    }

    private SecretKey key() throws GeneralSecurityException {
        if (password == null) {
            throw new IllegalStateException("No password is set");
        }
        final SecretKeyFactory factory =
                provider == null
                        ? SecretKeyFactory.getInstance(algorithm)
                        : SecretKeyFactory.getInstance(algorithm, provider);
        return factory.generateSecret(new PBEKeySpec(password.toCharArray()));
    }
}
