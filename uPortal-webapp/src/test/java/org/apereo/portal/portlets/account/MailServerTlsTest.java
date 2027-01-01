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
package org.apereo.portal.portlets.account;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import java.io.File;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.Properties;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;

/**
 * The settings for an encrypted connection to the mail server, with the mail sender of {@code
 * userContext.xml} and GreenMail. Its certificate is for localhost and not for 127.0.0.1.
 */
public class MailServerTlsTest {

    /** Where GreenMail looks for its certificate, once in each JVM */
    private static final String KEY_STORE = "greenmail.tls.keystore.file";

    @TempDir public static File FOLDER;

    private static SSLSocketFactory trusting;

    private final Properties settings = new Properties();
    private final Logger logger = (Logger) LoggerFactory.getLogger(PortalMailSender.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private GreenMail server;

    @BeforeAll
    public static void makeCertificate() throws Exception {
        final File store = new File(FOLDER, "mail.p12");
        final Process keytool =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "keytool")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                "mail",
                                "-keyalg",
                                "EC",
                                "-dname",
                                "CN=mail",
                                "-ext",
                                "san=dns:localhost",
                                "-storetype",
                                "PKCS12",
                                "-storepass",
                                "changeit",
                                "-keystore",
                                store.toString())
                        .inheritIO()
                        .start();
        assertEquals(0, keytool.waitFor());
        System.setProperty(KEY_STORE, store.toString());

        final TrustManagerFactory trusted =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        // The entry with the key isn't a certificate to trust, so copy it
        final KeyStore certificates = KeyStore.getInstance("PKCS12");
        certificates.load(null, null);
        certificates.setCertificateEntry(
                "mail",
                KeyStore.getInstance(store, "changeit".toCharArray()).getCertificate("mail"));
        trusted.init(certificates);
        final SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trusted.getTrustManagers(), null);
        trusting = context.getSocketFactory();
    }

    @AfterAll
    public static void clearProperty() {
        System.clearProperty(KEY_STORE);
    }

    @BeforeEach
    public void setUp() {
        log.start();
        logger.addAppender(log);
        settings.setProperty("org.apereo.portal.email.host", "localhost");
        settings.setProperty("org.apereo.portal.email.fromAddress", "portal@example.org");
    }

    @AfterEach
    public void tearDown() {
        logger.detachAppender(log);
        if (server != null) {
            server.stop();
        }
    }

    private void start(String protocol) {
        server = new GreenMail(new ServerSetup(0, "localhost", protocol));
        server.setUser("portal@example.org", "portal", "secret");
        server.start();
        final int port =
                (protocol.equals(ServerSetup.PROTOCOL_SMTPS) ? server.getSmtps() : server.getSmtp())
                        .getPort();
        settings.setProperty("org.apereo.portal.email.port", String.valueOf(port));
    }

    private void set(String setting, String value) {
        settings.setProperty("org.apereo.portal.email." + setting, value);
    }

    /** The bean of userContext.xml */
    private PortalMailSender sender() {
        final DefaultListableBeanFactory context = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(context)
                .loadBeanDefinitions(new ClassPathResource("properties/contexts/userContext.xml"));
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        placeholders.setIgnoreUnresolvablePlaceholders(true);
        placeholders.postProcessBeanFactory(context);
        return context.getBean("passwordResetMailSender", PortalMailSender.class);
    }

    /** As if the JVM trusted the certificate of the test */
    private static PortalMailSender trusting(PortalMailSender sender) {
        for (final String protocol : List.of("smtp", "smtps")) {
            sender.getJavaMailProperties().put("mail." + protocol + ".ssl.socketFactory", trusting);
        }
        return sender;
    }

    private static void send(PortalMailSender sender) {
        final SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom("portal@example.org");
        mail.setTo("rhea@example.org");
        mail.setSubject("Test");
        mail.setText("Test");
        sender.send(mail);
    }

    private void assertOneMail() {
        assertEquals(1, server.getReceivedMessages().length);
    }

    private void assertRefused(PortalMailSender sender, String reason) {
        final MailException e = assertThrows(MailException.class, () -> send(sender));
        final StringBuilder messages = new StringBuilder(e.toString());
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            messages.append('\n').append(cause);
        }
        for (final Exception failed :
                e instanceof org.springframework.mail.MailSendException
                        ? ((org.springframework.mail.MailSendException) e).getMessageExceptions()
                        : new Exception[0]) {
            messages.append('\n').append(failed);
        }
        assertTrue(messages.toString().contains(reason), messages.toString());
        assertEquals(0, server.getReceivedMessages().length);
    }

    private List<String> warnings() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    @Test
    public void startTlsSendsAMailWithAUserAndPassword() {
        start(ServerSetup.PROTOCOL_SMTP);
        set("starttls", "true");
        set("username", "portal");
        set("password", "secret");

        send(trusting(sender()));

        assertOneMail();
        assertEquals(List.of(), warnings());

        set("password", "wrong");
        final PortalMailSender wrong = trusting(sender());
        assertThrows(MailAuthenticationException.class, () -> send(wrong));
    }

    @Test
    public void smtpsSendsAMail() {
        start(ServerSetup.PROTOCOL_SMTPS);
        set("protocol", "smtps");

        send(trusting(sender()));

        assertOneMail();
    }

    @Test
    public void aCertificateThatTheJvmDoesNotTrustIsRefused() {
        start(ServerSetup.PROTOCOL_SMTP);
        set("starttls", "true");
        assertRefused(sender(), "unable to find valid certification path");
    }

    @Test
    public void aCertificateForAnotherHostIsRefused() {
        start(ServerSetup.PROTOCOL_SMTP);
        set("host", "127.0.0.1");
        set("starttls", "true");
        assertRefused(trusting(sender()), "127.0.0.1");
    }

    @Test
    public void smtpsRefusesACertificateForAnotherHost() {
        start(ServerSetup.PROTOCOL_SMTPS);
        set("host", "127.0.0.1");
        set("protocol", "smtps");
        assertRefused(trusting(sender()), "127.0.0.1");
    }

    @Test
    public void credentialsWithoutEncryptionAreLogged() {
        set("username", "portal");
        set("password", "secret");
        sender();
        assertEquals(List.of(), warnings(), "on this computer");

        set("host", "192.0.2.1");
        sender();
        assertEquals(
                List.of(
                        "The user name and password for the mail server 192.0.2.1 are sent without"
                                + " encryption. Set org.apereo.portal.email.starttls=true or"
                                + " org.apereo.portal.email.protocol=smtps"),
                warnings());

        set("starttls", "true");
        sender();
        set("starttls", "false");
        set("protocol", "smtps");
        sender();
        assertEquals(1, warnings().size());
    }

    @Test
    public void settingsThatContradictEachOtherStopTheStart() {
        set("username", "portal");
        assertThrows(BeanCreationException.class, this::sender);

        set("username", "");
        set("starttls", "true");
        set("protocol", "smtps");
        assertThrows(BeanCreationException.class, this::sender);
    }
}
