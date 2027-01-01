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

import static org.junit.jupiter.api.Assertions.*;

import org.apereo.portal.soffit.service.AesTextEncryptor;
import org.apereo.portal.soffit.service.PasswordBasedTextEncryptor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/** The service as securityContext.xml configures it, and as the one of uPortal 5 did. */
public class PasswordBasedStringEncryptionServiceTest {

    private static IStringEncryptionService service(String property, Object value) {
        final BeanDefinitionBuilder encryptor =
                BeanDefinitionBuilder.genericBeanDefinition(PasswordBasedTextEncryptor.class)
                        .addPropertyValue("password", "CHANGEME")
                        .addPropertyValue(property, value);
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerBeanDefinition(
                "stringEncryptionService",
                BeanDefinitionBuilder.genericBeanDefinition(
                                PasswordBasedStringEncryptionService.class)
                        .addPropertyValue("stringEncryptor", encryptor.getBeanDefinition())
                        .getBeanDefinition());
        return beans.getBean(IStringEncryptionService.class);
    }

    @Test
    public void withAPasswordItUsesAes() {
        final PasswordBasedStringEncryptionService service =
                new PasswordBasedStringEncryptionService();
        service.setPassword("CHANGEME");
        final String encrypted = service.encrypt("Zo\u00eb");
        assertTrue(AesTextEncryptor.isEncryptedText(encrypted), encrypted);
        assertEquals("Zo\u00eb", service.decrypt(encrypted));
        // Somebody may type no password, and another context may accept that
        assertEquals("", service.decrypt(service.encrypt("")));
        assertNull(service.decrypt(service.encrypt(null)));
    }

    /** As a session has it that a server with uPortal 5 made. */
    @Test
    public void withAPasswordItReadsTheFormatOfUPortal5Too() {
        final PasswordBasedStringEncryptionService service =
                new PasswordBasedStringEncryptionService();
        service.setPassword("CHANGEME");
        assertEquals("secret", service.decrypt("oZmRK3mEJJdiw95guAEIsg=="));
        service.setPassword("another");
        assertThrows(
                IllegalArgumentException.class, () -> service.decrypt("oZmRK3mEJJdiw95guAEIsg=="));
    }

    @Test
    public void readsWhatJasyptWrote() {
        final IStringEncryptionService service = service("keyObtentionIterations", "1000");
        assertEquals("secret", service.decrypt("oZmRK3mEJJdiw95guAEIsg=="));
        assertEquals("secret", service.decrypt(service.encrypt("secret")));
    }

    /** A setting of jasypt that has no counterpart stops the start, and the log has its name. */
    @Test
    public void aSettingWithoutACounterpartIsNamed() {
        final Object ivGenerator =
                BeanDefinitionBuilder.genericBeanDefinition("org.jasypt.iv.RandomIvGenerator")
                        .getBeanDefinition();
        assertNamed("ivGenerator", ivGenerator);
        assertNamed("saltGenerator", "any");
        assertNamed("stringOutputType", "hexadecimal");
    }

    private static void assertNamed(String property, Object value) {
        final BeanCreationException e =
                assertThrows(BeanCreationException.class, () -> service(property, value));
        // As the log shows it, with every cause
        final StringBuilder log = new StringBuilder();
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            log.append(cause).append('\n');
        }
        assertTrue(log.indexOf(property) >= 0, log.toString());
    }
}
