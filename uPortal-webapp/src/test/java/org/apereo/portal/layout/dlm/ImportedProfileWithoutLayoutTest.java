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
package org.apereo.portal.layout.dlm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import net.sf.ehcache.Ehcache;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.utils.IFragmentDefinitionUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.util.ReflectionUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** The import of a profile stores the layout id 1, also for a user who has no layout. */
public class ImportedProfileWithoutLayoutTest {

    private static final int SYSTEM = 0;
    private static final int USER = 7;

    private final RDBMDistributedLayoutStore store = new RDBMDistributedLayoutStore();
    private Connection connection;

    @Before
    public void setUp() throws Exception {
        final DriverManagerDataSource database =
                new DriverManagerDataSource("jdbc:hsqldb:mem:profilewithoutlayout", "SA", "");
        connection = database.getConnection();
        run(
                "CREATE TABLE UP_USER (USER_ID INTEGER, USER_NAME VARCHAR(99),"
                        + " USER_DFLT_LAY_ID INTEGER, NEXT_STRUCT_ID INTEGER)",
                "CREATE TABLE UP_USER_PROFILE (USER_ID INTEGER, PROFILE_ID INTEGER,"
                        + " PROFILE_FNAME VARCHAR(99), LAYOUT_ID INTEGER)",
                "CREATE TABLE UP_USER_LAYOUT (USER_ID INTEGER, LAYOUT_ID INTEGER,"
                        + " INIT_STRUCT_ID INTEGER)",
                "CREATE TABLE UP_LAYOUT_STRUCT (USER_ID INTEGER, LAYOUT_ID INTEGER,"
                        + " STRUCT_ID INTEGER, NEXT_STRUCT_ID INTEGER, CHLD_STRUCT_ID INTEGER,"
                        + " CHAN_ID INTEGER, NAME VARCHAR(35), TYPE VARCHAR(35),"
                        + " HIDDEN VARCHAR(1), UNREMOVABLE VARCHAR(1), IMMUTABLE VARCHAR(1))",
                "CREATE TABLE UP_LAYOUT_PARAM (USER_ID INTEGER, LAYOUT_ID INTEGER,"
                        + " STRUCT_ID INTEGER, STRUCT_PARM_NM VARCHAR(35),"
                        + " STRUCT_PARM_VAL VARCHAR(256))",
                "INSERT INTO UP_USER VALUES (" + SYSTEM + ", 'system', 1, 2)",
                "INSERT INTO UP_USER VALUES (" + USER + ", 'zoe', 1, 1)",
                "INSERT INTO UP_USER_PROFILE VALUES (" + SYSTEM + ", 1, 'default', 1)",
                "INSERT INTO UP_USER_PROFILE VALUES (" + USER + ", 5, 'default', 1)");
        layoutRow(SYSTEM);
        folder(SYSTEM, "Of the system");

        store.setDataSource(database);
        final IDatabaseMetadata metadata = mock(IDatabaseMetadata.class);
        when(metadata.supportsOuterJoins()).thenReturn(false);
        store.setDatabaseMetadata(metadata);
        store.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        final TransactionOperations transactions = mock(TransactionOperations.class);
        when(transactions.execute(any()))
                .thenAnswer(
                        call -> call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        ReflectionTestUtils.setField(store, "transactionOperations", transactions);
    }

    @After
    public void tearDown() throws Exception {
        run("SHUTDOWN");
        connection.close();
    }

    private void run(String... statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private void layoutRow(int user) throws SQLException {
        run("INSERT INTO UP_USER_LAYOUT VALUES (" + user + ", 1, 1)");
    }

    private void folder(int user, String name) throws SQLException {
        run(
                "INSERT INTO UP_LAYOUT_STRUCT VALUES ("
                        + user
                        + ", 1, 1, NULL, NULL, NULL, '"
                        + name
                        + "', 'root', 'N', 'N', 'N')");
    }

    private static IPerson zoe() {
        final IPerson person = new PersonImpl();
        person.setID(USER);
        person.setUserName("zoe");
        return person;
    }

    /** The user owns a fragment. */
    private UserView own() {
        final FragmentDefinition fragment = mock(FragmentDefinition.class);
        when(fragment.getName()).thenReturn("Lunch");
        final UserView view = new UserView(USER);
        final IFragmentDefinitionUtils fragments = mock(IFragmentDefinitionUtils.class);
        when(fragments.getFragmentDefinitions()).thenReturn(Collections.singletonList(fragment));
        when(fragments.getFragmentDefinitionByName("Lunch")).thenReturn(fragment);
        when(fragments.getFragmentDefinitionByOwner(any(IPerson.class))).thenReturn(fragment);
        when(fragments.getUserView(any(), any())).thenReturn(view);
        ReflectionTestUtils.setField(store, "fragmentUtils", fragments);
        return view;
    }

    private static UserProfile profile() {
        return new UserProfile(5, "default", "default", "", 1, 1, 2);
    }

    /** The name of the folder in the layout that the user reads. */
    private String read() {
        final Method read =
                ReflectionUtils.findMethod(
                        RDBMDistributedLayoutStore.class,
                        "getPersonalUserLayout",
                        IPerson.class,
                        IUserProfile.class);
        ReflectionUtils.makeAccessible(read);
        final Document layout =
                (Document) ReflectionUtils.invokeMethod(read, store, zoe(), profile());
        return ((Element) layout.getElementsByTagName("folder").item(0)).getAttribute("name");
    }

    @Test
    public void aUserWithoutALayoutReadsTheSystems() throws Exception {
        assertEquals("Of the system", read());

        layoutRow(USER);
        folder(USER, "Of zoe");
        assertEquals("Of zoe", read());
    }

    /** The first save would replace what is left of it. */
    @Test
    public void aDamagedLayoutIsNotReplaced() throws Exception {
        folder(USER, "Of zoe");

        final RuntimeException refused = assertThrows(RuntimeException.class, this::read);

        assertTrue(refused.getMessage(), refused.getMessage().contains("No INIT_STRUCT_ID"));
    }

    /** With the system's layout, the users of the fragment would lose their changes to it. */
    @Test
    public void anOwnersLayoutIsNotReplacedForOthers() throws Exception {
        final RDBMDistributedLayoutStore others = spy(store);
        doReturn(profile()).when(others).getUserProfileByFname(any(), any());
        for (ThrowingRunnable reader :
                new ThrowingRunnable[] {
                    () -> store.getFragmentLayout(zoe(), profile()),
                    () -> others.getUserLayoutTuple("zoe", USER)
                }) {
            final PortalException refused = assertThrows(PortalException.class, reader);
            assertTrue(refused.getMessage(), refused.getMessage().contains("User 'zoe' has"));
        }

        layoutRow(USER);
        folder(USER, "Of zoe");
        assertEquals(
                1,
                store.getFragmentLayout(zoe(), profile())
                        .getElementsByTagName("folder")
                        .getLength());
    }

    /** The owner's first change would make the system's layout the fragment. */
    @Test
    public void anOwnerCannotStartWithTheSystemsLayout() {
        own();

        final PortalException refused =
                assertThrows(PortalException.class, () -> store.getUserLayout(zoe(), profile()));

        assertTrue(refused.getMessage(), refused.getMessage().contains("User 'zoe' has"));
    }

    /** The audience reads the "default" profile, and could sign in before. */
    @Test
    public void anotherImportedProfileOfTheOwnerRefusesNobody() throws Exception {
        run(
                "UPDATE UP_USER_PROFILE SET LAYOUT_ID=0 WHERE USER_ID=" + USER,
                "INSERT INTO UP_USER_PROFILE VALUES (" + USER + ", 6, 'respondr', 1)");

        assertEquals(
                1,
                store.getFragmentLayout(zoe(), profile())
                        .getElementsByTagName("folder")
                        .getLength());
    }

    /** The view of the fragment stays in a cache for a while after the import of the layout. */
    @Test
    public void aFragmentWithoutALayoutIsSkipped() {
        final UserView view = own();
        final LocaleManager locales = mock(LocaleManager.class);
        when(locales.getLocales()).thenReturn(Collections.singletonList(Locale.ENGLISH));
        final LocaleManagerFactory portal = mock(LocaleManagerFactory.class);
        when(portal.getPortalLocales()).thenReturn(Collections.singletonList(Locale.ENGLISH));
        store.setLocaleManagerFactory(portal);
        ReflectionTestUtils.setField(store, "fragmentNodeInfoCache", mock(Ehcache.class));
        ReflectionTestUtils.setField(
                store, "stylesheetDescriptorDao", mock(IStylesheetDescriptorDao.class));
        final IStylesheetUserPreferencesDao saved = mock(IStylesheetUserPreferencesDao.class);
        when(saved.getStylesheetUserPreferences(any(), anyInt(), anyInt()))
                .thenReturn(mock(IStylesheetUserPreferences.class));
        ReflectionTestUtils.setField(store, "stylesheetUserPreferencesDao", saved);
        final UserProfile profile = profile();
        profile.setLocaleManager(locales);
        assertNull(view.getLayout());

        assertEquals(Collections.emptyMap(), store.getFragmentLayoutCopies());
        assertNull(store.getFragmentNodeInfo("u7l1n2"));
        final IStylesheetUserPreferences preferences =
                ReflectionTestUtils.invokeMethod(
                        store,
                        "loadDistributedStylesheetUserPreferences",
                        mock(IPerson.class),
                        profile,
                        1L,
                        Collections.singleton("Lunch"));
        assertEquals(
                Collections.emptyList(),
                new ArrayList<>(preferences.getAllLayoutAttributeNodeIds()));
    }

    @Test
    public void anOwnerWithAnEmptyLayoutReadsTheSystems() throws Exception {
        layoutRow(USER);

        assertEquals(
                1,
                store.getFragmentLayout(zoe(), profile())
                        .getElementsByTagName("folder")
                        .getLength());
    }

    /** Such an owner never had a layout. */
    @Test
    public void anOwnerWithoutALayoutIdReadsTheSystems() throws Exception {
        run("UPDATE UP_USER_PROFILE SET LAYOUT_ID=0 WHERE USER_ID=" + USER);

        assertEquals("Of the system", read());
        assertEquals(
                1,
                store.getFragmentLayout(zoe(), profile())
                        .getElementsByTagName("folder")
                        .getLength());
    }
}
