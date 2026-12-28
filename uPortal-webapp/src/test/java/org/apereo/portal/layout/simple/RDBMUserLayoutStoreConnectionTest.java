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
package org.apereo.portal.layout.simple;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.google.common.cache.CacheBuilder;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.CounterStoreLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

/**
 * Requests that each hold a connection and ask for another one can take the whole pool, and then
 * wait for each other until they fail. So the store takes one connection at a time.
 */
public class RDBMUserLayoutStoreConnectionTest {
    private static final int USER_ID = 9001;
    private static final int SYSTEM_USER_ID = 0;

    private EmbeddedDatabase database;
    private JdbcTemplate jdbcTemplate;
    private CountingDataSource dataSource;
    private RDBMUserLayoutStore store;
    private IPerson person;
    private LocaleManager localeManager;

    @Before
    public void setUp() {
        database =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        jdbcTemplate = new JdbcTemplate(database);
        jdbcTemplate.execute(
                "CREATE TABLE UP_USER (USER_ID integer NOT NULL, USER_NAME varchar(100),"
                        + " USER_DFLT_LAY_ID integer, NEXT_STRUCT_ID integer,"
                        + " PRIMARY KEY (USER_ID))");
        jdbcTemplate.execute(
                "CREATE TABLE UP_USER_PROFILE (USER_ID integer NOT NULL,"
                        + " PROFILE_ID integer NOT NULL, PROFILE_FNAME varchar(100),"
                        + " PROFILE_NAME varchar(100), DESCRIPTION varchar(100),"
                        + " LAYOUT_ID integer, STRUCTURE_SS_ID integer, THEME_SS_ID integer,"
                        + " PRIMARY KEY (USER_ID, PROFILE_ID))");
        jdbcTemplate.update(
                "INSERT INTO UP_USER (USER_ID, USER_NAME, NEXT_STRUCT_ID) VALUES (?, 'system', 0)",
                SYSTEM_USER_ID);
        jdbcTemplate.update(
                "INSERT INTO UP_USER (USER_ID, USER_NAME, NEXT_STRUCT_ID) VALUES (?, 'student', 0)",
                USER_ID);
        insertProfile(SYSTEM_USER_ID, 1, 1, 7, 8);

        dataSource = new CountingDataSource(database);
        store =
                mock(
                        RDBMUserLayoutStore.class,
                        withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        store.setPlatformTransactionManager(new DataSourceTransactionManager(dataSource));
        store.setDataSource(dataSource);
        final LocaleManagerFactory localeManagerFactory = mock(LocaleManagerFactory.class);
        store.setLocaleManagerFactory(localeManagerFactory);
        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(any()))
                .thenAnswer(
                        call -> {
                            useAConnection();
                            return new Locale[] {
                                call.getArgument(0) == person ? Locale.FRENCH : Locale.GERMAN
                            };
                        });
        store.setLocaleStore(localeStore);
        person = mock(IPerson.class);
        when(person.getID()).thenReturn(USER_ID);
        when(person.getUserName()).thenReturn("student");
        localeManager = mock(LocaleManager.class);
        when(localeManagerFactory.createLocaleManager(
                        person, Collections.singletonList(Locale.FRENCH)))
                .thenReturn(localeManager);
    }

    @After
    public void tearDown() {
        database.shutdown();
    }

    private void insertProfile(
            int userId, int profileId, int layoutId, Integer structure, Integer theme) {
        jdbcTemplate.update(
                "INSERT INTO UP_USER_PROFILE (USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME,"
                        + " DESCRIPTION, LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID)"
                        + " VALUES (?, ?, 'default', 'Default', 'The default', ?, ?, ?)",
                userId,
                profileId,
                layoutId,
                structure,
                theme);
    }

    /** As the locale store, the counter and the portlet definitions do. */
    private void useAConnection() {
        new JdbcTemplate(dataSource).queryForObject("SELECT COUNT(*) FROM UP_USER", Integer.class);
    }

    private void assertOneConnectionAtATime() {
        assertEquals("Connections open at once", 1, dataSource.mostOpen.get());
        assertEquals("Connections still open", 0, dataSource.open.get());
    }

    /** The first sign-in of a person stores a copy of the system user's profile. */
    @Test
    public void testFirstProfile() throws Exception {
        final CounterStoreLocator locator =
                new CounterStoreLocator(
                        name -> {
                            useAConnection();
                            return 42;
                        });
        locator.afterPropertiesSet();
        final UserProfile created;
        try {
            created = store.getUserProfileByFname(person, "default");
        } finally {
            locator.destroy();
        }

        assertOneConnectionAtATime();
        assertEquals(42, created.getProfileId());
        assertEquals("default", created.getProfileFname());
        assertEquals("Default", created.getProfileName());
        assertEquals("The default", created.getProfileDescription());
        assertEquals(0, created.getLayoutId());
        assertEquals(7, created.getStructureStylesheetId());
        assertEquals(8, created.getThemeStylesheetId());
        assertSame(localeManager, created.getLocaleManager());
        assertEquals(
                Integer.valueOf(1),
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM UP_USER_PROFILE WHERE USER_ID=? AND PROFILE_ID=42"
                                + " AND PROFILE_FNAME='default' AND LAYOUT_ID=0"
                                + " AND STRUCTURE_SS_ID=7 AND THEME_SS_ID=8",
                        Integer.class,
                        USER_ID));
    }

    @Test
    public void testStoredProfile() {
        insertProfile(USER_ID, 5, 3, 17, 18);

        final UserProfile profile = store.getUserProfileByFname(person, "default");

        assertOneConnectionAtATime();
        assertEquals(5, profile.getProfileId());
        assertEquals(3, profile.getLayoutId());
        assertEquals(17, profile.getStructureStylesheetId());
        assertEquals(18, profile.getThemeStylesheetId());
        assertSame(localeManager, profile.getLocaleManager());
    }

    /** A stylesheet that is missing comes from the system user's profile. */
    @Test
    public void testStoredProfileWithoutStylesheets() {
        insertProfile(USER_ID, 5, 3, null, null);

        final UserProfile profile = store.getUserProfileByFname(person, "default");

        assertOneConnectionAtATime();
        assertEquals(5, profile.getProfileId());
        assertEquals(7, profile.getStructureStylesheetId());
        assertEquals(8, profile.getThemeStylesheetId());
    }

    @Test
    public void testMissingStylesheetOfTheSystemUser() {
        jdbcTemplate.update("UPDATE UP_USER_PROFILE SET THEME_SS_ID=NULL");

        final IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () -> store.getUserProfileByFname(person, "default"));
        assertEquals("The system user profile has no theme stylesheet Id.", e.getMessage());
    }

    @Test
    public void testProfileThatNobodyHas() {
        final RuntimeException e =
                assertThrows(
                        RuntimeException.class,
                        () -> store.getUserProfileByFname(person, "unknown"));
        assertEquals(
                "Unable to find User Profile for userId 0 and profile unknown", e.getMessage());
    }

    /** An import or export asks for the same profile again and again. */
    @Test
    public void testProfileInTheCacheOfAnImport() {
        insertProfile(USER_ID, 5, 3, 17, 18);
        store.setProfileImportExportCache(CacheBuilder.newBuilder().build());
        try {
            final UserProfile profile = store.getUserProfileByFname(person, "default");
            assertSame(profile, store.getUserProfileByFname(person, "default"));
        } finally {
            store.setProfileImportExportCache(null);
        }
    }

    /** Counts the connections that are open at once. */
    private static class CountingDataSource extends DelegatingDataSource {
        final AtomicInteger open = new AtomicInteger();
        final AtomicInteger mostOpen = new AtomicInteger();

        CountingDataSource(DataSource dataSource) {
            super(dataSource);
        }

        @Override
        public Connection getConnection() throws SQLException {
            final Connection connection = super.getConnection();
            mostOpen.accumulateAndGet(open.incrementAndGet(), Math::max);
            return (Connection)
                    Proxy.newProxyInstance(
                            Connection.class.getClassLoader(),
                            new Class<?>[] {Connection.class},
                            (proxy, method, args) -> {
                                if ("close".equals(method.getName())) {
                                    open.decrementAndGet();
                                }
                                try {
                                    return method.invoke(connection, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
        }
    }
}
