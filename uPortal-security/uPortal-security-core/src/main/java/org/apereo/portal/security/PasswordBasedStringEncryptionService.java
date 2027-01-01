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

import org.apereo.portal.soffit.service.AesTextEncryptor;
import org.apereo.portal.soffit.service.PasswordBasedTextEncryptor;

/**
 * An {@link IStringEncryptionService} that encrypts with a password. Give it either the password,
 * for AES-256-GCM, or an encryptor for the format of jasypt, which uPortal 5 used.
 */
public class PasswordBasedStringEncryptionService implements IStringEncryptionService {

    private AesTextEncryptor aesEncryptor;
    private PasswordBasedTextEncryptor uPortal5Encryptor;
    private PasswordBasedTextEncryptor encryptor;

    /**
     * Encrypts with AES-256-GCM. A text in the default format of uPortal 5 can be read too: a
     * session can have one from a server with that version.
     *
     * @since 6.0
     */
    public void setPassword(String password) {
        this.aesEncryptor = new AesTextEncryptor(password, "string-encryption-service");
        this.uPortal5Encryptor = new PasswordBasedTextEncryptor();
        this.uPortal5Encryptor.setPassword(password);
    }

    /** Encrypts in the format of jasypt, for a site that stores such values. */
    public void setStringEncryptor(PasswordBasedTextEncryptor encryptor) {
        this.encryptor = encryptor;
    }

    /** {@inheritDoc} */
    @Override
    public String encrypt(String plaintext) {
        if (this.encryptor != null) {
            return this.encryptor.encrypt(plaintext);
        }
        // An empty text has nothing to hide, and its length shows in any case
        return plaintext == null || plaintext.isEmpty()
                ? plaintext
                : this.aesEncryptor.encrypt(plaintext);
    }

    /** {@inheritDoc} */
    @Override
    public String decrypt(String cryptotext) {
        if (this.encryptor != null) {
            return this.encryptor.decrypt(cryptotext);
        }
        if (cryptotext == null || cryptotext.isEmpty()) {
            return cryptotext;
        }
        return AesTextEncryptor.isEncryptedText(cryptotext)
                ? this.aesEncryptor.decrypt(cryptotext)
                : this.uPortal5Encryptor.decrypt(cryptotext);
    }
}
