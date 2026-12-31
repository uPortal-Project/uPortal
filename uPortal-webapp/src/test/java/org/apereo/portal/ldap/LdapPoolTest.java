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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.naming.CommunicationException;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.DirContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.pool2.factory.PooledContextSource;

/** The connection pool of ldapContext.xml, on connections that can stop answering. */
public class LdapPoolTest {

    private static final int IDLE = 3;

    private final Set<DirContext> open = ConcurrentHashMap.newKeySet();
    private final Set<DirContext> dead = ConcurrentHashMap.newKeySet();
    private final AtomicInteger waits = new AtomicInteger();
    private final ExecutorService threads = Executors.newFixedThreadPool(IDLE);
    private volatile boolean silent;

    private GenericXmlApplicationContext context;
    private PooledContextSource pool;

    @BeforeEach
    public void setUp() throws Exception {
        context = new GenericXmlApplicationContext();
        context.getEnvironment()
                .getPropertySources()
                .addFirst(
                        new MapPropertySource(
                                "test",
                                Collections.singletonMap(
                                        "ldap.defaultLdapContext.url", "ldap://localhost")));
        context.registerBean(PropertySourcesPlaceholderConfigurer.class);
        context.load("classpath:/properties/contexts/ldapContext.xml");
        context.refresh();
        pool = context.getBean("defaultLdapContext", PooledContextSource.class);
        final ContextSource directory = mock(ContextSource.class);
        when(directory.getReadOnlyContext()).thenAnswer(i -> connection());
        pool.setContextSource(directory);

        final List<DirContext> used = new ArrayList<>();
        for (int i = 0; i < IDLE; i++) {
            used.add(pool.getReadOnlyContext());
        }
        for (final DirContext connection : used) {
            connection.close();
        }
        assertEquals(IDLE, pool.getNumIdleRead());
    }

    @AfterEach
    public void tearDown() {
        threads.shutdownNow();
        context.close();
    }

    /** The directory is fine. Several users come at once after the first one */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void usersGetNewConnectionsWhenAFirewallDroppedTheIdleOnes() throws Exception {
        dead.addAll(open);

        assertNotNull(pool.getReadOnlyContext());
        assertEquals(1, waits.get());

        final List<Future<DirContext>> users = new ArrayList<>();
        for (int i = 0; i < IDLE; i++) {
            users.add(threads.submit(pool::getReadOnlyContext));
        }
        for (final Future<DirContext> user : users) {
            assertNotNull(user.get());
        }
        assertEquals(1, waits.get());
    }

    /** One for an idle connection, and one for the new one */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    public void aSilentDirectoryCostsTwoWaits() {
        dead.addAll(open);
        silent = true;

        assertThrows(RuntimeException.class, pool::getReadOnlyContext);
        assertEquals(2, waits.get());
    }

    private DirContext connection() throws NamingException {
        final DirContext[] self = new DirContext[1];
        self[0] =
                mock(
                        DirContext.class,
                        i -> {
                            if (!i.getMethod().getName().equals("search")) {
                                return null;
                            }
                            if (dead.contains(self[0])) {
                                waits.incrementAndGet();
                                Thread.sleep(1100);
                                throw new CommunicationException("LDAP response read timed out");
                            }
                            final NamingEnumeration<?> found = mock(NamingEnumeration.class);
                            when(found.hasMore()).thenReturn(true);
                            return found;
                        });
        open.add(self[0]);
        if (silent) {
            dead.add(self[0]);
        }
        return self[0];
    }
}
