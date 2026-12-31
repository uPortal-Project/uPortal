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
package org.apereo.portal.ldap;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.persondir.support.FailureNotingMergingPersonAttributeDao;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.services.persondir.support.ldap.LdapPersonAttributeDao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.support.AbstractContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/** What ldapContext.xml does with a directory that accepts connections and never answers. */
public class LdapContextTimeoutsTest {
    private static final String TIMEOUTS = "ldap.defaultLdapContext.";

    private ServerSocket silentDirectory;

    @BeforeEach
    public void setUp() throws IOException {
        silentDirectory = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    }

    @AfterEach
    public void tearDown() throws IOException {
        silentDirectory.close();
    }

    /** Without a limit, the call never returns, and a sign-in waits for it */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSilentDirectoryIsGivenUp() {
        final Map<String, Object> settings = new HashMap<>();
        settings.put(TIMEOUTS + "connectTimeout", "300");
        settings.put(TIMEOUTS + "readTimeout", "300");
        try (GenericXmlApplicationContext context = ldapContext(settings)) {
            final ContextSource attributes =
                    context.getBean("defaultLdapContext", ContextSource.class);
            assertThrows(Exception.class, attributes::getReadOnlyContext);

            final ILdapServer signIn = context.getBean("defaultLdapServer", ILdapServer.class);
            assertThrows(Exception.class, signIn::getConnection);
        }
    }

    /** The older pool tested a connection under its lock, and the callers waited one by one */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void callersDoNotWaitForEachOther() throws Exception {
        final int callers = 10;
        final Map<String, Object> settings = new HashMap<>();
        settings.put(TIMEOUTS + "connectTimeout", "1000");
        settings.put(TIMEOUTS + "readTimeout", "1000");
        final ExecutorService threads = Executors.newFixedThreadPool(callers);
        try (GenericXmlApplicationContext context = ldapContext(settings)) {
            final ContextSource attributes =
                    context.getBean("defaultLdapContext", ContextSource.class);
            final long start = System.nanoTime();
            final List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                calls.add(threads.submit(attributes::getReadOnlyContext));
            }
            for (final Future<?> call : calls) {
                assertThrows(ExecutionException.class, call::get);
            }

            final long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);
            assertTrue(seconds < callers / 2, callers + " callers took " + seconds + " s");
        } finally {
            threads.shutdownNow();
        }
    }

    /**
     * They would wait until the connection of the first caller has failed, and then try one by one
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void callersWithoutAFreeConnectionGiveUp() throws Exception {
        final Map<String, Object> settings = new HashMap<>();
        settings.put(TIMEOUTS + "connectTimeout", "5000");
        settings.put(TIMEOUTS + "readTimeout", "5000");
        settings.put(TIMEOUTS + "pool.maxActive", "1");
        settings.put(TIMEOUTS + "pool.maxWait", "100");
        final int callers = 4;
        final ExecutorService threads = Executors.newFixedThreadPool(callers);
        try (GenericXmlApplicationContext context = ldapContext(settings)) {
            final ContextSource attributes =
                    context.getBean("defaultLdapContext", ContextSource.class);
            final List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                calls.add(threads.submit(attributes::getReadOnlyContext));
            }

            int withoutAConnection = 0;
            for (final Future<?> call : calls) {
                Throwable cause = assertThrows(ExecutionException.class, call::get);
                while (cause.getCause() != null) {
                    cause = cause.getCause();
                }
                if (cause instanceof NoSuchElementException) {
                    withoutAConnection++;
                }
            }
            assertEquals(callers - 1, withoutAConnection);
        } finally {
            threads.shutdownNow();
        }
    }

    /**
     * Java sends nothing for an anonymous login, so the first wait is the pool's test of the new
     * connection
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSilentDirectoryIsLeftOutAfterAnAnonymousLogin() throws Exception {
        final Map<String, Object> settings = new HashMap<>();
        settings.put(TIMEOUTS + "readTimeout", "300");
        settings.put(TIMEOUTS + "user", "");
        settings.put(TIMEOUTS + "password", "");
        try (GenericXmlApplicationContext context = ldapContext(settings)) {
            final LdapPersonAttributeDao ldap = new LdapPersonAttributeDao();
            ldap.setContextSource(context.getBean("defaultLdapContext", ContextSource.class));
            ldap.setQueryAttributeMapping(Collections.singletonMap("username", "uid"));
            ldap.afterPropertiesSet();
            final FailureNotingMergingPersonAttributeDao attributes =
                    new FailureNotingMergingPersonAttributeDao();
            attributes.setPersonAttributeDaos(Collections.singletonList(ldap));

            for (final String person : new String[] {"zoe", "amy", "zoe"}) {
                try (SourceFailures.Recorder failures = SourceFailures.record()) {
                    assertNull(attributes.getPerson(person, null));
                    assertFalse(failures.isEmpty());
                }
            }
        }

        int connections = 0;
        silentDirectory.setSoTimeout(200);
        try {
            for (; ; connections++) {
                silentDirectory.accept().close();
            }
        } catch (SocketTimeoutException e) {
            assertEquals(1, connections);
        }
    }

    @Test
    public void thereIsALimitWithoutAnySetting() {
        try (GenericXmlApplicationContext context = ldapContext(Collections.emptyMap())) {
            final Map<String, Object> limits = new HashMap<>();
            limits.put("com.sun.jndi.ldap.connect.timeout", "3000");
            limits.put("com.sun.jndi.ldap.read.timeout", "5000");

            assertEquals(limits, environment(context.getBean("defaultLdapContext_target")));
            assertEquals(
                    limits,
                    environment(
                            context.getBean(ContextSourceLdapServerImpl.class).getContextSource()));
        }
    }

    private static Object environment(Object contextSource) {
        return ReflectionTestUtils.getField(contextSource, AbstractContextSource.class, "baseEnv");
    }

    private GenericXmlApplicationContext ldapContext(Map<String, Object> settings) {
        final Map<String, Object> properties = new HashMap<>(settings);
        properties.putIfAbsent(TIMEOUTS + "user", "cn=portal");
        properties.putIfAbsent(TIMEOUTS + "password", "portal");
        properties.put(
                TIMEOUTS + "url",
                "ldap://"
                        + silentDirectory.getInetAddress().getHostAddress()
                        + ":"
                        + silentDirectory.getLocalPort());
        final GenericXmlApplicationContext context = new GenericXmlApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(new MapPropertySource("test", properties));
        context.registerBean(PropertySourcesPlaceholderConfigurer.class);
        context.load("classpath:/properties/contexts/ldapContext.xml");
        context.refresh();
        return context;
    }
}
