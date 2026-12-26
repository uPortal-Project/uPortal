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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

public class PortalPropertySourcesPlaceholderConfigurerTest {

    PortalPropertySourcesPlaceholderConfigurer propConfig =
            new PortalPropertySourcesPlaceholderConfigurer();
    Properties props = new Properties();

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void init() {
        props.clear();
        props.setProperty("dev.url", "https://github.com/");
        props.setProperty("dev.user", "bjagg");
        props.setProperty("doc.url", "https://github.io/");
        props.setProperty("doc.user", "jhelwig");
        props.setProperty("user", "jwick");
    }

    @Test
    public void testNoEnvVar() {
        propConfig.honorClusterOverrides("", props);
        assertEquals("props has same size", 5, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals("user is still https://github.com/", "jwick", props.getProperty("user"));
    }

    @Test
    public void testDev() {
        propConfig.honorClusterOverrides("dev", props);
        assertEquals("props has same size", 6, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals(
                "url is now https://github.com/", "https://github.com/", props.getProperty("url"));
        assertEquals("user is now https://github.com/", "bjagg", props.getProperty("user"));
    }

    @Test
    public void testDoc() {
        propConfig.honorClusterOverrides("doc", props);
        assertEquals("props has same size", 6, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals(
                "url is now https://github.com/", "https://github.io/", props.getProperty("url"));
        assertEquals("user is now https://github.com/", "jhelwig", props.getProperty("user"));
    }

    /**
     * Values that jasypt 1.9.3 encrypted with the key CHANGEME, in the ways a file may have them.
     */
    @Test
    public void valuesEncryptedWithJasyptAreRead() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        props.setProperty("spaces", " ENC(oZmRK3mEJJdiw95guAEIsg==) ");
        props.setProperty("empty", "ENC(r9uNcs1Bv6Nc0RtaDD/clA==)");
        props.setProperty("notEncrypted", "oZmRK3mEJJdiw95guAEIsg==");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", null);
        assertEquals("secret", merged.getProperty("secret"));
        assertEquals("secret", merged.getProperty("spaces"));
        assertEquals("", merged.getProperty("empty"));
        assertEquals("oZmRK3mEJJdiw95guAEIsg==", merged.getProperty("notEncrypted"));
        assertEquals("jwick", merged.getProperty("user", "default"));
        assertEquals("default", merged.getProperty("missing", "default"));
        // As Spring reads them
        assertEquals("secret", new PropertiesPropertySource("test", merged).getProperty("secret"));
    }

    @Test
    public void anEncryptedValueMayBeForOneCluster() throws IOException {
        props.setProperty("secret", "for the others");
        props.setProperty("dev.secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", null);
        propConfig.honorClusterOverrides("dev", merged);
        assertEquals("secret", merged.getProperty("secret"));
    }

    @Test
    public void withoutAKeyNoValueIsDecrypted() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        assertEquals(
                "ENC(oZmRK3mEJJdiw95guAEIsg==)",
                propConfig.mergeProperties(null, null).getProperty("secret"));
    }

    @Test
    public void aValueOfAnotherKeyNamesTheProperty() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("another key", null);
        assertEquals("another value is still read", "jwick", merged.getProperty("user"));
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> merged.getProperty("secret"));
        assertTrue(e.getMessage(), e.getMessage().contains("property secret "));
        assertTrue(e.getMessage(), e.getMessage().contains("ivGenerator"));
        assertFalse(e.getMessage(), e.getMessage().contains("another key"));
    }

    @Test
    public void propertiesStartingWithAPrefixAreResolved() {
        props.setProperty("base", "https://example.org");
        props.setProperty("site.a", "${base}/a");
        props.setProperty("site.b.c", "plain");
        propConfig.setProperties(props);
        propConfig.setEnvironment(new StandardEnvironment());
        propConfig.postProcessBeanFactory(new DefaultListableBeanFactory());

        final Map<String, String> expected = new HashMap<>();
        expected.put("a", "https://example.org/a");
        expected.put("b.c", "plain");
        assertEquals(expected, propConfig.getPropertiesStartingWith("site."));
    }

    /** The value was made with this version. A later one has to read it. */
    @Test
    public void valuesEncryptedWithAesAreRead() throws IOException {
        props.setProperty(
                "secret",
                "ENC(eyJwMmMiOjIyMDAwMCwicDJzIjoiekgzQ1VlQnNUOHhDbEFTLTJ5NUtTeVF1MGFYdXZSeUFGS25HXzgwR1RIUzB5aTI2VTdrc3dvbkQ3YlFiQ2lzVER4UzV3NFQ3Z253Yk9maUJ0eDBOcXciLCJhbGciOiJQQkVTMi1IUzUxMitBMjU2S1ciLCJlbmMiOiJBMjU2R0NNIn0.DJjOTcl779CXEemc8avL4kro0sAa4WbSA1j_SlM0MhOhCOu8ch_pzg.4-U0Q4KS94XpVAol.HXK5NDiH.aniKWkCDO0ObdRi3b6RIhg)");
        props.setProperty("jasypt", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        props.setProperty(
                "new", "ENC(" + new PropertyEncryptor("CHANGEME").encrypt("Zoë 李小龍 😀") + ")");
        propConfig.setProperties(props);

        final ListAppender<ILoggingEvent> log = appender(EncryptedProperties.class);
        final Properties merged = propConfig.mergeProperties("CHANGEME", null);

        assertEquals("secret", merged.getProperty("secret"));
        assertEquals("secret", merged.getProperty("jasypt"));
        assertEquals("Zoë 李小龍 😀", merged.getProperty("new"));
        assertEquals(1, log.list.size());
        assertTrue(log.list.get(0).getFormattedMessage().contains("jasypt: [jasypt]."));

        final Properties other = propConfig.mergeProperties("another key", null);
        assertThrows(IllegalArgumentException.class, () -> other.getProperty("secret"));
    }

    @Test
    public void aChangedValueIsRefused() {
        final PropertyEncryptor encryptor = new PropertyEncryptor("CHANGEME");
        final String value = encryptor.encrypt("a longer secret");
        final int text = value.lastIndexOf('.', value.lastIndexOf('.') - 1) + 1;
        final char first = value.charAt(text);
        final String changed =
                value.substring(0, text) + (first == 'A' ? 'B' : 'A') + value.substring(text + 1);
        assertThrows(IllegalArgumentException.class, () -> encryptor.decrypt(changed));
    }

    /** As Kubernetes mounts a secret: links to files in a directory that is replaced as a whole. */
    @Test
    public void aDirectoryHasOneFileForEachSecret() throws IOException {
        final Path directory = folder.getRoot().toPath();
        final Path data = Files.createDirectory(directory.resolve("..2026_12_26"));
        Files.writeString(data.resolve("hibernate.connection.password"), "päss word \n");
        Files.writeString(data.resolve("user"), "two\nlines\n\n");
        Files.writeString(data.resolve("key"), "ENC(oZmRK3mEJJdiw95guAEIsg==)\n");
        link(directory.resolve("..data"), data.getFileName());
        for (final String name : new String[] {"hibernate.connection.password", "user", "key"}) {
            link(directory.resolve(name), Path.of("..data", name));
        }
        Files.createDirectory(directory.resolve("subdirectory"));
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", directory.toString());

        assertEquals("päss word ", merged.getProperty("hibernate.connection.password"));
        assertEquals("wins over a properties file", "two\nlines\n", merged.getProperty("user"));
        assertEquals("secret", merged.getProperty("key"));
        assertEquals("bjagg", merged.getProperty("dev.user"));
        assertEquals(props.size() + 2, merged.size());
    }

    /** Windows allows links only with a privilege. Without it, a copy has the same content. */
    private static void link(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (FileSystemException e) {
            final Path source = link.resolveSibling(target);
            Files.copy(source, link);
            if (Files.isDirectory(source)) {
                try (Stream<Path> files = Files.list(source)) {
                    for (Path file : files.toList()) {
                        Files.copy(file, link.resolve(file.getFileName()));
                    }
                }
            }
        }
    }

    @Test
    public void aFileThatIsNotTextIsLeftOut() throws IOException {
        final Path directory = folder.getRoot().toPath();
        Files.write(directory.resolve("portal.p12"), new byte[] {(byte) 0xff, (byte) 0xfe, 0});
        Files.writeString(directory.resolve("user"), "secret");
        propConfig.setProperties(props);
        final ListAppender<ILoggingEvent> log = appender(SecretFiles.class);

        final Properties merged = propConfig.mergeProperties(null, directory.toString());

        assertEquals("secret", merged.getProperty("user"));
        assertFalse(merged.containsKey("portal.p12"));
        assertEquals(1, log.list.size());
        assertEquals(
                "The file portal.p12 is not UTF-8 text and was left out",
                log.list.get(0).getFormattedMessage());
    }

    /** dev.user in a properties file is for the cluster dev, and doesn't replace the secret. */
    @Test
    public void aSecretReplacesTheValueForACluster() throws IOException {
        final Path directory = folder.getRoot().toPath();
        Files.writeString(directory.resolve("user"), "secret");
        propConfig.setProperties(props);
        System.setProperty("cluster", "dev");
        try {
            assertEquals("bjagg", propConfig.mergeProperties(null, null).getProperty("user"));
            assertEquals(
                    "secret",
                    propConfig.mergeProperties(null, directory.toString()).getProperty("user"));

            Files.writeString(directory.resolve("dev.user"), "secret of dev");
            assertEquals(
                    "secret of dev",
                    propConfig.mergeProperties(null, directory.toString()).getProperty("user"));
        } finally {
            System.clearProperty("cluster");
        }
    }

    /** Every way in which the portal reads a property gives the content of the file. */
    @Test
    public void aSecretIsReadAsItIs() throws IOException {
        final List<String> secrets =
                new ArrayList<>(
                        List.of(
                                "a${user}c",
                                "${missing}",
                                "${unclosed",
                                "x\\${user}",
                                "${a ${user}",
                                "${a{b}${user}}",
                                "back\\slash\\"));
        final Random random = new Random(7);
        for (int i = 0; i < 2000; i++) {
            final StringBuilder secret = new StringBuilder();
            for (int j = random.nextInt(12); j >= 0; j--) {
                secret.append("$${{}}\\a:".charAt(random.nextInt(9)));
            }
            secrets.add(secret.toString());
        }
        for (final String secret : secrets) {
            final Properties properties = new Properties();
            properties.setProperty("user", "jwick");
            properties.setProperty("site.copy", "${secret}");
            properties.setProperty("secret", SecretFiles.literal("secret", secret));
            final PortalPropertySourcesPlaceholderConfigurer configurer =
                    new PortalPropertySourcesPlaceholderConfigurer();
            configurer.setProperties(properties);
            configurer.setEnvironment(new StandardEnvironment());
            final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
            beans.registerBeanDefinition(
                    "bean",
                    BeanDefinitionBuilder.genericBeanDefinition(String.class)
                            .addConstructorArgValue("${secret}")
                            .getBeanDefinition());
            configurer.postProcessBeanFactory(beans);

            assertEquals(secret, beans.getBean("bean"));
            assertEquals(secret, beans.resolveEmbeddedValue("${secret:default}"));
            assertEquals(secret, configurer.getPropertyResolver().getProperty("secret"));
            assertEquals(secret, configurer.getPropertiesStartingWith("site.").get("copy"));
        }
    }

    @Test
    public void anEncryptedSecretIsReadAsItIsToo() throws IOException {
        final Path directory = folder.getRoot().toPath();
        Files.writeString(
                directory.resolve("secret"),
                "ENC(" + new PropertyEncryptor("CHANGEME").encrypt("a${user}c") + ")");
        propConfig.setProperties(props);
        assertEquals(
                "a\\${user}c",
                propConfig.mergeProperties("CHANGEME", directory.toString()).getProperty("secret"));
    }

    /** Spring would evaluate it, and its error would have the value. */
    @Test
    public void aSecretWithASpringExpressionStopsTheStart() throws IOException {
        final Path directory = folder.getRoot().toPath();
        Files.writeString(directory.resolve("user"), "hidden#{1}");
        propConfig.setProperties(props);

        final IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> propConfig.mergeProperties(null, directory.toString()));
        assertTrue(e.getMessage(), e.getMessage().contains("secret file user "));
        assertFalse(e.getMessage(), e.getMessage().contains("hidden"));
    }

    private final List<Runnable> cleanup = new ArrayList<>();

    private ListAppender<ILoggingEvent> appender(Class<?> source) {
        final Logger logger = (Logger) LoggerFactory.getLogger(source);
        final ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        cleanup.add(() -> logger.detachAppender(log));
        return log;
    }

    @After
    public void detachAppenders() {
        cleanup.forEach(Runnable::run);
    }

    @Test
    public void aMissingDirectoryStopsTheStart() {
        final String missing = folder.getRoot().toPath().resolve("missing").toString();
        assertThrows(IOException.class, () -> propConfig.mergeProperties(null, missing));
    }

    /** The documentation tells sites to use environment variables for secrets. */
    @Test
    public void anEnvironmentVariableWinsOverAProperty() {
        final StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .replace(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of(
                                        "ORG_APEREO_PORTAL_SOFFIT_JWT_SIGNATUREKEY",
                                        "from the environment")));
        props.setProperty("org.apereo.portal.soffit.jwt.signatureKey", "from the file");
        propConfig.setProperties(props);
        propConfig.setEnvironment(environment);
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerBeanDefinition(
                "key",
                BeanDefinitionBuilder.genericBeanDefinition(String.class)
                        .addConstructorArgValue("${org.apereo.portal.soffit.jwt.signatureKey}")
                        .getBeanDefinition());

        propConfig.postProcessBeanFactory(beans);

        assertEquals("from the environment", beans.getBean("key"));
    }
}
