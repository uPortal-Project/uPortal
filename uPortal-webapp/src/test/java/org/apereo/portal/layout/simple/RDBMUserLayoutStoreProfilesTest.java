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
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collections;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.LayoutStructure;
import org.apereo.portal.layout.UserLayoutHelperImpl;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** A user has one layout for all profiles. It doesn't matter which of them saves first. */
public class RDBMUserLayoutStoreProfilesTest {
    private static final int SYSTEM = 0;
    private static final int STUDENT = 7;

    private JdbcTemplate jdbc;
    private TestStore store;

    @Before
    public void setUp() {
        final DriverManagerDataSource dataSource =
                new DriverManagerDataSource("jdbc:hsqldb:mem:" + getClass().getSimpleName());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute(
                "CREATE TABLE UP_USER (USER_ID integer PRIMARY KEY, USER_NAME varchar(100),"
                        + " USER_DFLT_LAY_ID integer, NEXT_STRUCT_ID integer)");
        jdbc.execute(
                "CREATE TABLE UP_USER_PROFILE (USER_ID integer, PROFILE_ID integer,"
                        + " PROFILE_FNAME varchar(50), PROFILE_NAME varchar(50),"
                        + " DESCRIPTION varchar(100), LAYOUT_ID integer, STRUCTURE_SS_ID integer,"
                        + " THEME_SS_ID integer, PRIMARY KEY (USER_ID, PROFILE_ID))");
        jdbc.execute(
                "CREATE TABLE UP_USER_LAYOUT (LAYOUT_ID integer, USER_ID integer,"
                        + " LAYOUT_TITLE varchar(15), INIT_STRUCT_ID integer,"
                        + " PRIMARY KEY (LAYOUT_ID, USER_ID))");
        jdbc.execute(
                "CREATE TABLE UP_LAYOUT_STRUCT (USER_ID integer, LAYOUT_ID integer,"
                        + " STRUCT_ID integer, NEXT_STRUCT_ID integer, CHLD_STRUCT_ID integer,"
                        + " EXTERNAL_ID varchar(64), CHAN_ID integer, NAME varchar(35),"
                        + " TYPE varchar(35), HIDDEN varchar(1), IMMUTABLE varchar(1),"
                        + " UNREMOVABLE varchar(1), PRIMARY KEY (LAYOUT_ID, USER_ID, STRUCT_ID))");
        jdbc.execute(
                "CREATE TABLE UP_LAYOUT_PARAM (USER_ID integer, LAYOUT_ID integer,"
                        + " STRUCT_ID integer, STRUCT_PARM_NM varchar(35),"
                        + " STRUCT_PARM_VAL varchar(2000))");
        jdbc.update("INSERT INTO UP_USER VALUES (?, 'system', 1, 1)", SYSTEM);
        jdbc.update("INSERT INTO UP_USER VALUES (?, 'student', 1, 1)", STUDENT);

        store =
                mock(
                        TestStore.class,
                        withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        store.setDataSource(dataSource);
        store.setPlatformTransactionManager(new DataSourceTransactionManager(dataSource));
        store.setDatabaseMetadata(mock(IDatabaseMetadata.class));
        store.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        final ILocaleStore locales = mock(ILocaleStore.class);
        when(locales.getUserLocales(any())).thenReturn(new Locale[0]);
        store.setLocaleStore(locales);

        addLayout(SYSTEM, 1, "Default");
        addProfile(SYSTEM, 1, "default", 1);
        // Both profiles were used before the first change
        addProfile(STUDENT, 2, "default", null);
        addProfile(STUDENT, 3, "respondr", null);
    }

    @After
    public void tearDown() {
        jdbc.execute("SHUTDOWN");
    }

    @Test
    public void theFirstLayoutShowsInEveryProfile() {
        assertShows("Default", "default", "respondr");

        save("default", "First");
        assertShows("First", "default", "respondr");
        assertEquals(1, profile("respondr").getLayoutId());

        save("respondr", "Second");
        assertShows("Second", "default", "respondr");
    }

    /** Earlier versions wrote the layout id only into the profile that saved first. */
    @Test
    public void aProfileThatWasLeftWithoutTheLayoutShowsIt() {
        save("default", "Mine");
        for (final Integer none : new Integer[] {null, 0}) {
            jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = ? WHERE PROFILE_ID = 3", none);

            assertShows("Mine", "respondr");
        }

        final UserProfile respondr = profile("respondr");
        store.getPersonalUserLayout(student(), respondr);
        assertEquals("the profile has it now", 1, respondr.getLayoutId());
    }

    @Test
    public void aProfileWithALayoutOfItsOwnKeepsIt() {
        addLayout(STUDENT, 1, "One");
        addLayout(STUDENT, 2, "Two");
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE PROFILE_ID = 2");
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 2 WHERE PROFILE_ID = 3");

        assertShows("One", "default");
        assertShows("Two", "respondr");
    }

    /** As after an import of the profile alone */
    @Test
    public void aLayoutIdWithoutALayoutDoesNotCountForAnotherProfile() {
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE PROFILE_ID = 3");

        assertShows("Default", "default");
    }

    /** The import of a profile sets the layout id to 1, also if the user has no layout. */
    @Test
    public void theFirstChangeAfterAnImportOfTheProfilesIsSaved() {
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE USER_ID = ?", STUDENT);
        assertShows("Default", "default", "respondr");

        save("respondr", "First");

        assertShows("First", "default", "respondr");
        assertEquals(1, layouts());
    }

    @Test
    public void anImportedProfileShowsAndChangesTheLayoutOfAnotherProfile() {
        addLayout(STUDENT, 2, "Mine");
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE PROFILE_ID = 2");
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 2 WHERE PROFILE_ID = 3");
        assertShows("Mine", "default", "respondr");

        save("default", "Changed");

        assertShows("Changed", "default", "respondr");
        assertEquals(1, layouts());
    }

    /** It has nodes, but no row in UP_USER_LAYOUT. */
    @Test
    public void aDamagedLayoutCountsOnlyForTheProfileThatNamesIt() {
        addLayout(STUDENT, 1, "Damaged");
        jdbc.update("DELETE FROM UP_USER_LAYOUT WHERE USER_ID = ?", STUDENT);
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE PROFILE_ID = 3");
        assertShows("Default", "default");
        assertThrows(RuntimeException.class, () -> assertShows("Default", "respondr"));

        save("default", "First");

        assertShows("First", "default", "respondr");
    }

    /** For example, the nodes of a portlet were deleted by hand. */
    @Test
    public void aLayoutWithAMissingNodeDoesNotCountForAnotherProfile() {
        addLayout(STUDENT, 1, "Mine");
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE PROFILE_ID = 3");
        assertShows("Mine", "default");
        final String[] links = {
            "UP_USER_LAYOUT SET INIT_STRUCT_ID",
            "UP_LAYOUT_STRUCT SET NEXT_STRUCT_ID",
            "UP_LAYOUT_STRUCT SET CHLD_STRUCT_ID"
        };
        for (final String link : links) {
            final int unbroken = link.contains("INIT") ? 1 : 0;
            jdbc.update("UPDATE " + link + " = 9 WHERE USER_ID = ?", STUDENT);
            assertShows("Default", "default");

            jdbc.update("UPDATE " + link + " = " + unbroken + " WHERE USER_ID = ?", STUDENT);
            assertShows("Mine", "default");
        }
    }

    @Test
    public void aResetIsForEveryProfile() {
        save("default", "Before");
        assertShows("Before", "default", "respondr");

        reset();
        assertShows("Default", "default", "respondr");

        save("respondr", "After");
        assertShows("After", "default", "respondr");
    }

    /** A profile without stylesheets has those of the system's profile. */
    @Test
    public void aResetLeavesAProfileWithoutStylesheetsAsItIs() {
        addProfile(SYSTEM, 4, "respondr", 1);
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1, STRUCTURE_SS_ID = NULL,"
                        + " THEME_SS_ID = NULL WHERE PROFILE_ID = 3");
        assertEquals(2, profile("respondr").getThemeStylesheetId());

        reset();

        assertEquals(0, profile("respondr").getLayoutId());
        assertEquals(1, profile("respondr").getStructureStylesheetId());
        assertEquals(2, profile("respondr").getThemeStylesheetId());
    }

    private int layouts() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM UP_USER_LAYOUT WHERE USER_ID = ?", Integer.class, STUDENT);
    }

    private void reset() {
        final IUserIdentityStore users = mock(IUserIdentityStore.class);
        when(users.getPortalUID(any(), anyBoolean())).thenReturn(STUDENT);
        final UserLayoutHelperImpl helper = new UserLayoutHelperImpl();
        helper.setJdbcTemplate(jdbc);
        helper.setUserIdentityStore(users);
        helper.setUserLayoutStore(store);
        helper.setStylesheetDescriptorDao(mock(IStylesheetDescriptorDao.class));
        helper.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        helper.resetUserLayout(
                new NamedPersonImpl(
                        "student",
                        Collections.singletonMap(
                                IPerson.USERNAME, Collections.singletonList("student"))));
    }

    private void assertShows(String name, String... profiles) {
        for (final String profile : profiles) {
            final Document layout = store.getPersonalUserLayout(student(), profile(profile));
            final Element folder = (Element) layout.getDocumentElement().getFirstChild();
            assertEquals(profile, name, folder.getAttribute("name"));
        }
    }

    private void save(String profile, String name) {
        store.setUserLayout(student(), profile(profile), layout(name), false);
    }

    private UserProfile profile(String fname) {
        return store.getUserProfileByFname(student(), fname);
    }

    private static IPerson student() {
        final IPerson person = new PersonImpl();
        person.setID(STUDENT);
        person.setUserName("student");
        return person;
    }

    private void addProfile(int user, int id, String fname, Integer layout) {
        jdbc.update(
                "INSERT INTO UP_USER_PROFILE VALUES (?, ?, ?, ?, '', ?, 1, 2)",
                user,
                id,
                fname,
                fname,
                layout);
    }

    private void addLayout(int user, int id, String name) {
        jdbc.update("INSERT INTO UP_USER_LAYOUT VALUES (?, ?, 'layout', 1)", id, user);
        jdbc.update(
                "INSERT INTO UP_LAYOUT_STRUCT (USER_ID, LAYOUT_ID, STRUCT_ID, NAME, TYPE)"
                        + " VALUES (?, ?, 1, ?, 'regular')",
                user,
                id,
                name);
    }

    /** A layout that has one folder */
    private static Document layout(String name) {
        try {
            final Document document =
                    DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            final Element folder = document.createElement("folder");
            folder.setAttribute("name", name);
            document.appendChild(document.createElement("layout")).appendChild(folder);
            return document;
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Stores the one folder. The DLM methods stay abstract, so Mockito creates the store. */
    abstract static class TestStore extends RDBMUserLayoutStore {
        @Override
        protected Element getStructure(Document document, LayoutStructure structure) {
            final Element folder = document.createElement("folder");
            folder.setAttribute("name", structure.getName());
            return folder;
        }

        @Override
        protected int saveStructure(
                Node node, PreparedStatement structure, PreparedStatement parameters)
                throws SQLException {
            structure.setInt(1, 1);
            for (int i = 2; i <= 10; i++) {
                structure.setNull(i, Types.VARCHAR);
            }
            structure.setString(6, ((Element) node).getAttribute("name"));
            structure.executeUpdate();
            return 1;
        }
    }
}
