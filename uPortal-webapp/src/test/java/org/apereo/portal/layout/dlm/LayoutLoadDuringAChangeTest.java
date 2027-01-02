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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.jdbc.IJoinQueryString;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.spring.locator.AuthorizationServiceLocator;
import org.apereo.portal.utils.IFragmentDefinitionUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * A request loads a user's layout while another request saves a change of it. The stored layout has
 * an empty folder of a fragment that is gone. A load takes that out, and saves the layout for it.
 */
public class LayoutLoadDuringAChangeTest {
    private static final int USER = 5;
    private static final String LOCK = "UPDATE UP_USER_PROFILE SET LAYOUT_ID=LAYOUT_ID";
    private static final String FIRST_WRITE = "DELETE FROM UP_LAYOUT_PARAM";

    private final DataSource dataSource =
            new DriverManagerDataSource("jdbc:hsqldb:mem:layoutLoadTest;hsqldb.tx=mvcc", "sa", "");
    private final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    private final RDBMDistributedLayoutStore store = new RDBMDistributedLayoutStore();
    private final IUserProfile profile = mock(IUserProfile.class);
    private final AuthorizationServiceLocator authorization =
            new AuthorizationServiceLocator(mock(IAuthorizationService.class));

    @Before
    public void setUp() throws Exception {
        for (String table :
                Arrays.asList(
                        "UP_USER (USER_ID INT, USER_NAME VARCHAR(35))",
                        "UP_USER_PROFILE (USER_ID INT, PROFILE_ID INT, LAYOUT_ID INT)",
                        "UP_USER_LAYOUT (USER_ID INT, LAYOUT_ID INT, INIT_STRUCT_ID INT)",
                        "UP_LAYOUT_STRUCT (USER_ID INT, LAYOUT_ID INT, STRUCT_ID INT,"
                                + " NEXT_STRUCT_ID INT, CHLD_STRUCT_ID INT, EXTERNAL_ID INT,"
                                + " CHAN_ID INT, NAME VARCHAR(35), TYPE VARCHAR(35),"
                                + " HIDDEN CHAR, IMMUTABLE CHAR, UNREMOVABLE CHAR)",
                        "UP_LAYOUT_PARAM (USER_ID INT, LAYOUT_ID INT, STRUCT_ID INT,"
                                + " STRUCT_PARM_NM VARCHAR(35), STRUCT_PARM_VAL VARCHAR(99))")) {
            jdbc.execute("CREATE TABLE " + table);
        }
        // A load asks for the template user's id
        jdbc.update("INSERT INTO UP_USER VALUES (0, 'system')");
        jdbc.update("INSERT INTO UP_USER_PROFILE VALUES (?, 1, 1)", USER);
        jdbc.update("INSERT INTO UP_USER_LAYOUT VALUES (?, 1, 1)", USER);
        final String folder =
                "INSERT INTO UP_LAYOUT_STRUCT VALUES (?, 1, ?, 0, ?, NULL, NULL, ?, ?, 'N', 'N', 'N')";
        jdbc.update(folder, USER, 1, 2, "Root", "root");
        jdbc.update(folder, USER, 2, 0, "Gone", "regular");
        jdbc.update("INSERT INTO UP_LAYOUT_PARAM VALUES (?, 1, 2, 'dlm:origin', 'u9l1s3')", USER);

        final IJoinQueryString join = mock(IJoinQueryString.class);
        when(join.getQuery("layout"))
                .thenReturn(
                        "UP_LAYOUT_STRUCT ULS LEFT JOIN UP_LAYOUT_PARAM USP"
                                + " ON ULS.USER_ID = USP.USER_ID AND ULS.STRUCT_ID = USP.STRUCT_ID WHERE");
        final IDatabaseMetadata database = mock(IDatabaseMetadata.class);
        when(database.supportsOuterJoins()).thenReturn(true);
        when(database.getJoinQuery()).thenReturn(join);
        final LocaleManager locales = mock(LocaleManager.class);
        when(locales.getLocales()).thenReturn(Collections.singletonList(Locale.US));
        when(profile.getLocaleManager()).thenReturn(locales);
        when(profile.getProfileId()).thenReturn(1);
        new PersonFactory().init();
        authorization.afterPropertiesSet();
        store.setDataSource(dataSource);
        store.setPlatformTransactionManager(new DataSourceTransactionManager(dataSource));
        store.setDatabaseMetadata(database);
        store.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        store.setFragmentDefinitionUtils(mock(IFragmentDefinitionUtils.class));
        store.setStylesheetDescriptorDao(mock(IStylesheetDescriptorDao.class));
        store.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
    }

    @After
    public void tearDown() throws Exception {
        authorization.destroy();
        for (String table :
                Arrays.asList(
                        "UP_USER",
                        "UP_USER_PROFILE",
                        "UP_USER_LAYOUT",
                        "UP_LAYOUT_STRUCT",
                        "UP_LAYOUT_PARAM")) {
            jdbc.execute("DROP TABLE " + table);
        }
    }

    /** The change is saved after the first request read the layout, and before it has the lock. */
    @Test
    public void aFirstRequestKeepsAChangeThatIsSavedBeforeItsOwnSave() {
        final IPerson person = person();
        before(LOCK, () -> finish(CompletableFuture.runAsync(() -> addTab("Second"))));

        store.getUserLayout(person, profile);

        assertEquals(Arrays.asList("Second"), storedTabs());
        // The next change of the session starts from what the request read
        addTab(person, "Third");
        assertEquals(Arrays.asList("Second", "Third"), storedTabs());
    }

    /** The first request has compared the layouts, and is about to save. */
    @Test
    public void aChangeWaitsForTheSaveOfAFirstRequest() {
        final CountDownLatch asked = new CountDownLatch(1);
        final CompletableFuture<?>[] change = new CompletableFuture<?>[1];
        before(
                FIRST_WRITE,
                () -> {
                    before(LOCK, asked::countDown);
                    change[0] = CompletableFuture.runAsync(() -> addTab("Second"));
                    assertTrue("the change asks for the lock", await(asked, 10_000));
                    assertFalse("the change waits", await(change[0], 300));
                });

        store.getUserLayout(person(), profile);

        finish(change[0]);
        assertEquals(Arrays.asList("Second"), storedTabs());
    }

    /** The session's own layout is ahead of the stored one by a change that isn't saved yet. */
    @Test
    public void aLoadKeepsTheUnsavedChangeOfItsSession() {
        final IPerson person = person();
        store.getUserLayout(person, profile);
        appendTab(person, "Second");
        appendGoneFolder(person);

        store.getUserLayout(person, profile);

        assertEquals(Collections.emptyList(), storedTabs());
        store.setUserLayout(person, profile, plf(person), false);
        assertEquals(Arrays.asList("Second"), storedTabs());
    }

    @Test
    public void aFirstRequestSavesWhatItTookOut() {
        store.getUserLayout(person(), profile);
        assertEquals(0, goneFolders());
    }

    /** A page leaves that to the next change. */
    @Test
    public void aStoredSessionSavesWhatItTookOutWithTheNextChange() {
        store.getUserLayout(storedSession(), profile);
        assertEquals(1, goneFolders());

        addTab("Second");
        assertEquals(0, goneFolders());
        assertEquals(Arrays.asList("Second"), storedTabs());
    }

    private static IPerson person() {
        final IPerson person = new PersonImpl();
        person.setAttribute(IPerson.USERNAME, "student");
        person.setID(USER);
        return person;
    }

    private static IPerson storedSession() {
        final IPerson person = person();
        person.setAttribute(Constants.PLF_READ_ONLY, true);
        return person;
    }

    /** A request with a stored session that adds a tab. */
    private void addTab(String name) {
        final IPerson person = storedSession();
        store.getUserLayout(person, profile);
        addTab(person, name);
    }

    private void addTab(IPerson person, String name) {
        appendTab(person, name);
        store.setUserLayout(person, profile, plf(person), false);
    }

    private static Document plf(IPerson person) {
        return (Document) person.getAttribute(Constants.PLF);
    }

    private static Element appendTab(IPerson person, String name) {
        final Element root = (Element) plf(person).getDocumentElement().getFirstChild();
        final Element tab = plf(person).createElement("folder");
        tab.setAttribute(Constants.ATT_ID, "s" + (10 + root.getChildNodes().getLength()));
        tab.setAttribute("name", name);
        tab.setAttribute("type", "regular");
        root.appendChild(tab);
        return tab;
    }

    private static void appendGoneFolder(IPerson person) {
        final Element folder = appendTab(person, "Gone");
        folder.setAttributeNS(
                Constants.NS_URI, Constants.ATT_PLF_ID, folder.getAttribute(Constants.ATT_ID));
        folder.setAttribute(Constants.ATT_ID, "u9l1s3");
    }

    private List<String> storedTabs() {
        return jdbc.queryForList(
                "SELECT NAME FROM UP_LAYOUT_STRUCT WHERE TYPE = 'regular' AND NAME <> 'Gone'"
                        + " ORDER BY STRUCT_ID",
                String.class);
    }

    private int goneFolders() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM UP_LAYOUT_STRUCT WHERE NAME = 'Gone'", Integer.class);
    }

    private static boolean await(CountDownLatch latch, long millis) {
        try {
            return latch.await(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean await(CompletableFuture<?> change, long millis) {
        final CountDownLatch done = new CountDownLatch(1);
        change.whenComplete((result, failure) -> done.countDown());
        return await(done, millis);
    }

    private static void finish(CompletableFuture<?> change) {
        assertTrue("the change ends", await(change, 20_000));
        change.join();
    }

    /** Runs the action once, when the store is about to run a statement that starts like this. */
    private void before(String statement, Runnable action) {
        ReflectionTestUtils.setField(store, "jdbcOperations", new Hook(statement, action));
    }

    private final class Hook extends JdbcTemplate {
        private final String statement;
        private final Runnable action;

        Hook(String statement, Runnable action) {
            super(dataSource);
            this.statement = statement;
            this.action = action;
        }

        @Override
        public <T> T execute(ConnectionCallback<T> callback) {
            return super.execute(
                    (ConnectionCallback<T>)
                            connection -> callback.doInConnection(watched(connection)));
        }

        private Connection watched(Connection connection) {
            return (Connection)
                    Proxy.newProxyInstance(
                            getClass().getClassLoader(),
                            new Class<?>[] {Connection.class},
                            (proxy, method, arguments) -> call(connection, method, arguments));
        }

        private Object call(Connection connection, Method method, Object[] arguments)
                throws Throwable {
            if (method.getName().equals("prepareStatement")
                    && ((String) arguments[0]).startsWith(statement)) {
                store.setDataSource(dataSource);
                action.run();
            }
            try {
                return method.invoke(connection, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
