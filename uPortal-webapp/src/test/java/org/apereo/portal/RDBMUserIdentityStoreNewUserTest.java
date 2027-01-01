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
package org.apereo.portal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.jdbc.PortalDbMetadataLocator;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.spring.locator.CounterStoreLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The account that the portal makes when somebody signs in for the first time, on a database with
 * the portal's constraints.
 */
public class RDBMUserIdentityStoreNewUserTest {
    private static final int BROWSERS = 8;

    private final AtomicInteger ids = new AtomicInteger(100);
    private final RDBMUserIdentityStore store = new RDBMUserIdentityStore();
    private JdbcTemplate jdbc;
    private CounterStoreLocator counterStore;
    private PortalDbMetadataLocator metadata;

    @BeforeEach
    public void setUp() throws Exception {
        new PersonFactory().init();
        final DriverManagerDataSource database =
                new DriverManagerDataSource("jdbc:hsqldb:mem:newUser;hsqldb.tx=mvcc", "sa", "");
        jdbc = new JdbcTemplate(database);
        jdbc.execute(
                "CREATE TABLE UP_USER (USER_ID INTEGER PRIMARY KEY, USER_NAME VARCHAR(100),"
                        + " USER_DFLT_LAY_ID INTEGER, NEXT_STRUCT_ID INTEGER,"
                        + " LST_CHAN_UPDT_DT TIMESTAMP,"
                        + " CONSTRAINT UPU_USER_NAME UNIQUE (USER_NAME))");
        jdbc.execute(
                "CREATE TABLE UP_USER_PROFILE (USER_ID INTEGER, PROFILE_ID INTEGER,"
                        + " PROFILE_FNAME VARCHAR(50), PROFILE_NAME VARCHAR(50),"
                        + " DESCRIPTION VARCHAR(100), LAYOUT_ID INTEGER, STRUCTURE_SS_ID INTEGER,"
                        + " THEME_SS_ID INTEGER, PRIMARY KEY (USER_ID, PROFILE_ID))");
        jdbc.update("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (0, 'system')");
        jdbc.update("INSERT INTO UP_USER_PROFILE VALUES (0, 1, 'default', 'Web', '', 0, 4, 3)");
        jdbc.update("INSERT INTO UP_USER_PROFILE VALUES (0, 2, 'mobile', 'Phone', '', 0, 6, 5)");

        final ICounterStore counters = mock(ICounterStore.class);
        when(counters.getNextId(anyString())).thenAnswer(call -> ids.incrementAndGet());
        counterStore = new CounterStoreLocator(counters);
        counterStore.afterPropertiesSet();
        final IDatabaseMetadata databaseMetadata = mock(IDatabaseMetadata.class);
        when(databaseMetadata.supportsTransactions()).thenReturn(true);
        metadata = new PortalDbMetadataLocator(databaseMetadata);
        metadata.afterPropertiesSet();

        store.setDataSource(database);
        store.setPlatformTransactionManager(new DataSourceTransactionManager(database));
        store.setUserLockCache(new ConcurrentMapCache("locks"));
    }

    @AfterEach
    public void tearDown() throws Exception {
        metadata.destroy();
        counterStore.destroy();
        jdbc.execute("SHUTDOWN");
    }

    @Test
    public void severalFirstSignInsOfAUserAtOnceGiveOneAccount() throws Exception {
        final ExecutorService browsers = Executors.newFixedThreadPool(BROWSERS);
        try {
            for (int user = 0; user < 10; user++) {
                final String name = "new-" + user;
                final CyclicBarrier together = new CyclicBarrier(BROWSERS);
                final List<Future<Integer>> signIns = new ArrayList<>();
                for (int browser = 0; browser < BROWSERS; browser++) {
                    signIns.add(
                            browsers.submit(
                                    () -> {
                                        together.await();
                                        return store.getPortalUID(person(name), true);
                                    }));
                }

                final Set<Integer> accounts = new HashSet<>();
                for (final Future<Integer> signIn : signIns) {
                    accounts.add(signIn.get());
                }

                assertEquals(Collections.singleton(store.getPortalUserId(name)), accounts);
            }
        } finally {
            browsers.shutdownNow();
        }
    }

    @Test
    public void aNewUserGetsTheProfilesOfThePortal() {
        final int account = store.getPortalUID(person("zoë"), true);

        assertEquals("zoë", store.getPortalUserName(account));
        assertEquals(
                Arrays.asList("default 4 3", "mobile 6 5"),
                jdbc.queryForList(
                        "SELECT PROFILE_FNAME || ' ' || STRUCTURE_SS_ID || ' ' || THEME_SS_ID"
                                + " FROM UP_USER_PROFILE WHERE USER_ID = ? AND LAYOUT_ID IS NULL"
                                + " ORDER BY PROFILE_FNAME",
                        String.class,
                        account));
        assertEquals(account, store.getPortalUID(person("zoë"), true), "the next sign-in");
    }

    @Test
    public void anUnknownUserIsRefusedWhenThePortalMakesNoAccounts() {
        assertThrows(
                AuthorizationException.class, () -> store.getPortalUID(person("stranger"), false));

        assertEquals(
                Integer.valueOf(1),
                jdbc.queryForObject("SELECT COUNT(*) FROM UP_USER", Integer.class));
    }

    private static IPerson person(String name) {
        final IPerson person = new PersonImpl();
        person.setAttribute(IPerson.USERNAME, name);
        return person;
    }
}
