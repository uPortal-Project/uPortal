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
import static org.mockito.Mockito.doAnswer;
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
import org.apereo.portal.IUserProfile;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.LayoutStructure;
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
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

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
        jdbcTemplate.execute(
                "CREATE TABLE UP_USER_LAYOUT (LAYOUT_ID integer NOT NULL,"
                        + " USER_ID integer NOT NULL, INIT_STRUCT_ID integer,"
                        + " PRIMARY KEY (LAYOUT_ID, USER_ID))");
        jdbcTemplate.execute(
                "CREATE TABLE UP_LAYOUT_STRUCT (USER_ID integer NOT NULL,"
                        + " LAYOUT_ID integer NOT NULL, STRUCT_ID integer NOT NULL,"
                        + " NEXT_STRUCT_ID integer, CHLD_STRUCT_ID integer, CHAN_ID integer,"
                        + " NAME varchar(35), TYPE varchar(35), HIDDEN varchar(1),"
                        + " IMMUTABLE varchar(1), UNREMOVABLE varchar(1),"
                        + " PRIMARY KEY (LAYOUT_ID, USER_ID, STRUCT_ID))");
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

    @Test
    public void testLayout() {
        insertProfile(USER_ID, 5, 3, 17, 18);
        insertLayout(USER_ID, 3, "own");

        assertEquals("own", loadedFolders());
    }

    /** A person who never saved a layout gets that of the system user. */
    @Test
    public void testFirstLayout() {
        insertProfile(USER_ID, 5, 0, 17, 18);
        insertLayout(SYSTEM_USER_ID, 1, "template");
        jdbcTemplate.update("UPDATE UP_USER SET USER_DFLT_LAY_ID=1");
        jdbcTemplate.update("UPDATE UP_USER SET NEXT_STRUCT_ID=5 WHERE USER_ID=?", SYSTEM_USER_ID);

        assertEquals("template", loadedFolders());
        assertEquals(
                Integer.valueOf(5),
                jdbcTemplate.queryForObject(
                        "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID=?",
                        Integer.class,
                        USER_ID));
    }

    /** An id that the person took already isn't handed out again. */
    @Test
    public void testFirstLayoutKeepsALargerStructId() {
        insertProfile(USER_ID, 5, 0, 17, 18);
        insertLayout(SYSTEM_USER_ID, 1, "template");
        jdbcTemplate.update("UPDATE UP_USER SET USER_DFLT_LAY_ID=1, NEXT_STRUCT_ID=5");
        jdbcTemplate.update("UPDATE UP_USER SET NEXT_STRUCT_ID=9 WHERE USER_ID=?", USER_ID);

        assertEquals("template", loadedFolders());
        assertEquals(
                Integer.valueOf(9),
                jdbcTemplate.queryForObject(
                        "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID=?",
                        Integer.class,
                        USER_ID));
    }

    /** A stored layout without nodes gives way to that of the system user. */
    @Test
    public void testEmptyLayout() {
        insertProfile(USER_ID, 5, 3, 17, 18);
        insertLayout(USER_ID, 3, "own");
        jdbcTemplate.update("DELETE FROM UP_LAYOUT_STRUCT");
        insertLayout(SYSTEM_USER_ID, 1, "template");
        jdbcTemplate.update("UPDATE UP_USER SET USER_DFLT_LAY_ID=1");

        assertEquals("template", loadedFolders());
    }

    private void insertLayout(int userId, int layoutId, String folder) {
        jdbcTemplate.update(
                "INSERT INTO UP_USER_LAYOUT (LAYOUT_ID, USER_ID, INIT_STRUCT_ID) VALUES (?, ?, 1)",
                layoutId,
                userId);
        jdbcTemplate.update(
                "INSERT INTO UP_LAYOUT_STRUCT (USER_ID, LAYOUT_ID, STRUCT_ID, NAME, TYPE)"
                        + " VALUES (?, ?, 1, ?, 'regular')",
                userId,
                layoutId,
                folder);
    }

    private String loadedFolders() {
        store.setDatabaseMetadata(mock(IDatabaseMetadata.class));
        doAnswer(
                        call -> {
                            // The real store looks up the portlet definition
                            useAConnection();
                            final Document document = call.getArgument(0);
                            final LayoutStructure structure = call.getArgument(1);
                            final Element folder = document.createElement("folder");
                            folder.setAttribute("name", structure.getName());
                            return folder;
                        })
                .when(store)
                .getStructure(any(), any());
        final IUserProfile profile = mock(IUserProfile.class);
        when(profile.getProfileId()).thenReturn(5);

        final Document layout = store.getPersonalUserLayout(person, profile);

        assertOneConnectionAtATime();
        final NodeList folders = layout.getDocumentElement().getChildNodes();
        assertEquals(1, folders.getLength());
        return ((Element) folders.item(0)).getAttribute("name");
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
