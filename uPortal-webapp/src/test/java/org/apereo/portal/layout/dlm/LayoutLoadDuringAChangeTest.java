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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.commons.io.IOUtils;
import org.apereo.portal.AuthorizationException;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.events.IPortalLayoutEventFactory;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.node.IUserLayoutFolderDescription;
import org.apereo.portal.layout.node.UserLayoutFolderDescription;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletEntityRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.xml.XmlUtilities;
import org.apereo.portal.xml.xpath.XPathOperations;
import org.dom4j.io.SAXReader;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

/** A page of a user loads while a change of the same user is saved. */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:layoutLoadTestContext.xml")
public class LayoutLoadDuringAChangeTest {
    private static final String FIXTURES = "org/apereo/portal/layout/dlm/characterization/";
    private static final String[] TABLES = {
        "UP_USER", "UP_USER_PROFILE", "UP_USER_LAYOUT", "UP_LAYOUT_STRUCT", "UP_LAYOUT_PARAM"
    };
    private static final String STRUCTURE = "DLMTabsColumns";
    private static final String THEME = "Respondr";

    private static final int SYSTEM = 0;
    private static final int FIXTURE_LO = 10;
    private static final int WELCOME_LO = 11;
    private static final int FAVORITE_LO = 12;
    private static final int ZOE = 20;
    private static final int NEWBIE = 21;

    /** Every portlet the fixtures place, with its portlet definition id */
    private static final String[] PORTLETS = {
        "dynamic-respondr-skin",
        "fragment-admin-exit",
        "personalization-gallery",
        "bookmarks",
        "calendar",
        "esup-filemanager-demo",
        "fixture-rich-content",
        "xkcd",
        "phd-comics",
        "word-of-the-day",
        "daily-business-cartoon",
        "snappy"
    };

    @Autowired private IUserLayoutStore store;
    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private IStylesheetDescriptorDao stylesheetDescriptorDao;
    @Autowired private IStylesheetUserPreferencesDao stylesheetUserPreferencesDao;
    @Autowired private IUserIdentityStore userIdentityStore;
    @Autowired private IPortletDefinitionRegistry portletDefinitionRegistry;
    @Autowired private IFragmentDefinitionDao fragmentDefinitionDao;
    @Autowired private ICounterStore counterStore;
    @Autowired private ILocaleStore localeStore;
    @Autowired private IAuthorizationService authorizationService;
    @Autowired private IDatabaseMetadata databaseMetadata;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private XPathOperations xPathOperations;
    @Autowired private XmlUtilities xmlUtilities;

    private ILayoutCachingService layoutCachingService;

    @Autowired
    @Qualifier("persistence")
    private IPortletEntityDao portletEntityDao;

    @Autowired private IPortletEntityRegistry portletEntityRegistry;

    private JdbcTemplate jdbc;
    private TransactionTemplate transaction;
    private final Map<String, IPortletDefinition> portlets = new LinkedHashMap<>();
    private final Map<String, FragmentDefinition> fragments = new LinkedHashMap<>();
    private final AtomicInteger profileIds = new AtomicInteger(100);
    private Object previousAuthorizationService;

    @Before
    public void setUp() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        transaction = new TransactionTemplate(transactionManager);
        dropTables();
        for (String table : fixtureLines("org/apereo/portal/layout/dlm/layout-tables.sql")) {
            if (!table.isEmpty()) {
                jdbc.execute(table.replaceAll(";$", ""));
            }
        }
        ((InitializingBean) databaseMetadata).afterPropertiesSet();
        ((InitializingBean) AopTestUtils.getTargetObject(store)).afterPropertiesSet();
        layoutCachingService = new OneLayoutCache();

        addUser(SYSTEM, "system");
        addUser(FIXTURE_LO, "fixture-lo");
        addUser(WELCOME_LO, "welcome-lo");
        addUser(FAVORITE_LO, "favorite-lo");
        addUser(ZOE, "fixture-zoe");
        addUser(NEWBIE, "newbie");

        final long[] stylesheets =
                transaction.execute(
                        status ->
                                new long[] {
                                    stylesheetDescriptorDao
                                            .createStylesheetDescriptor(
                                                    STRUCTURE, "classpath:/structure.xsl")
                                            .getId(),
                                    stylesheetDescriptorDao
                                            .createStylesheetDescriptor(
                                                    THEME, "classpath:/theme.xsl")
                                            .getId()
                                });
        // The system user's template profile, as system_default.profile.xml imports it
        jdbc.update(
                "INSERT INTO UP_USER_PROFILE (USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME,"
                        + " DESCRIPTION, LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID)"
                        + " VALUES (?, 1, 'default', 'HTML browser profile',"
                        + " 'A sample profile for common web browsers', 0, ?, ?)",
                SYSTEM,
                (int) stylesheets[0],
                (int) stylesheets[1]);

        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);
        profileIds.set(100);
        when(counterStore.getNextId(anyString())).thenAnswer(i -> profileIds.incrementAndGet());
        answerUsers();

        // Every user may render every portlet unless a test forbids one. The facade is a JVM
        // singleton, which another test class may have created first with its own service.

        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.canRender(anyString())).thenReturn(true);
        when(authorizationService.newPrincipal(anyString(), any())).thenReturn(principal);
        previousAuthorizationService =
                ReflectionTestUtils.getField(
                        AuthorizationServiceFacade.instance(), "m_authorization");
        ReflectionTestUtils.setField(
                AuthorizationServiceFacade.instance(), "m_authorization", authorizationService);

        portlets.clear();
        for (int i = 0; i < PORTLETS.length; i++) {
            portlets.put(PORTLETS[i], portlet(PORTLETS[i], 101 + i));
        }
        when(portletDefinitionRegistry.getPortletDefinitionByFname(anyString()))
                .thenAnswer(i -> portlets.get(i.<String>getArgument(0)));
        when(portletDefinitionRegistry.getPortletDefinition(anyString()))
                .thenAnswer(
                        i -> {
                            for (final IPortletDefinition definition : portlets.values()) {
                                if (definition
                                        .getPortletDefinitionId()
                                        .getStringId()
                                        .equals(i.getArgument(0))) {
                                    return definition;
                                }
                            }
                            return null;
                        });
        answerEntities();

        // The quickstart's fragments and the equivalence fixture's, for every user
        fragments.clear();
        addFragment("Welcome", "welcome-lo", 80);
        addFragment("_favorite", "favorite-lo", 80);
        addFragment("Fixture Ünïcødé", "fixture-lo", 55);
        when(fragmentDefinitionDao.getAllFragments())
                .thenAnswer(i -> new ArrayList<>(fragments.values()));
        when(fragmentDefinitionDao.getFragmentDefinition(anyString()))
                .thenAnswer(i -> fragments.get(i.<String>getArgument(0)));
        when(fragmentDefinitionDao.getFragmentDefinitionByOwner(anyString()))
                .thenAnswer(
                        i -> {
                            for (final FragmentDefinition definition : fragments.values()) {
                                if (definition.getOwnerId().equals(i.getArgument(0))) {
                                    return definition;
                                }
                            }
                            return null;
                        });
    }

    @After
    public void tearDown() throws Exception {
        ReflectionTestUtils.setField(
                AuthorizationServiceFacade.instance(),
                "m_authorization",
                previousAuthorizationService);
        // The context keeps the mocks until the JVM ends, and they keep every call
        clearInvocations(
                userIdentityStore,
                portletDefinitionRegistry,
                fragmentDefinitionDao,
                counterStore,
                localeStore,
                authorizationService,
                portletEntityDao,
                portletEntityRegistry);
        // Only this test's rows: on a vendor's database the other test classes share the tables
        transaction.execute(
                status -> {
                    for (final int userId :
                            new int[] {SYSTEM, FIXTURE_LO, WELCOME_LO, FAVORITE_LO, ZOE, NEWBIE}) {
                        for (final IStylesheetUserPreferences preferences :
                                stylesheetUserPreferencesDao.getStylesheetUserPreferencesForUser(
                                        userId)) {
                            stylesheetUserPreferencesDao.deleteStylesheetUserPreferences(
                                    preferences);
                        }
                    }
                    for (final String name : new String[] {STRUCTURE, THEME}) {
                        final IStylesheetDescriptor descriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName(name);
                        if (descriptor != null) {
                            stylesheetDescriptorDao.deleteStylesheetDescriptor(descriptor);
                        }
                    }
                    return null;
                });
        dropTables();
    }

    /** As UserInstanceManagerImpl marks the person of a stored session. */
    private DistributedLayoutManager storedSession(IUserProfile profile) throws Exception {
        final IPerson person = person("fixture-zoe", ZOE);
        person.setAttribute(Constants.PLF_READ_ONLY, Boolean.TRUE);
        return signIn(person, profile);
    }

    private DistributedLayoutManager firstRequest(IUserProfile profile) throws Exception {
        return signIn(person("fixture-zoe", ZOE), profile);
    }

    /**
     * The first page after a new tab takes the tab's position out of the stored layout. Another tab
     * is saved while that page loads: after it read the layout, and before it has the lock for its
     * own save. The page must not save the layout without that tab. Nor may the next change in the
     * page's session, which starts from what the page read.
     */
    @Test
    public void aFirstRequestThatLoadsDuringAChangeKeepsTheChange() throws Exception {
        final IUserProfile profile = userWithATab();
        final RDBMDistributedLayoutStore target = AopTestUtils.getTargetObject(store);
        final BeforeTheLock before =
                new BeforeTheLock(dataSource, () -> inAnotherThread(() -> addSecondTab(profile)));
        ReflectionTestUtils.setField(target, "jdbcOperations", before);
        final DistributedLayoutManager page;
        try {
            page = firstRequest(profile);
        } finally {
            target.setDataSource(dataSource);
        }
        assertTrue("the page wanted to save", before.done);
        assertStoredAndLoaded(profile, page, "First", "Second");

        addTab(page, "Third");
        page.saveUserLayout();
        assertStoredAndLoaded(profile, page, "First", "Second", "Third");
    }

    /**
     * Sessions in Tomcat share the cached layout, and a sign-in empties the cache. In the middle of
     * a change, the session's own layout is ahead of the stored one. That is no change of another
     * request, so the session has to keep it.
     */
    @Test
    public void aSignInDuringAChangeKeepsTheChange() throws Exception {
        final IUserProfile profile = userWithATab();
        final DistributedLayoutManager manager = firstRequest(profile);
        addTab(manager, "Second");
        layoutCachingService.removeCachedLayout(manager.owner, profile);
        manager.getUserLayoutDOM();
        manager.saveUserLayout();
        assertStoredAndLoaded(profile, manager, "First", "Second");
    }

    /** Without a change in between, the page saves what its merge took out. */
    @Test
    public void aFirstRequestSavesWhatItsMergeTookOut() throws Exception {
        final IUserProfile profile = userWithATab();
        final int saved = layoutRows();

        firstRequest(profile);

        assertTrue(saved + " " + layoutRows(), layoutRows() < saved);
        assertStoredAndLoaded(profile, storedSession(profile), "First");
    }

    /** The pages of a stored session leave that to the user's next change, which saves it. */
    @Test
    public void theNextChangeOfAStoredSessionSavesWhatTheMergeTookOut() throws Exception {
        final IUserProfile profile = userWithATab();
        final int saved = layoutRows();

        storedSession(profile);
        assertEquals(saved, layoutRows());

        storedSession(profile).saveUserLayout();
        assertTrue(saved + " " + layoutRows(), layoutRows() < saved);
        assertStoredAndLoaded(profile, storedSession(profile), "First");
    }

    private IUserProfile userWithATab() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = storedSession(profile);
        addTab(manager, "First");
        manager.saveUserLayout();
        return profile;
    }

    /** With a limit, so that a save that waits for the page's own transaction fails the test. */
    private static void inAnotherThread(Runnable change) {
        try {
            CompletableFuture.runAsync(change).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void addSecondTab(IUserProfile profile) {
        try {
            final DistributedLayoutManager change = storedSession(profile);
            addTab(change, "Second");
            change.saveUserLayout();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void assertStoredAndLoaded(
            IUserProfile profile, DistributedLayoutManager manager, String... tabs)
            throws Exception {
        final List<String> expected = Arrays.asList(tabs);
        final List<String> loaded = tabNames(manager.getUserLayoutDOM());
        assertTrue(loaded.toString(), loaded.containsAll(expected));
        final List<String> stored = tabNames(storedSession(profile).getUserLayoutDOM());
        assertTrue(stored.toString(), stored.containsAll(expected));
    }

    private int layoutRows() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?", Integer.class, ZOE);
    }

    /** Runs a change when the store asks for the lock on the user's profiles, the first time. */
    private static final class BeforeTheLock extends JdbcTemplate {
        private final Runnable change;
        private volatile boolean done;

        BeforeTheLock(DataSource dataSource, Runnable change) {
            super(dataSource);
            this.change = change;
        }

        @Override
        public <T> T execute(ConnectionCallback<T> action) {
            return super.execute(
                    (ConnectionCallback<T>)
                            connection ->
                                    action.doInConnection(
                                            (Connection)
                                                    Proxy.newProxyInstance(
                                                            getClass().getClassLoader(),
                                                            new Class<?>[] {Connection.class},
                                                            (proxy, method, arguments) ->
                                                                    call(
                                                                            connection,
                                                                            method,
                                                                            arguments))));
        }

        private Object call(Connection connection, Method method, Object[] arguments)
                throws Throwable {
            if (!done
                    && method.getName().equals("prepareStatement")
                    && ((String) arguments[0])
                            .startsWith("UPDATE UP_USER_PROFILE SET LAYOUT_ID=LAYOUT_ID")) {
                done = true;
                change.run();
            }
            try {
                return method.invoke(connection, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    private static class OneLayoutCache implements ILayoutCachingService {
        private DistributedUserLayout layout;

        @Override
        public void cacheLayout(IPerson owner, IUserProfile profile, DistributedUserLayout value) {
            layout = value;
        }

        @Override
        public DistributedUserLayout getCachedLayout(IPerson owner, IUserProfile profile) {
            return layout;
        }

        @Override
        public void removeCachedLayout(IPerson owner, IUserProfile profile) {
            layout = null;
        }
    }

    private DistributedLayoutManager signIn(IPerson person, IUserProfile profile) throws Exception {
        final DistributedLayoutManager manager = new DistributedLayoutManager(person, profile);
        manager.setAuthorizationService(authorizationService);
        manager.setUserIdentityStore(userIdentityStore);
        manager.setXpathOperations(xPathOperations);
        manager.setXmlUtilities(xmlUtilities);
        manager.setLayoutCachingService(layoutCachingService);
        manager.setDistributedLayoutStore(store);
        manager.setPortalEventFactory(mock(IPortalLayoutEventFactory.class));
        final EntityManager entityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                entityManagerFactory, new EntityManagerHolder(entityManager));
        try {
            manager.afterPropertiesSet();
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            entityManager.close();
        }
        return manager;
    }

    private static String addTab(DistributedLayoutManager manager, String name) {
        final UserLayoutFolderDescription tab = new UserLayoutFolderDescription();
        tab.setName(name);
        tab.setId("tbd");
        tab.setFolderType(IUserLayoutFolderDescription.REGULAR_TYPE);
        tab.setHidden(false);
        tab.setUnremovable(false);
        tab.setImmutable(false);
        return manager.addNode(tab, manager.getRootFolderId(), null).getId();
    }

    private static List<String> tabNames(Document layout) {
        final List<String> names = new ArrayList<>();
        final Element root = (Element) layout.getDocumentElement().getFirstChild();
        for (Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
            if ("folder".equals(child.getNodeName())) {
                names.add(((Element) child).getAttribute("name"));
            }
        }
        return names;
    }

    private void importAll() {
        importFixture("system.layout.xml");
        importFixture("welcome-lo.fragment-layout.xml");
        importFixture("_favorite-lo.fragment-layout.xml");
        importFixture("fixture-lo.fragment-layout.xml");
        importFixture("fixture-zoe.layout.xml");
    }

    private void importFixture(String name) {
        store.importLayout(read(fixture(name)));
    }

    private static org.dom4j.Element read(String xml) {
        try {
            return new SAXReader().read(new StringReader(xml)).getRootElement();
        } catch (org.dom4j.DocumentException e) {
            throw new IllegalStateException(e);
        }
    }

    private static IPerson person(String userName, int id) {
        final IPerson person = new PersonImpl();
        person.setUserName(userName);
        person.setID(id);
        return person;
    }

    private IUserProfile profile(IPerson person) {
        return store.getUserProfileByFname(person, "default");
    }

    private void addUser(int id, String userName) {
        // As RDBMUserIdentityStore adds a user: the default layout id 1, no next struct id
        jdbc.update(
                "INSERT INTO UP_USER (USER_ID, USER_NAME, USER_DFLT_LAY_ID) VALUES (?, ?, 1)",
                id,
                userName);
    }

    private void answerUsers() throws Exception {
        when(userIdentityStore.getPortalUID(any(IPerson.class)))
                .thenAnswer(i -> portalUid(i.getArgument(0)));
        when(userIdentityStore.getPortalUID(any(IPerson.class), anyBoolean()))
                .thenAnswer(
                        i -> {
                            if (i.<Boolean>getArgument(1)) {
                                throw new UnsupportedOperationException("no user is created");
                            }
                            return portalUid(i.getArgument(0));
                        });
        when(userIdentityStore.getPortalUserId(anyString()))
                .thenAnswer(i -> userId(i.getArgument(0)));
        when(userIdentityStore.getPortalUserName(anyInt()))
                .thenAnswer(
                        i -> {
                            final List<String> names =
                                    jdbc.queryForList(
                                            "SELECT USER_NAME FROM UP_USER WHERE USER_ID = ?",
                                            String.class,
                                            i.<Integer>getArgument(0));
                            return names.isEmpty() ? null : names.get(0);
                        });
    }

    private int portalUid(IPerson person) throws AuthorizationException {
        final Integer id = userId(person.getUserName());
        if (id == null) {
            throw new AuthorizationException(
                    "No portal information exists for user " + person.getUserName());
        }
        return id;
    }

    private Integer userId(String userName) {
        final List<Integer> ids =
                jdbc.queryForList(
                        "SELECT USER_ID FROM UP_USER WHERE USER_NAME = ?", Integer.class, userName);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static IPortletDefinition portlet(String fname, int id) {
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        when(definitionId.getStringId()).thenReturn(String.valueOf(id));
        final IPortletType type = mock(IPortletType.class);
        when(type.getId()).thenReturn(1);
        when(definition.getPortletDefinitionId()).thenReturn(definitionId);
        when(definition.getFName()).thenReturn(fname);
        when(definition.getName()).thenReturn(fname);
        when(definition.getName(anyString())).thenReturn(fname);
        when(definition.getTitle()).thenReturn(fname);
        when(definition.getTitle(anyString())).thenReturn(fname);
        when(definition.getDescription()).thenReturn("");
        when(definition.getDescription(anyString())).thenReturn("");
        when(definition.getTimeout()).thenReturn(10000);
        when(definition.getType()).thenReturn(type);
        when(definition.getParameters()).thenReturn(Collections.emptySet());
        when(definition.getLifecycleState()).thenReturn(PortletLifecycleState.PUBLISHED);
        return definition;
    }

    private void addFragment(String name, String owner, int precedence) throws Exception {
        final String xml =
                "<dlm:fragment xmlns:dlm=\"http://org.apereo.portal.layout.dlm.config\" name=\""
                        + name
                        + "\" ownerID=\""
                        + owner
                        + "\" precedence=\""
                        + precedence
                        + "\"><dlm:audience evaluatorFactory=\""
                        + "org.apereo.portal.layout.dlm.providers.AllUsersEvaluatorFactory\"/>"
                        + "</dlm:fragment>";
        fragments.put(name, new FragmentDefinition(parse(xml).getDocumentElement()));
    }

    private static Document parse(String xml) {
        try {
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setIgnoringComments(true);
            return factory.newDocumentBuilder()
                    .parse(
                            new InputSource(
                                    new ByteArrayInputStream(
                                            xml.getBytes(StandardCharsets.UTF_8))));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String fixture(String name) {
        try (InputStream in =
                LayoutLoadDuringAChangeTest.class
                        .getClassLoader()
                        .getResourceAsStream(FIXTURES + name)) {
            assertNotNull("fixture " + name, in);
            return new String(IOUtils.toByteArray(in), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> fixtureLines(String resource) throws IOException {
        try (InputStream in =
                LayoutLoadDuringAChangeTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(resource, in);
            final List<String> lines = new ArrayList<>();
            for (final String line :
                    new String(IOUtils.toByteArray(in), StandardCharsets.UTF_8).split("\n")) {
                lines.add(line.trim());
            }
            return lines;
        }
    }

    private void dropTables() {
        for (int i = TABLES.length - 1; i >= 0; i--) {
            jdbc.execute("DROP TABLE " + TABLES[i] + " IF EXISTS");
        }
    }

    private void answerEntities() {
        when(portletEntityDao.getPortletEntitiesForUser(anyInt()))
                .thenReturn(Collections.emptySet());
        when(portletEntityRegistry.shouldBePersisted(any())).thenReturn(false);
    }
}
