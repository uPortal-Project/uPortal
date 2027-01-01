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

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The format of an encrypted token. Soffit applications read it with the version of
 * uPortal-soffit-renderer they were built with. Up to 5.17 that used jasypt 1.9.3, and knows only
 * its format.
 */
public class JwtEncryptorFormatTest {

    private final Properties made = new Properties();
    private final JwtEncryptor encryptor = new JwtEncryptor();

    @BeforeEach
    public void setUp() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("jasypt-texts.properties")) {
            made.load(in);
        }
        setField("encryptJwtYN", true);
        setField("encryptionFormat", "aes256gcm");
        setField("encryptionPassword", made.getProperty("key.plain"));
        encryptor.init();
    }

    private JwtEncryptor encryptorOf(String format) throws ReflectiveOperationException {
        final JwtEncryptor result = new JwtEncryptor();
        setField(result, "encryptJwtYN", true);
        setField(result, "encryptionFormat", format);
        setField(result, "encryptionPassword", made.getProperty("key.plain"));
        result.init();
        return result;
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        setField(encryptor, name, value);
    }

    private static void setField(JwtEncryptor encryptor, String name, Object value)
            throws ReflectiveOperationException {
        final Field field = JwtEncryptor.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(encryptor, value);
    }

    @Test
    public void aTokenEncryptedByJasyptIsRead() {
        final String token = made.getProperty("text.jwt");
        final String encrypted = made.getProperty("basic.plain.jwt");
        assertEquals(token, encryptor.decryptIfConfigured(encrypted));
        assertEquals(token, encryptor.decryptIfInvalidFormat(encrypted));
    }

    @Test
    public void aTokenIsEncryptedWithAes() {
        final String token = made.getProperty("text.jwt");
        final String first = encryptor.encryptIfConfigured(token);
        final String second = encryptor.encryptIfConfigured(token);
        assertNotEquals(first, second);
        assertTrue(AesTextEncryptor.isEncryptedText(first));
        assertEquals(token, encryptor.decryptIfConfigured(first));
        assertEquals(token, encryptor.decryptIfConfigured(second));
        assertEquals(token, encryptor.decryptIfInvalidFormat(first));
    }

    /**
     * Made with OpenSSL and Node.js and the password CHANGEME. A soffit of any 6.x has to read it.
     */
    private static final String AES_TOKEN =
            "eyJhbGciOiJBMjU2S1ciLCJlbmMiOiJBMjU2R0NNIn0.X3H2hqchn0WMiPhRRYTBetvhuc"
                    + "lqJocX_hufZRgTNPxeI3ImjtO4VA.z1seeVSrEY7t88X0.SN4JV-eu9i_2F228GYJawhd1"
                    + "iLoMFQa50lY1gqNNeq9EovYi6940e9wNaFoalu-7xJTLOuRZpqbGS3D2h7uAWk_ex8QpAH"
                    + "E2.i97HZTNCZajenA1huaQ3yA";

    @Test
    public void aTokenMadeElsewhereIsRead() {
        assertEquals(made.getProperty("text.jwt"), encryptor.decryptIfConfigured(AES_TOKEN));
    }

    @Test
    public void theFormatOfUPortal5CanBeWritten() throws Exception {
        final JwtEncryptor current = encryptorOf("aes256gcm");
        setField("encryptionFormat", " uPortal5 ");
        encryptor.init();

        final String token = made.getProperty("text.jwt");
        final String encrypted = encryptor.encryptIfConfigured(token);
        assertEquals(made.getProperty("basic.plain.jwt").length(), encrypted.length());
        assertEquals(token, encryptor.decryptIfConfigured(encrypted));

        assertEquals(token, current.decryptIfConfigured(encrypted), "a soffit of 6.0");
        assertEquals(token, encryptor.decryptIfConfigured(current.encryptIfConfigured(token)));
    }

    @Test
    public void anotherFormatStopsTheStart() throws Exception {
        setField("encryptionFormat", "aes");
        final IllegalStateException e =
                assertThrows(IllegalStateException.class, () -> encryptor.init());
        assertEquals(
                "org.apereo.portal.soffit.jwt.encryptionFormat must be aes256gcm or uportal5, but"
                        + " is aes",
                e.getMessage());
    }

    /** An ID token is signed only. */
    @Test
    public void aTokenThatIsNotEncryptedIsLeftAlone() {
        final String token = made.getProperty("text.jwt");
        assertEquals(token, encryptor.decryptIfInvalidFormat(token));
        assertThrows(IllegalArgumentException.class, () -> encryptor.decryptIfConfigured(token));
    }
}
