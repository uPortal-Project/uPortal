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
package org.apereo.portal.security.provider.cas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URL;
import java.util.Properties;
import org.apereo.cas.client.proxy.ProxyRetriever;
import org.apereo.cas.client.validation.TicketValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

/** What securityContext.xml does with a CAS server that accepts connections and never answers. */
public class CasTimeoutsTest {
    private static final String VALIDATOR = "cas.ticketValidationFilter.ticketValidator.";

    private ServerSocket silentCas;

    @BeforeEach
    public void setUp() throws IOException {
        silentCas = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    }

    @AfterEach
    public void tearDown() throws IOException {
        silentCas.close();
    }

    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSignInGivesUpASilentCas() {
        final TicketValidator validator = validator(true);

        assertThrows(
                RuntimeException.class,
                () -> validator.validate("ST-1", "http://localhost/uPortal/Login"));
    }

    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aProxyTicketGivesUpASilentCas() {
        final ProxyRetriever proxy =
                (ProxyRetriever) ReflectionTestUtils.getField(validator(true), "proxyRetriever");

        assertThrows(
                RuntimeException.class,
                () -> proxy.getProxyTicketIdFor("PGT-1", "http://localhost/mail"));
    }

    @Test
    public void thereIsALimitWithoutAnySettingAlsoInAStoredSession() throws Exception {
        final TimeLimitedConnectionFactory factory =
                beans(false).getBean(TimeLimitedConnectionFactory.class);
        final ByteArrayOutputStream stored = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(stored)) {
            out.writeObject(factory);
        }
        try (ObjectInputStream in =
                new ObjectInputStream(new ByteArrayInputStream(stored.toByteArray()))) {
            final HttpURLConnection connection =
                    ((TimeLimitedConnectionFactory) in.readObject())
                            .buildHttpURLConnection(new URL(address()).openConnection());

            assertEquals(5000, connection.getConnectTimeout());
            assertEquals(10000, connection.getReadTimeout());
        }
    }

    private TicketValidator validator(boolean shortLimits) {
        return (TicketValidator)
                ReflectionTestUtils.getField(
                        beans(shortLimits).getBean("ticketValidationFilter"), "ticketValidator");
    }

    private String address() {
        return "http://"
                + silentCas.getInetAddress().getHostAddress()
                + ":"
                + silentCas.getLocalPort()
                + "/cas";
    }

    /** Only the beans that a test asks for are made */
    private DefaultListableBeanFactory beans(boolean shortLimits) {
        final Properties settings = new Properties();
        settings.setProperty("portal.allServerNames", "localhost");
        settings.setProperty(VALIDATOR + "server", address());
        if (shortLimits) {
            settings.setProperty(VALIDATOR + "connectTimeout", "300");
            settings.setProperty(VALIDATOR + "readTimeout", "300");
        }
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beans)
                .loadBeanDefinitions(
                        new ClassPathResource("properties/contexts/securityContext.xml"));
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        placeholders.setIgnoreUnresolvablePlaceholders(true);
        placeholders.postProcessBeanFactory(beans);
        return beans;
    }
}
