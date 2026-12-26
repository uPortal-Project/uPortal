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
package org.apereo.portal.session.redis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.AutowiredAnnotationBeanPostProcessor;
import org.springframework.beans.factory.annotation.QualifierAnnotationAutowireCandidateResolver;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.expression.StandardBeanExpressionResolver;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The settings for an encrypted connection, against a TLS server that knows just enough Redis to
 * answer a PING. uPortal-start runs the portal with real servers.
 */
public class RedisTlsTest {

    private static final char[] PASSWORD = "changeit".toCharArray();

    @ClassRule public static final TemporaryFolder FOLDER = new TemporaryFolder();

    private final RedisSessionConfig config = new RedisSessionConfig();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RedisSessionConfig.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private TlsServer server;

    @BeforeClass
    public static void makeCertificates() throws Exception {
        certificate("server", "dns:localhost,ip:127.0.0.1");
        certificate("elsewhere", "dns:redis.example.edu");
        certificate("portal", "dns:portal.example.edu");
    }

    /** Makes name.p12, name.crt and name.key. */
    private static void certificate(String name, String names) throws Exception {
        final Path store = path(name + ".p12");
        final Process keytool =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "keytool")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                name,
                                "-keyalg",
                                "EC",
                                "-dname",
                                "CN=" + name,
                                "-ext",
                                "san=" + names,
                                "-storetype",
                                "PKCS12",
                                "-storepass",
                                new String(PASSWORD),
                                "-keystore",
                                store.toString())
                        .inheritIO()
                        .start();
        assertEquals(0, keytool.waitFor());
        final KeyStore keys = keyStore(name);
        pem(name + ".crt", "CERTIFICATE", keys.getCertificate(name).getEncoded());
        pem(name + ".key", "PRIVATE KEY", keys.getKey(name, PASSWORD).getEncoded());
    }

    private static KeyStore keyStore(String name) throws Exception {
        return KeyStore.getInstance(path(name + ".p12").toFile(), PASSWORD);
    }

    private static void pem(String file, String type, byte[] content) throws IOException {
        final String text =
                Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(content);
        Files.writeString(
                path(file),
                "-----BEGIN " + type + "-----\n" + text + "\n-----END " + type + "-----\n");
    }

    private static Path path(String file) {
        return new File(FOLDER.getRoot(), file).toPath();
    }

    @Before
    public void setUp() {
        log.start();
        logger.addAppender(log);
        set("redisMode", "standalone");
        set("redisHost", "localhost");
        set("redisTimeout", 5000);
    }

    @After
    public void tearDown() throws Exception {
        logger.detachAppender(log);
        if (server != null) {
            server.close();
        }
    }

    private void set(String field, Object value) {
        ReflectionTestUtils.setField(config, field, value);
    }

    private void start(String certificate, String clientCertificate) throws Exception {
        server = new TlsServer(certificate, clientCertificate);
        set("redisPort", server.socket.getLocalPort());
    }

    private String ping() {
        final LettuceConnectionFactory factory =
                (LettuceConnectionFactory) config.redisConnectionFactory();
        factory.afterPropertiesSet();
        factory.start();
        try {
            return factory.getConnection().ping();
        } finally {
            factory.destroy();
        }
    }

    private List<String> warnings() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    @Test
    public void theServerIsReachedWithTlsAndAUser() throws Exception {
        start("server", null);
        set("redisTls", true);
        set("redisTlsCa", path("server.crt").toFile());
        set("redisUsername", "portal");
        set("redisPassword", "secret");

        assertEquals("PONG", ping());
        assertTrue(
                server.commands.toString(), server.commands.contains("HELLO 3 AUTH portal secret"));
        assertEquals(List.of(), warnings());
    }

    @Test
    public void aCertificateThatTheJvmDoesNotTrustIsRefused() throws Exception {
        start("server", null);
        set("redisTls", true);

        assertThrows(RedisConnectionFailureException.class, this::ping);
        assertEquals(List.of(), server.commands);
    }

    @Test
    public void aCertificateForAnotherHostIsRefused() throws Exception {
        start("elsewhere", null);
        set("redisTls", true);
        set("redisTlsCa", path("elsewhere.crt").toFile());

        assertThrows(RedisConnectionFailureException.class, this::ping);
        assertEquals(List.of(), server.commands);
    }

    @Test
    public void thePortalSendsItsOwnCertificate() throws Exception {
        start("server", "portal");
        set("redisTls", true);
        set("redisTlsCa", path("server.crt").toFile());
        assertThrows(RuntimeException.class, this::ping);

        set("redisTlsCertificate", path("portal.crt").toFile());
        set("redisTlsKey", path("portal.key").toFile());
        assertEquals("PONG", ping());
        assertEquals(List.of("CN=portal"), server.clients);
    }

    @Test
    public void aMissingFileStopsTheStart() {
        set("redisTls", true);
        final File missing = path("missing.crt").toFile();
        set("redisTlsCa", missing);

        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> config.redisConnectionFactory());
        assertEquals(
                "org.apereo.portal.session.redis.tls.ca: can't read the file " + missing,
                e.getMessage());
    }

    /** Spring gets the files from the paths in the settings. */
    @Test
    public void theSettingsOfUPortalPropertiesAreUsed() throws Exception {
        start("server", "portal");
        final Properties settings = new Properties();
        final String prefix = "org.apereo.portal.session.redis.";
        settings.setProperty(prefix + "host", "localhost");
        settings.setProperty(prefix + "port", String.valueOf(server.socket.getLocalPort()));
        settings.setProperty(prefix + "tls.enabled", "true");
        settings.setProperty(prefix + "tls.ca", path("server.crt").toString());
        settings.setProperty(prefix + "tls.certificate", path("portal.crt").toString());
        settings.setProperty(prefix + "tls.key", path("portal.key").toString());
        // Only the settings: the beans of the class need more of Redis
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.setAutowireCandidateResolver(new QualifierAnnotationAutowireCandidateResolver());
        beans.setBeanExpressionResolver(new StandardBeanExpressionResolver());
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        placeholders.postProcessBeanFactory(beans);
        final AutowiredAnnotationBeanPostProcessor values =
                new AutowiredAnnotationBeanPostProcessor();
        values.setBeanFactory(beans);
        values.processInjection(config);

        assertEquals("PONG", ping());
        assertEquals(List.of("CN=portal"), server.clients);
    }

    @Test
    public void aCertificateWithoutItsKeyStopsTheStart() {
        set("redisTls", true);
        set("redisTlsCertificate", path("portal.crt").toFile());

        assertThrows(IllegalArgumentException.class, () -> config.redisConnectionFactory());
    }

    @Test
    public void tlsSettingsWithoutTlsStopTheStart() {
        set("redisTlsCa", path("server.crt").toFile());

        assertThrows(IllegalArgumentException.class, () -> config.redisConnectionFactory());
    }

    @Test
    public void sessionsThatLeaveTheComputerWithoutTlsAreLogged() {
        for (final String host : new String[] {"localhost", "127.0.0.1", "::1"}) {
            set("redisHost", host);
            config.redisConnectionFactory();
        }
        set("redisHost", null);
        config.redisConnectionFactory();
        assertEquals(List.of(), warnings());

        set("redisHost", "192.0.2.1");
        config.redisConnectionFactory();
        set("redisMode", "sentinel");
        set("redisSentinelMaster", "portal");
        set("redisSentinelNodes", "192.0.2.2:26379");
        config.redisConnectionFactory();
        set("redisMode", "cluster");
        set("redisClusterNodes", "127.0.0.1:7000,192.0.2.3:7000");
        config.redisConnectionFactory();
        final String rest =
                " without encryption. Set org.apereo.portal.session.redis.tls.enabled=true if the"
                        + " server has TLS";
        assertEquals(
                List.of(
                        "Sessions go to [192.0.2.1]" + rest,
                        "Sessions go to [192.0.2.2]" + rest,
                        "Sessions go to [192.0.2.3]" + rest),
                warnings());

        set("redisTls", true);
        config.redisConnectionFactory();
        assertEquals(3, warnings().size());
    }

    /** Answers one connection after the other. */
    private static final class TlsServer implements AutoCloseable {
        final List<String> commands = new CopyOnWriteArrayList<>();
        final List<String> clients = new CopyOnWriteArrayList<>();
        final SSLServerSocket socket;
        private final Thread thread = new Thread(this::run, "tls-server");

        TlsServer(String certificate, String clientCertificate) throws Exception {
            final KeyManagerFactory keys =
                    KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(keyStore(certificate), PASSWORD);
            final SSLContext context = SSLContext.getInstance("TLS");
            TrustManagerFactory trusted = null;
            if (clientCertificate != null) {
                final KeyStore client = KeyStore.getInstance("PKCS12");
                client.load(null, null);
                client.setCertificateEntry(
                        "client", keyStore(clientCertificate).getCertificate(clientCertificate));
                trusted =
                        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                trusted.init(client);
            }
            context.init(
                    keys.getKeyManagers(),
                    trusted == null ? null : trusted.getTrustManagers(),
                    null);
            socket =
                    (SSLServerSocket)
                            context.getServerSocketFactory()
                                    .createServerSocket(0, 10, InetAddress.getLoopbackAddress());
            socket.setNeedClientAuth(clientCertificate != null);
            thread.start();
        }

        private void run() {
            while (!socket.isClosed()) {
                try (SSLSocket client = (SSLSocket) socket.accept()) {
                    client.setSoTimeout(10_000);
                    serve(client);
                } catch (IOException e) {
                    // The client refused the certificate or closed the connection
                }
            }
        }

        private void serve(SSLSocket client) throws IOException {
            final BufferedReader in =
                    new BufferedReader(
                            new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            try {
                clients.add(client.getSession().getPeerPrincipal().getName());
            } catch (SSLPeerUnverifiedException e) {
                // No certificate was asked for
            }
            while (line != null) {
                // *<count>, then $<length> and the text for each word
                final List<String> words = new ArrayList<>();
                for (int i = Integer.parseInt(line.substring(1)); i > 0; i--) {
                    in.readLine();
                    words.add(in.readLine());
                }
                commands.add(String.join(" ", words));
                client.getOutputStream()
                        .write(answer(words.get(0)).getBytes(StandardCharsets.UTF_8));
                line = in.readLine();
            }
        }

        private static String answer(String command) {
            return switch (command) {
                case "HELLO" ->
                        "%6\r\n+server\r\n+redis\r\n+version\r\n+7.2.17\r\n+proto\r\n:3\r\n"
                                + "+id\r\n:1\r\n+mode\r\n+standalone\r\n+role\r\n+master\r\n";
                case "PING" -> "+PONG\r\n";
                default -> "+OK\r\n";
            };
        }

        @Override
        public void close() throws Exception {
            socket.close();
            thread.join(15_000);
        }
    }
}
