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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Reads the password hashes that uPortal 5 stored, made with jasypt 1.9.3. */
public class StoredPasswordHashesTest {

    /** What a site or another program may have put into the column. */
    private static final String[] UNKNOWN = {
        "",
        "LOCKED",
        "secret",
        "(MD5)",
        "(MD5)LOCKE",
        "(SHA256)LOCKE",
        "(SHA256)AAAAAAAAAAA=",
        "{pbkdf2-sha256-10000001}" + "00".repeat(48)
    };

    private final IPortalPasswordService service = new PortalPasswordServiceImpl();
    private final Properties made = load();

    private static Properties load() {
        final Properties made = new Properties();
        try (InputStream in =
                StoredPasswordHashesTest.class.getResourceAsStream("jasypt-passwords.properties")) {
            made.load(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return made;
    }

    private Set<String> names() {
        final Set<String> names = new TreeSet<>();
        for (final String key : made.stringPropertyNames()) {
            names.add(key.substring(0, key.indexOf('.')));
        }
        assertEquals("passwords in the file", 6, names.size());
        // Never matches, see anEmptyPasswordMatchesNothing
        assertTrue(names.remove("empty"));
        return names;
    }

    @Test
    public void aPasswordMatchesItsOldHashes() {
        for (final String name : names()) {
            final String password = made.getProperty(name + ".password");
            for (final String format : new String[] {".md5", ".sha256"}) {
                final String hash = made.getProperty(name + format);
                assertTrue(name + format, service.validatePassword(password, hash));
                assertFalse(name + format, service.validatePassword(password + "x", hash));
            }
        }
    }

    /** Some systems type an accented letter as one character and others as two. */
    @Test
    public void bothFormsOfAnAccentedLetterMatch() {
        for (final String format : new String[] {".md5", ".sha256"}) {
            assertTrue(
                    service.validatePassword(
                            made.getProperty("decomposed.password"),
                            made.getProperty("accented" + format)));
            assertTrue(
                    service.validatePassword(
                            made.getProperty("accented.password"),
                            made.getProperty("decomposed" + format)));
        }
    }

    @Test
    public void anAccountWithoutAPasswordMatchesNothing() {
        assertFalse(service.validatePassword("", null));
        assertFalse(service.validatePassword("secret", null));
    }

    @Test
    public void anEmptyPasswordMatchesNothing() {
        assertFalse(service.validatePassword("", made.getProperty("empty.md5")));
        assertFalse(service.validatePassword("", made.getProperty("empty.sha256")));
        for (String format : new String[] {"pbkdf2", "sha256"}) {
            final PortalPasswordServiceImpl passwords =
                    new PortalPasswordServiceImpl(format, 600_000);
            assertFalse(format, passwords.validatePassword("", passwords.encryptPassword("")));
        }
    }

    @Test
    public void anEmptyPasswordTakesNoHashWhateverIsStored() {
        final List<Integer> spent = new ArrayList<>();
        final IPortalPasswordService passwords = recording("pbkdf2", spent);

        assertFalse(passwords.validatePassword("", null));
        assertFalse(passwords.validatePassword("", "LOCKED"));
        assertFalse(passwords.validatePassword("", made.getProperty("ascii.md5")));
        assertEquals(List.of(), spent);
    }

    @Test
    public void anUnknownFormatIsRefused() {
        for (final String unknown : UNKNOWN) {
            assertFalse(unknown, service.validatePassword("secret", unknown));
            assertFalse(
                    unknown,
                    new PortalPasswordServiceImpl("sha256", 600_000)
                            .validatePassword("secret", unknown));
        }
    }

    @Test
    public void aDamagedHashMatchesNothing() {
        assertFalse(service.validatePassword("", "(MD5)"));
        assertFalse(service.validatePassword("", "(SHA256)AAAA"));
        // Only the salt
        assertFalse(service.validatePassword("", "(SHA256)AAAAAAAAAAA="));
    }

    @Test
    public void aNewHashIsStrongerAndFitsTheColumn() {
        for (final String name : names()) {
            final String password = made.getProperty(name + ".password");
            final String hash = service.encryptPassword(password);
            assertTrue(name, hash.startsWith("{pbkdf2-sha256-600000}"));
            // UP_PERSON_DIR.ENCRPTD_PSWD is a VARCHAR(256) in 5.17 and 6
            assertEquals(name, 118, hash.length());
            assertTrue(name, service.validatePassword(password, hash));
            assertFalse(name, service.validatePassword(password + "x", hash));
            assertNotEquals(name, hash, service.encryptPassword(password));
        }
        assertTrue(
                service.validatePassword(
                        made.getProperty("decomposed.password"),
                        service.encryptPassword(made.getProperty("accented.password"))));
    }

    /** The count is in the name, so that these hashes can be read when the setting is raised. */
    @Test
    public void aStoredNewHashIsRead() {
        assertTrue(
                service.validatePassword(
                        "correct horse battery staple",
                        "{pbkdf2-sha256-600000}00112233445566778899aabbccddeeff7c0123695eb46911838d4c16fa259d7280c59060c6031130b8269b624faacd02"));
    }

    @Test
    public void theHashOfUPortal5CanBeKept() {
        final IPortalPasswordService likeUPortal5 =
                new PortalPasswordServiceImpl("sha256", 600_000);

        final String hash = likeUPortal5.encryptPassword("Zoe\u0308");
        assertTrue(hash.startsWith("(SHA256)"));
        assertEquals(made.getProperty("ascii.sha256").length(), hash.length());
        assertTrue("both read it", service.validatePassword("Zo\u00eb", hash));
        assertTrue(likeUPortal5.validatePassword("Zo\u00eb", hash));
        assertFalse(likeUPortal5.isUpgradeNeeded(hash));
        assertFalse(likeUPortal5.isUpgradeNeeded(made.getProperty("ascii.md5")));

        assertTrue(
                "a hash stored before the setting changed",
                likeUPortal5.validatePassword("secret", service.encryptPassword("secret")));
    }

    /** Starts a context with the settings and returns a new hash. */
    private static String hashInAContext(Map<String, Object> settings) {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource("portal.properties", settings));
            context.register(PortalPasswordServiceImpl.class);
            context.refresh();
            return context.getBean("portalPasswordService", IPortalPasswordService.class)
                    .encryptPassword("secret");
        }
    }

    private static String hashInAContext(String setting) {
        return hashInAContext(Map.of("org.apereo.portal.security.passwordHash", setting));
    }

    @Test
    public void theSettingChoosesTheHash() {
        assertTrue(hashInAContext(Map.of()).startsWith("{pbkdf2-sha256-600000}"));
        assertTrue(hashInAContext("pbkdf2").startsWith("{pbkdf2-sha256-600000}"));
        assertTrue(hashInAContext("sha256").startsWith("(SHA256)"));
        assertTrue(hashInAContext(" SHA256 ").startsWith("(SHA256)"));
    }

    @Test
    public void anotherValueOfTheSettingStopsTheStart() {
        final BeanCreationException e =
                assertThrows(BeanCreationException.class, () -> hashInAContext("md5"));
        assertEquals(
                "org.apereo.portal.security.passwordHash must be pbkdf2 or sha256, but is md5",
                e.getMostSpecificCause().getMessage());
    }

    @Test
    public void onlyAnOldHashNeedsAnUpgrade() {
        assertTrue(service.isUpgradeNeeded(made.getProperty("ascii.md5")));
        assertTrue(service.isUpgradeNeeded(made.getProperty("ascii.sha256")));
        assertFalse(service.isUpgradeNeeded(service.encryptPassword("secret")));
        assertFalse(service.isUpgradeNeeded(null));
    }

    @Test
    public void theNumberOfIterationsIsASetting() {
        final String name = "org.apereo.portal.security.passwordHash.iterations";
        assertTrue(hashInAContext(Map.of(name, "700000")).startsWith("{pbkdf2-sha256-700000}"));

        for (final String bad : new String[] {"599999", "10000001"}) {
            final BeanCreationException e =
                    assertThrows(
                            BeanCreationException.class, () -> hashInAContext(Map.of(name, bad)));
            assertEquals(
                    name + " must be from 600000 to 10000000, but is " + bad,
                    e.getMostSpecificCause().getMessage());
        }
    }

    @Test
    public void aRaisedNumberOfIterationsReplacesHashesWithFewer() {
        final IPortalPasswordService raised = new PortalPasswordServiceImpl("pbkdf2", 700_000);
        final String fewer = service.encryptPassword("secret");
        final String more = raised.encryptPassword("secret");

        assertTrue(raised.validatePassword("secret", fewer));
        assertTrue(raised.isUpgradeNeeded(fewer));
        assertTrue(service.validatePassword("secret", more));
        assertFalse("a lower setting keeps the hash", service.isUpgradeNeeded(more));
    }

    @Test
    public void aNewHashWithAnotherFormIsRefused() {
        final String hash = service.encryptPassword("secret");
        final String digits = hash.substring(hash.indexOf('}') + 1);
        for (final String other :
                new String[] {
                    "{pbkdf2-sha256-10000001}" + digits,
                    "{pbkdf2-sha256-0}" + digits,
                    "{pbkdf2-sha512-600000}" + digits,
                    hash.substring(1),
                    hash.substring(0, hash.length() - 2),
                    hash.substring(0, hash.length() - 2) + "zz"
                }) {
            assertFalse(other, service.validatePassword("secret", other));
        }
    }

    /** Checking a hash takes its iterations, and the rest up to the setting comes on top. */
    @Test
    public void aWrongPasswordTakesTheSameTimeWhateverIsStored() {
        final List<Integer> spent = new ArrayList<>();
        final IPortalPasswordService raised = recording("pbkdf2", spent);

        assertFalse(raised.validatePassword("wrong", null));
        assertFalse(raised.validatePassword("wrong", made.getProperty("ascii.md5")));
        assertFalse(raised.validatePassword("wrong", made.getProperty("ascii.sha256")));
        assertFalse(raised.validatePassword("wrong", service.encryptPassword("secret")));
        assertFalse(raised.validatePassword("wrong", raised.encryptPassword("secret")));
        assertEquals(List.of(700_000, 700_000, 700_000, 100_000), spent);

        spent.clear();
        for (final String unknown : UNKNOWN) {
            assertFalse(raised.validatePassword("wrong", unknown));
        }
        assertEquals(Collections.nCopies(UNKNOWN.length, 700_000), spent);

        spent.clear();
        assertTrue(raised.validatePassword("secret", service.encryptPassword("secret")));
        assertEquals(List.of(), spent);
    }

    /** One hash of uPortal 5 each time, which has no count of PBKDF2. */
    @Test
    public void aWrongPasswordTakesTheSameTimeWithTheHashOfUPortal5() {
        final List<Integer> spent = new ArrayList<>();
        final IPortalPasswordService likeUPortal5 = recording("sha256", spent);

        assertFalse(likeUPortal5.validatePassword("wrong", made.getProperty("ascii.sha256")));
        assertEquals("checking it is the hash", List.of(), spent);
        assertFalse(likeUPortal5.validatePassword("wrong", null));
        for (final String unknown : UNKNOWN) {
            assertFalse(likeUPortal5.validatePassword("wrong", unknown));
        }
        assertEquals(Collections.nCopies(UNKNOWN.length + 1, 0), spent);
    }

    /** A service that notes the iterations of the hashes that it only makes for the time. */
    private static IPortalPasswordService recording(String format, List<Integer> spent) {
        return new PortalPasswordServiceImpl(format, 700_000) {
            @Override
            void spend(PasswordEncoder encoder, String password) {
                spent.add(encoder instanceof Pbkdf2HashEncoder pbkdf2 ? pbkdf2.getIterations() : 0);
            }
        };
    }
}
