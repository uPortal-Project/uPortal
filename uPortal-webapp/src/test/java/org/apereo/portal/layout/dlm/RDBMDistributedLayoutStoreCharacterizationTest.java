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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.events.Attribute;
import javax.xml.stream.events.XMLEvent;
import org.apereo.portal.AuthorizationException;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.events.IPortalLayoutEventFactory;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.io.xml.layout.LayoutExporter;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.IStylesheetUserPreferencesService;
import org.apereo.portal.layout.IUserLayoutHelper;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.PortletSubscribeIdResolver;
import org.apereo.portal.layout.TransientUserLayoutManagerWrapper;
import org.apereo.portal.layout.UserLayoutHelperImpl;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.dlm.providers.AttributeEvaluator;
import org.apereo.portal.layout.dlm.remoting.UpdatePreferencesServlet;
import org.apereo.portal.layout.node.IUserLayoutChannelDescription;
import org.apereo.portal.layout.node.IUserLayoutFolderDescription;
import org.apereo.portal.layout.node.IUserLayoutNodeDescription;
import org.apereo.portal.layout.node.UserLayoutChannelDescription;
import org.apereo.portal.layout.node.UserLayoutFolderDescription;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionParameterImpl;
import org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletEntityRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.SignInAttributes;
import org.apereo.portal.spring.locator.PortletDefinitionRegistryLocator;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.GoldenFiles;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.MapPopulator;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.portal.utils.Tuple;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.apereo.portal.xml.XmlUtilities;
import org.apereo.portal.xml.xpath.XPathOperations;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.dom4j.io.SAXReader;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.ModelAndView;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Characterization tests of the DLM layout store ({@link RDBMDistributedLayoutStore} and its JDBC
 * superclass): they pin what the store reads, writes and exports today, on a real database, so a
 * later step that changes the behaviour fails here with a diff. A test marked "Questionable" pins
 * behaviour that looks like a bug; it is reported in {@code
 * docs/developer/modernization/notes/dlm-layout-store.md} and left as it is.
 *
 * <p>The data is the portal's own: the system layout, two quickstart fragment layouts and the
 * migration-equivalence fixture (a fragment, and fixture-zoe's layout as uPortal 5.17.9 exported it
 * after she renamed, deleted, moved and added nodes), copied from uPortal-start commit 56c8c36
 * (Apache License 2.0) into {@code org/apereo/portal/layout/dlm/characterization}. Each test
 * imports them through {@link IUserLayoutStore#importLayout}, as {@code dataInit} does.
 *
 * <p>The layout tables are created from the 5.17 schema of the database the test runs on ({@code
 * org/apereo/portal/hibernate/ddl}), so the DB integration workflow runs these tests on every
 * vendor. The goldens are recorded on HSQLDB ({@link GoldenFiles}); on SQL Server each golden line
 * is read through the database's {@code varchar} conversion, like the 5.17 columns store it.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:rdbmDistributedLayoutStoreTestContext.xml")
public class RDBMDistributedLayoutStoreCharacterizationTest {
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

    private static final String USER_VIEWS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViews";

    /** The layout cache that all sessions of a user share, as the portal's is */
    private LayoutCachingService layoutCachingService;

    @Autowired
    @Qualifier("persistence")
    private IPortletEntityDao portletEntityDao;

    @Autowired private IPortletEntityRegistry portletEntityRegistry;

    @Autowired private CacheManager cacheManager;

    private JdbcTemplate jdbc;
    private boolean caseSensitiveNames;
    private TransactionTemplate transaction;
    private DatabaseVendor vendor;
    private final Map<String, IPortletDefinition> portlets = new LinkedHashMap<>();

    /** zoe's portlet entities, by layout node id */
    private final Map<String, IPortletEntity> entities = new TreeMap<>();

    private final Map<String, FragmentDefinition> fragments = new LinkedHashMap<>();
    private final AtomicInteger profileIds = new AtomicInteger(100);

    private Object previousAuthorizationService;

    /** Fragment portlets the user may not render */
    private final List<String> forbidden = new ArrayList<>();

    /** Whether the permission for the forbidden ones depends on a source that doesn't answer */
    private boolean sourceFails;

    @Autowired private IPersonAttributeDao personAttributeDao;

    @Autowired private SignInAttributes signInAttributes;

    @Before
    public void setUp() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        layoutCachingService = new LayoutCachingService();
        layoutCachingService.setLayoutCache(new ConcurrentMapCache("layouts"));
        layoutCachingService.setIncompleteLayoutCache(new ConcurrentMapCache("incomplete"));
        transaction = new TransactionTemplate(transactionManager);
        vendor = DatabaseVendor.of(dataSource);
        caseSensitiveNames = caseSensitiveTableNames();
        dropTables();
        for (final String table : TABLES) {
            if (caseSensitiveNames) {
                final String lower = table.toLowerCase(Locale.ROOT);
                jdbc.execute(
                        createTable(table)
                                .replaceFirst(
                                        "(?i)create table " + table, "create table " + lower));
                jdbc.execute("CREATE VIEW " + table + " AS SELECT * FROM " + lower);
            } else {
                jdbc.execute(createTable(table));
            }
        }
        // The portal probes the database once at startup, with the layout tables in place: probe
        // again now that they exist, and register the store's join queries with the result
        ((InitializingBean) databaseMetadata).afterPropertiesSet();
        ((InitializingBean) AopTestUtils.getTargetObject(store)).afterPropertiesSet();
        assertTrue(vendor.id() + " supports outer joins", databaseMetadata.supportsOuterJoins());
        for (final String cache : cacheManager.getCacheNames()) {
            cacheManager.getCache(cache).clear();
        }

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
        forbidden.clear();
        sourceFails = false;
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.canRender(anyString()))
                .thenAnswer(
                        i ->
                                !forbidden.contains(i.<String>getArgument(0))
                                        || (sourceFails && failedSource()));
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
                personAttributeDao,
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

    /**
     * A fragment subscriber's layout is the fragments' layouts with her own changes merged in: the
     * renamed tab, the moved and deleted portlets, her own tab, and the column widths from her own
     * and the fragments' structure attributes.
     */
    @Test
    public void readsTheMergedLayoutOfAFragmentSubscriber() {
        importAll();

        final IPerson zoe = person("fixture-zoe", ZOE);
        final DistributedUserLayout layout = layout(zoe, profile(zoe));

        final List<String> lines = outline(layout.getLayout());
        lines.addAll(
                preferences(
                        "structure", layout.getDistributedStructureStylesheetUserPreferences()));
        lines.addAll(preferences("theme", layout.getDistributedThemeStylesheetUserPreferences()));
        verify("dlm/zoe-merged-layout.txt", lines);
    }

    /** The rows the import of the 5.17 export writes for the subscriber and a fragment owner */
    @Test
    public void storesTheImportedLayoutsAsTheseRows() {
        importAll();

        final List<String> lines = rows(ZOE);
        lines.addAll(rows(FIXTURE_LO));
        lines.addAll(storedPreferences(ZOE));
        lines.addAll(storedPreferences(FIXTURE_LO));
        verify("dlm/imported-rows.txt", lines);
    }

    /**
     * Reading the layout and saving it back, as the layout manager does after a change, writes the
     * same rows, and the next read gives the same layout.
     */
    @Test
    public void savingTheReadLayoutWritesTheSameRows() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        final List<String> merged = outline(layout(zoe, profile).getLayout());
        final List<String> rows = rows(ZOE);

        // The DLM store saves the PLF the read left on the person and ignores the document it is
        // given, so a null document doesn't skip the save as RDBMUserLayoutStore's check intends
        store.setUserLayout(zoe, profile, null, false);
        assertEquals("rows after a save of a null document", rows, rows(ZOE));
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);

        assertEquals("rows after the save", rows, rows(ZOE));
        final IPerson again = person("fixture-zoe", ZOE);
        assertEquals(
                "layout read after the save",
                merged,
                outline(layout(again, profile(again)).getLayout()));
    }

    /**
     * A user's first sign-in: the system user's profile is copied, and the layout is the system
     * layout with every applicable fragment. Nothing is written to the layout tables until the
     * first save, which writes the user's own layout and points the profile at it.
     */
    @Test
    public void firstSignInCopiesTheTemplateProfileAndShowsTheFragments() {
        importAll();
        final IPerson newbie = person("newbie", NEWBIE);

        final IUserProfile profile = profile(newbie);
        // The counter store gave 101 to 104 to the fragment owners and zoe at their import
        assertEquals("profile id from the counter store", 105, profile.getProfileId());
        assertEquals("layout id of a copied profile", 0, profile.getLayoutId());
        final DistributedUserLayout layout = layout(newbie, profile);

        final List<String> lines = outline(layout.getLayout());
        lines.addAll(rows(NEWBIE));
        lines.add("-- after the first save");
        store.setUserLayout(newbie, profile, RDBMDistributedLayoutStore.getPLF(newbie), false);
        lines.addAll(rows(NEWBIE));
        verify("dlm/first-sign-in.txt", lines);
    }

    /**
     * A portlet parameter without a value, which an import can store. It is no override of the
     * definition, so nothing is stored for it, and the save doesn't fail.
     */
    @Test
    public void savesALayoutWithAPortletParameterWithoutAValue() {
        importAll();
        parameter("snappy", null);
        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        layout(zoe, profile);

        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);

        assertEquals("stored overrides", 0, storedOverrides());
    }

    /** The user sets and removes a value for such a parameter, on a portlet of their own */
    @Test
    public void overridesAParameterWithoutAValueOnAnOwnPortlet() throws Exception {
        overridesAParameterWithoutAValue("snappy");
    }

    /** The same on a portlet that comes from a fragment */
    @Test
    public void overridesAParameterWithoutAValueOnAFragmentsPortlet() throws Exception {
        overridesAParameterWithoutAValue("xkcd");
    }

    private void overridesAParameterWithoutAValue(String fname) throws Exception {
        final PortletDefinitionRegistryLocator locator =
                new PortletDefinitionRegistryLocator(portletDefinitionRegistry);
        locator.afterPropertiesSet();
        try {
            overrideAndReset(fname);
        } finally {
            locator.destroy();
        }
    }

    private void overrideAndReset(String fname) throws Exception {
        importAll();
        parameter(fname, null);
        final DistributedLayoutManager manager = signIn(profile(person("fixture-zoe", ZOE)));
        final String nodeId = manager.getSubscribeId(fname);

        setParameter(manager, nodeId, "mine");
        assertEquals("mine", parameterOf(manager, nodeId));

        setParameter(manager, nodeId, "");
        assertNotEquals("mine", parameterOf(manager, nodeId));
        assertEquals("stored overrides", 0, storedOverrides());
    }

    private int storedOverrides() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM UP_LAYOUT_PARAM WHERE USER_ID = ? AND STRUCT_PARM_NM = 'empty'",
                Integer.class,
                ZOE);
    }

    private static void setParameter(DistributedLayoutManager manager, String nodeId, String value)
            throws Exception {
        final IUserLayoutChannelDescription channel =
                (IUserLayoutChannelDescription) manager.getNode(nodeId);
        channel.setParameterValue("empty", value);
        assertTrue(manager.updateNode(channel));
        manager.saveUserLayout();
    }

    private static String parameterOf(DistributedLayoutManager manager, String nodeId) {
        return ((IUserLayoutChannelDescription) manager.getNode(nodeId)).getParameterValue("empty");
    }

    /** Gives a portlet definition the parameter "empty" */
    private void parameter(String fname, String value) {
        final IPortletDefinitionParameter parameter =
                new PortletDefinitionParameterImpl("empty", value);
        final IPortletDefinition definition = portlets.get(fname);
        when(definition.getParameters()).thenReturn(Collections.singleton(parameter));
        when(definition.getParameter("empty")).thenReturn(parameter);
        when(definition.getParametersAsUnmodifiableMap())
                .thenReturn(Collections.singletonMap("empty", parameter));
    }

    /**
     * The import of a profile gives it the layout id 1, although the user may have no layout. The
     * user signs in and saves a layout as a user without a profile does.
     */
    @Test
    public void importedProfileOfAUserWithoutALayoutIsAFirstSignIn() {
        importAll();
        final List<String> page = outline(firstSignIn().getLayout());
        final List<String> rows = rows(NEWBIE);
        final IPerson newbie = person("newbie", NEWBIE);
        final IUserProfile profile = profile(newbie);
        layout(newbie, profile);
        store.setUserLayout(newbie, profile, RDBMDistributedLayoutStore.getPLF(newbie), false);
        final List<String> saved = rows(NEWBIE);
        deleteLayout(NEWBIE);
        jdbc.update("UPDATE UP_USER SET NEXT_STRUCT_ID = NULL WHERE USER_ID = ?", NEWBIE);
        assertEquals("the imported profile", 1, profile(newbie).getLayoutId());

        final IPerson again = person("newbie", NEWBIE);
        final IUserProfile imported = profile(again);
        assertEquals("page", page, outline(layout(again, imported).getLayout()));
        assertEquals("next node id", rows.get(0), rows(NEWBIE).get(0));
        store.setUserLayout(again, imported, RDBMDistributedLayoutStore.getPLF(again), false);
        assertEquals("rows after the first save", saved, rows(NEWBIE));
    }

    /**
     * A user has one layout for all profiles. It doesn't matter which profile was there before the
     * first save, nor which one saves first.
     */
    @Test
    public void aFirstTabShowsInEveryProfileOfTheUser() throws Exception {
        importAll();
        addProfile("respondr");
        signInAsNewbie("default");
        signInAsNewbie("respondr");

        addTabAsNewbie("default", "First");
        assertEquals("layout ids", Arrays.asList(1, 1), layoutIds(NEWBIE));
        assertEquals(1, countTabs("respondr", "First"));

        addTabAsNewbie("respondr", "Second");
        for (final String profile : Arrays.asList("default", "respondr")) {
            assertEquals(profile, 1, countTabs(profile, "First"));
            assertEquals(profile, 1, countTabs(profile, "Second"));
        }
    }

    /** After a reset, every profile is as after a first sign-in, and so is what follows. */
    @Test
    public void aTabAddedAfterAResetShowsInEveryProfileOfTheUser() throws Exception {
        importAll();
        addProfile("respondr");
        final List<String> fresh = tabNames(signInAsNewbie("default").getUserLayoutDOM());
        addTabAsNewbie("default", "Before");
        assertEquals(1, countTabs("respondr", "Before"));

        reset(IUserLayoutHelper::resetUserLayoutAllProfiles);
        for (final String profile : Arrays.asList("default", "respondr")) {
            assertEquals(profile, fresh, tabNames(signInAsNewbie(profile).getUserLayoutDOM()));
        }

        addTabAsNewbie("respondr", "After");
        for (final String profile : Arrays.asList("default", "respondr")) {
            assertEquals(profile, 1, countTabs(profile, "After"));
            assertEquals(profile, 0, countTabs(profile, "Before"));
        }
    }

    /**
     * uPortal 5 wrote the layout id of the profile that saved first, and left the others at 0. A
     * change in one of those must not replace the user's layout.
     */
    @Test
    public void aProfileThatUPortal5LeftWithoutTheLayoutHasIt() throws Exception {
        importAll();
        addProfile("respondr");
        signInAsNewbie("respondr");
        addTabAsNewbie("default", "Mine");
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET LAYOUT_ID = 0"
                        + " WHERE USER_ID = ? AND PROFILE_FNAME = 'respondr'",
                NEWBIE);

        addTabAsNewbie("respondr", "Second");

        assertEquals(1, countTabs("default", "Mine"));
        assertEquals(1, countTabs("respondr", "Mine"));
    }

    /** The profiles share the layout, so a reset of the default profile resets it for all. */
    @Test
    public void aResetOfTheDefaultProfileResetsTheSharedLayout() throws Exception {
        importAll();
        addProfile("respondr");
        signInAsNewbie("respondr");
        addTabAsNewbie("default", "Mine");

        reset(IUserLayoutHelper::resetUserLayout);

        assertEquals(0, countTabs("default", "Mine"));
        assertEquals(0, countTabs("respondr", "Mine"));
    }

    /** A profile without stylesheets has those of the system's profile, also after a reset. */
    @Test
    public void aResetLeavesAProfileWithoutStylesheetsAsItIs() throws Exception {
        importAll();
        addProfile("respondr");
        final IUserProfile before = profile(NEWBIE, "respondr");
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET STRUCTURE_SS_ID = NULL, THEME_SS_ID = NULL"
                        + " WHERE USER_ID = ? AND PROFILE_FNAME = 'respondr'",
                NEWBIE);

        for (final BiConsumer<IUserLayoutHelper, IPersonAttributes> reset :
                List.<BiConsumer<IUserLayoutHelper, IPersonAttributes>>of(
                        IUserLayoutHelper::resetUserLayout,
                        IUserLayoutHelper::resetUserLayoutAllProfiles)) {
            reset(reset);
            final IUserProfile after = profile(NEWBIE, "respondr");
            assertEquals(before.getStructureStylesheetId(), after.getStructureStylesheetId());
            assertEquals(before.getThemeStylesheetId(), after.getThemeStylesheetId());
        }
    }

    /**
     * The profiles are imported before the layout, which the import stores for "default". The other
     * profile shows it too, because its layout id is 1 already.
     */
    @Test
    public void layoutImportedAfterAnotherProfileIsShownThere() {
        importAll();
        final List<String> own =
                outline(
                        store.getFragmentLayout(
                                person("fixture-zoe", ZOE), profile(ZOE, "default")));
        deleteLayout(ZOE);
        jdbc.update("UPDATE UP_USER_PROFILE SET PROFILE_FNAME = 'other' WHERE USER_ID = ?", ZOE);

        importFixture("fixture-zoe.layout.xml");

        assertEquals(
                own,
                outline(
                        store.getFragmentLayout(
                                person("fixture-zoe", ZOE), profile(ZOE, "other"))));
    }

    /** Another profile that the site offers to all, such as one for phones */
    private void addProfile(String fname) {
        jdbc.update(
                "INSERT INTO UP_USER_PROFILE (USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME,"
                        + " DESCRIPTION, LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID)"
                        + " SELECT USER_ID, 2, ?, PROFILE_NAME, DESCRIPTION, LAYOUT_ID,"
                        + " STRUCTURE_SS_ID, THEME_SS_ID"
                        + " FROM UP_USER_PROFILE WHERE USER_ID = ? AND PROFILE_FNAME = 'default'",
                fname,
                SYSTEM);
    }

    private DistributedLayoutManager signInAsNewbie(String profile) throws Exception {
        return signIn(person("newbie", NEWBIE), profile(NEWBIE, profile));
    }

    private void addTabAsNewbie(String profile, String name) throws Exception {
        final DistributedLayoutManager manager = signInAsNewbie(profile);
        addTab(manager, name);
        manager.saveUserLayout();
    }

    private int countTabs(String profile, String name) throws Exception {
        return Collections.frequency(tabNames(signInAsNewbie(profile).getUserLayoutDOM()), name);
    }

    private void reset(BiConsumer<IUserLayoutHelper, IPersonAttributes> reset) {
        final Map<String, List<Object>> attributes =
                Collections.singletonMap(IPerson.USERNAME, Collections.singletonList("newbie"));
        transaction.execute(
                status -> {
                    reset.accept(userLayoutHelper(), new NamedPersonImpl("newbie", attributes));
                    return null;
                });
    }

    private DistributedUserLayout firstSignIn() {
        final IPerson newbie = person("newbie", NEWBIE);
        return layout(newbie, profile(newbie));
    }

    private IUserProfile profile(int userId, String fname) {
        return store.getUserProfileByFname(person(userName(userId), userId), fname);
    }

    private String userName(int userId) {
        return jdbc.queryForObject(
                "SELECT USER_NAME FROM UP_USER WHERE USER_ID = ?", String.class, userId);
    }

    /**
     * The owner of a fragment has an imported profile, and no layout yet. A subscriber signs in
     * without the fragment and keeps the changes to its nodes. They are back once the owner's
     * layout is imported.
     */
    @Test
    public void subscriberKeepsChangesWhileTheFragmentOwnerHasNoLayout() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        deleteLayout(FIXTURE_LO);
        clearFragments();

        final DistributedUserLayout without = signInAsZoe();
        assertTrue(without.isFragmentMissing());
        assertEquals(
                Arrays.asList("Welcome", "_favorite", vendor.storedString("Mine ✓ « » &")),
                tabNames(without.getLayout()));
        assertEquals("rows after the sign-in", stored, stored(ZOE));

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        final DistributedUserLayout with = signInAsZoe();
        assertFalse(with.isFragmentMissing());
        assertEquals("page after the owner's import", page, outline(with.getLayout()));
    }

    /**
     * A group of the audience isn't found. Nobody can tell whether the subscriber is a member, so
     * the changes stay until the group is back.
     */
    @Test
    public void subscriberKeepsChangesWhileAGroupOfTheAudienceIsMissing() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        final String exported = export("fixture-zoe").asXML();

        answerAudience(this::missingGroup);
        final DistributedUserLayout without = signInAsZoe();
        assertFalse(without.isFragmentMissing());
        assertTrue("asked again soon", without.isIncomplete());
        assertEquals(
                Arrays.asList("Welcome", "_favorite", vendor.storedString("Mine ✓ « » &")),
                tabNames(without.getLayout()));
        assertEquals("rows after the sign-in", stored, stored(ZOE));
        assertEquals("export without the group", exported, export("fixture-zoe").asXML());

        answerAudience(() -> true);
        final DistributedUserLayout with = signInAsZoe();
        assertFalse(with.isFragmentMissing());
        assertEquals("page with the group", page, outline(with.getLayout()));
        assertEquals("rows with the group", stored, stored(ZOE));
    }

    /** The group can come back at any time, also during the sign-in */
    @Test
    public void subscriberKeepsChangesWhenTheGroupComesBackDuringTheSignIn() {
        importAll();
        signInAsZoe();
        final List<String> stored = stored(ZOE);
        final AtomicInteger questions = new AtomicInteger();
        answerAudience(() -> questions.getAndIncrement() > 0 || missingGroup());

        assertTrue(signInAsZoe().isIncomplete());
        assertEquals("rows after the sign-in", stored, stored(ZOE));
    }

    /** The user can change the layout while the group is missing, and loses nothing */
    @Test
    public void changesAreSavedWhileAGroupOfTheAudienceIsMissing() throws Exception {
        importAll();
        signInAsZoe();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager before = signIn(profile);
        // This stores the order of all tabs, with that of Welcome
        addTab(before, "Before");
        before.saveUserLayout();
        final List<String> stored = stored(ZOE);
        assertTrue(stored.toString(), stored.toString().contains("=u11l1"));

        answerAudience(this::missingGroup);
        answerAudience("Welcome", () -> false);
        final DistributedLayoutManager manager = signIn(profile);
        assertFalse(manager.isFragmentMissing());
        assertEquals("rows after the sign-in", stored, stored(ZOE));
        addTab(manager, "New");
        manager.saveUserLayout();

        answerAudience(() -> true);
        assertTrue("left Welcome", stored(ZOE).toString().contains("=u11l1"));
        final List<String> tabs = tabNames(signInAsZoe().getLayout());
        assertTrue(
                tabs.toString(),
                tabs.containsAll(
                        Arrays.asList(vendor.storedString("Umbenannt 名前 🎉"), "Before", "New")));
    }

    /** Without changes to the fragment there is nothing to keep */
    @Test
    public void userWithoutChangesCanChangeTheLayoutWhileAGroupIsMissing() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        answerAudience(this::missingGroup);
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        assertFalse(manager.isFragmentMissing());
        addTab(manager, "Mine");
        manager.saveUserLayout();

        answerAudience(() -> true);
        final DistributedLayoutManager with = signIn(person("newbie", NEWBIE), profile);
        assertTrue(tabNames(with.getUserLayoutDOM()).contains("Mine"));
        assertNotNull(firstTabOf(FIXTURE_LO, 1, with));
    }

    /** A change to the system's layout, which a fragment shows before its owner's first save */
    @Test
    public void changeToTheSystemsLayoutStaysWhileAGroupOfTheAudienceIsMissing() throws Exception {
        importAll();
        importSystemLayoutWithATab();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        profile(person("fixture-lo", FIXTURE_LO));
        resetFragmentOwner();
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        final IUserLayoutFolderDescription tab =
                (IUserLayoutFolderDescription) manager.getNode(firstTabOf(FIXTURE_LO, 0, manager));
        tab.setName("Renamed");
        assertTrue(manager.updateNode(tab));
        manager.saveUserLayout();
        final List<String> stored = stored(NEWBIE);

        answerAudience(this::missingGroup);
        assertFalse(signIn(person("newbie", NEWBIE), profile).isFragmentMissing());
        assertEquals(stored, stored(NEWBIE));
    }

    /** The group exists, and the subscriber isn't in it for a while */
    @Test
    public void subscriberWhoComesBackToTheAudienceHasTheChanges() throws Exception {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        answerAudience(() -> false);
        answerAudience("Welcome", () -> false);

        final DistributedLayoutManager manager = zoesSession();
        assertFalse(manager.isFragmentMissing());
        final String mine = vendor.storedString("Mine ✓ « » &");
        assertEquals(Arrays.asList("_favorite", mine), tabNames(manager.getUserLayoutDOM()));
        assertEquals("rows after the sign-in", stored, stored(ZOE));

        answerAudience(() -> true);
        answerAudience("Welcome", () -> true);
        assertEquals(page, outline(signInAsZoe().getLayout()));
        assertEquals(stored, stored(ZOE));
    }

    /** The user adds and moves tabs while the fragments don't apply */
    @Test
    public void changesToFragmentsStayWhenTheUserChangesTheLayoutWithoutThem() throws Exception {
        importAll();
        signInAsZoe();
        answerAudience(() -> false);
        answerAudience("Welcome", () -> false);
        final DistributedLayoutManager manager = zoesSession();
        final String root = manager.getRootFolderId();
        addTab(manager, "New");
        manager.saveUserLayout();
        change(
                m -> {
                    final List<String> tabs = Collections.list(m.getChildIds(root));
                    final int last = tabs.size() - 1;
                    return m.moveNode(tabs.get(last), root, tabs.get(last - 1));
                });
        final String mine = vendor.storedString("Mine ✓ « » &");
        assertEquals(Arrays.asList("_favorite", "New", mine), tabNames(signInAsZoe().getLayout()));

        answerAudience(() -> true);
        answerAudience("Welcome", () -> true);
        final List<String> tabs = tabNames(signInAsZoe().getLayout());
        assertTrue(tabs.toString(), tabs.contains(vendor.storedString("Umbenannt 名前 🎉")));
        assertEquals(Arrays.asList("New", mine), tabs.subList(tabs.size() - 2, tabs.size()));
        assertFalse("deleted", fnamesIn(zoesSession()).contains("calendar"));
    }

    @Test
    public void ownPortletInAColumnOfAFragmentIsBackWithIt() throws Exception {
        importAll();
        signInAsZoe();
        final DistributedLayoutManager manager = zoesSession();
        final String portlet = addOwnPortlet(manager, FIXTURE_FIRST);
        manager.saveUserLayout();
        answerAudience(() -> false);

        assertNull(zoesSession().getUserLayoutDOM().getElementById(portlet));

        answerAudience(() -> true);
        assertEquals(FIXTURE_FIRST, zoesSession().getParentId(portlet));
    }

    @Test
    public void portletsKeepTheirOrderWhenOneIsAddedWithoutTheFragment() throws Exception {
        importAll();
        signInAsZoe();
        final String own = "n" + structIdOf(ZOE, "CHAN_ID = 107");
        final String moved = "u10l1n12";
        final String column = zoesSession().getParentId(own);
        change(m -> m.moveNode(moved, column, own));
        assertEquals(
                Arrays.asList(moved, own, XKCD),
                Collections.list(zoesSession().getChildIds(column)));

        answerAudience(() -> false);
        final DistributedLayoutManager without = zoesSession();
        assertEquals(Collections.singletonList(own), Collections.list(without.getChildIds(column)));
        final String added = addOwnPortlet(without, column);
        without.saveUserLayout();

        answerAudience(() -> true);
        assertEquals(
                Arrays.asList(moved, own, XKCD, added),
                Collections.list(zoesSession().getChildIds(column)));
    }

    /** The place in the fragment that doesn't apply is older than the user's last move */
    @Test
    public void aPortletMovedOutOfAHiddenColumnStaysWhereItIsMoved() throws Exception {
        importAll();
        signInAsZoe();
        final String column = zoesSession().getParentId("n" + structIdOf(ZOE, "CHAN_ID = 107"));
        change(m -> m.moveNode(FILES, FIXTURE_OTHER_COLUMN, null));

        answerAudience(() -> false);
        assertEquals(WELCOME_SECOND, zoesSession().getParentId(FILES));
        change(m -> m.moveNode(FILES, column, null));

        answerAudience(() -> true);
        assertEquals(column, zoesSession().getParentId(FILES));
        assertEquals(1, positionsOf(FILES));
    }

    /** What is gone for good goes, also while other changes wait for their fragment */
    @Test
    public void changesToNodesThatAreGoneGoOneByOne() throws Exception {
        importAll();
        change(m -> m.moveNode(FILES, m.getParentId("n" + structIdOf(ZOE, "CHAN_ID = 107")), null));
        assertTrue(stored(ZOE).toString().contains("name=" + CALENDAR));
        answerAudience(() -> false);

        importWithout("welcome-lo.fragment-layout.xml", CALENDAR);
        signInAsZoe();
        assertFalse("removed by its owner", stored(ZOE).toString().contains("=" + CALENDAR));
        assertTrue(stored(ZOE).toString().contains("name=" + FILES));
        assertTrue("waits", stored(ZOE).toString().contains("=" + FIXTURE_TAB));

        fragments.remove("Welcome");
        clearFragments();
        signInAsZoe();
        assertFalse(stored(ZOE).toString(), stored(ZOE).toString().contains("=u11l1"));
        assertTrue("waits", stored(ZOE).toString().contains("=" + FIXTURE_TAB));

        answerAudience(() -> true);
        assertTrue(
                tabNames(signInAsZoe().getLayout())
                        .contains(vendor.storedString("Umbenannt 名前 🎉")));
    }

    @Test
    public void aResetClearsChangesToFragmentsThatDoNotApply() throws Exception {
        importAll();
        final String renamed = vendor.storedString("Umbenannt 名前 🎉");
        assertTrue(tabNames(signInAsZoe().getLayout()).contains(renamed));
        answerAudience(() -> false);
        final DistributedLayoutManager manager = zoesSession();
        assertTrue(transaction.execute(status -> manager.resetLayout((String) null)));

        answerAudience(() -> true);
        final Document layout = signInAsZoe().getLayout();
        assertNotNull("the fragment's tab", layout.getElementById(FIXTURE_TAB));
        assertFalse(tabNames(layout).toString(), tabNames(layout).contains(renamed));
    }

    /** The fragment doesn't apply, and its owner's layout can't be read at the same time */
    @Test
    public void changesStayWhileTheHiddenFragmentHasNoLayout() throws Exception {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        answerAudience(() -> false);
        deleteLayout(FIXTURE_LO);
        clearFragments();

        assertFalse(signInAsZoe().isFragmentMissing());
        assertEquals(stored, stored(ZOE));

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        answerAudience(() -> true);
        assertEquals(page, outline(signInAsZoe().getLayout()));
    }

    /** A fragment for other users can't be loaded. An id doesn't tell whether it is one of its */
    @Test
    public void changesStayWhileAFragmentForOthersCannotBeLoaded() throws Exception {
        importAll();
        final List<String> stored = stored(ZOE);
        answerAudience(() -> false);
        importWithout("welcome-lo.fragment-layout.xml", CALENDAR);
        addFragmentThatCannotBeLoaded("Others");

        final List<String> warnings = new ArrayList<>();
        logging(
                warnings,
                "The fragment",
                () -> {
                    assertFalse(signInAsZoe().isFragmentMissing());
                    clearFragments();
                    return signInAsZoe();
                });
        assertEquals("nothing goes", stored, stored(ZOE));
        assertEquals(warnings.toString(), 1, warnings.size());
        assertTrue(warnings.get(0), warnings.get(0).contains("'Others'"));

        fragments.remove("Others");
        clearFragments();
        signInAsZoe();
        assertFalse("removed by its owner", stored(ZOE).toString().contains("=" + CALENDAR));
        assertTrue("waits", stored(ZOE).toString().contains("=" + FIXTURE_TAB));
    }

    /** An administrator switches a fragment off for a while: its definition has no audience */
    @Test
    public void changesStayWhileTheFragmentHasNoAudience() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        withoutAudience("Fixture Ünïcødé");

        assertFalse(signInAsZoe().isFragmentMissing());
        assertEquals(stored, stored(ZOE));

        answerAudience(() -> true);
        assertEquals(page, outline(signInAsZoe().getLayout()));
    }

    /** An administrator switches the fragment off, and its owner prepares what it has later */
    @Test
    public void theOwnerOfAFragmentWithoutAnAudienceCanSaveTheLayout() throws Exception {
        importAll();
        withoutAudience("Fixture Ünïcødé");
        final IPerson owner = person("fixture-lo", FIXTURE_LO);
        final DistributedLayoutManager manager = signIn(owner, profile(owner));
        addTab(manager, "Prepared");
        manager.saveUserLayout();
        assertFalse(tabNames(signInAsZoe().getLayout()).contains("Prepared"));

        answerAudience(() -> true);
        final List<String> tabs = tabNames(signInAsZoe().getLayout());
        assertTrue(tabs.toString(), tabs.contains("Prepared"));
        assertTrue(tabs.toString(), tabs.contains(vendor.storedString("Umbenannt 名前 🎉")));
    }

    @Test
    public void theLayoutOfAFragmentWithoutAnAudienceCanBeImported() throws Exception {
        importAll();
        withoutAudience("Welcome");
        importWithout("welcome-lo.fragment-layout.xml", CALENDAR);

        answerAudience("Welcome", () -> true);
        final IPerson newbie = person("newbie", NEWBIE);
        final Document layout = signIn(newbie, profile(newbie)).getUserLayoutDOM();
        assertNotNull(layout.getElementById(WELCOME_TAB));
        assertNull(layout.getElementById(CALENDAR));
    }

    /** A fragment for other users can't be loaded, and the user renames a tab of another one */
    @Test
    public void aTabCanBeRenamedWhileAFragmentForOthersCannotBeLoaded() throws Exception {
        importAll();
        addFragmentThatCannotBeLoaded("Others of the rename");
        change(m -> rename(m, FIXTURE_TAB, "Mine now"));
        assertTrue(tabNames(signInAsZoe().getLayout()).contains("Mine now"));

        // Without the tab's own fragment nobody knows whether the user may rename it
        final DistributedLayoutManager manager = zoesSession();
        jdbc.update("DELETE FROM UP_USER WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();
        assertThrows(RuntimeException.class, () -> rename(manager, FIXTURE_TAB, "Not allowed"));
    }

    private void withoutAudience(String fragment) {
        ReflectionTestUtils.setField(fragments.get(fragment), "evaluators", new ArrayList<>());
        clearFragments();
    }

    /** The first fragment has an owner that isn't a user, so its load fails */
    private void addFragmentThatCannotBeLoaded(String name) throws Exception {
        final Map<String, FragmentDefinition> others = new LinkedHashMap<>(fragments);
        fragments.clear();
        addFragment(name, "others-lo", 90);
        fragments.putAll(others);
        answerAudience(name, () -> false);
        clearFragments();
    }

    private static boolean rename(DistributedLayoutManager manager, String tab, String name) {
        final IUserLayoutFolderDescription folder =
                (IUserLayoutFolderDescription) manager.getNode(tab);
        folder.setName(name);
        return manager.updateNode(folder);
    }

    /** The file has the changes to a fragment that the user doesn't see, and the import too */
    @Test
    public void exportAndImportKeepChangesToAFragmentThatDoesNotApply() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        answerAudience(() -> false);
        signInAsZoe();

        final List<String> warnings = new ArrayList<>();
        store.importLayout(exportWithWarnings("fixture-zoe", warnings));
        assertEquals(Collections.emptyList(), warnings);
        signInAsZoe();

        answerAudience(() -> true);
        assertEquals(withoutOwnIds(page), withoutOwnIds(outline(signInAsZoe().getLayout())));
    }

    private void answerAudience(BooleanSupplier answer) {
        answerAudience("Fixture Ünïcødé", answer);
    }

    private void answerAudience(String fragment, BooleanSupplier answer) {
        final Evaluator evaluator = mock(Evaluator.class);
        when(evaluator.isApplicable(any())).thenAnswer(i -> answer.getAsBoolean());
        ReflectionTestUtils.setField(
                fragments.get(fragment),
                "evaluators",
                new ArrayList<>(Collections.singletonList(evaluator)));
    }

    /** Who is in the audience can't be told, because the directory is down for a while */
    @Test
    public void subscriberKeepsChangesWhileASourceOfGroupsFails() throws Exception {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        answerAudience(this::failedSource);
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);

        final List<String> tabs = tabNames(manager.getUserLayoutDOM());
        assertFalse(tabs.toString(), tabs.contains(vendor.storedString("Umbenannt 名前 🎉")));
        assertTrue("another fragment", tabs.contains("Welcome"));
        assertEquals("rows after the sign-in", stored, stored(ZOE));
        assertFalse(manager.isFragmentMissing());
        assertTrue(manager.getDistributedUserLayout().isIncomplete());
        manager.saveUserLayout();
        assertEquals("rows after a save", stored, stored(ZOE));
        answerAudience(() -> true);
        assertEquals(page, outline(signInAsZoe().getLayout()));

        answerAudience(this::failedSource);
        change(m -> addTab(m, "New") != null);
        answerAudience(() -> true);
        final List<String> all = tabNames(signInAsZoe().getLayout());
        assertTrue(all.toString(), all.contains("New"));
        assertTrue(all.toString(), all.contains(vendor.storedString("Umbenannt 名前 🎉")));

        // All sources answer, and the user isn't in the audience any more
        answerAudience(() -> false);
        assertFalse(signInAsZoe().isFragmentMissing());
        assertTrue(stored(ZOE).toString(), stored(ZOE).toString().contains("=u10l1"));
    }

    /** The fragment is there, and the user has changes to portlets that depend on the source */
    @Test
    public void subscriberKeepsChangesToPortletsWhileASourceOfGroupsFails() throws Exception {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        for (final IPortletDefinition portlet : portlets.values()) {
            forbidden.add(portlet.getPortletDefinitionId().getStringId());
        }
        sourceFails = true;

        final DistributedUserLayout layout = signInAsZoe();
        assertTrue(layout.isIncomplete());
        assertNotEquals(page, outline(layout.getLayout()));
        assertEquals("rows after the sign-in", stored, stored(ZOE));

        final List<String> unavailable = new ArrayList<>(forbidden);
        forbidden.clear();
        assertEquals(page, outline(signInAsZoe().getLayout()));

        forbidden.addAll(unavailable);
        sourceFails = false;
        assertFalse(signInAsZoe().isFragmentMissing());
        assertEquals("without permission", stored, stored(ZOE));
        assertNull(zoesSession().getUserLayoutDOM().getElementById(XKCD));
    }

    /** The session has the attributes of the sign-in, and the store completes them */
    @Test
    public void subscriberKeepsChangesWhileASourceOfAttributesFails() {
        importAll();
        signInAsZoe();
        final List<String> stored = stored(ZOE);
        ReflectionTestUtils.setField(
                fragments.get("Fixture Ünïcødé"),
                "evaluators",
                new ArrayList<>(
                        Collections.singletonList(
                                new AttributeEvaluator("role", "equals", "staff"))));
        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put(IPerson.USERNAME, Collections.singletonList("fixture-zoe"));
        when(personAttributeDao.getPerson("fixture-zoe", null))
                .thenAnswer(
                        i -> {
                            if (!attributes.containsKey("role")) {
                                failedSource();
                            }
                            return new NamedPersonImpl("fixture-zoe", attributes);
                        });
        final IPerson zoe = person("fixture-zoe", ZOE);
        signInAttributes.set(zoe);

        assertTrue(layout(zoe, profile(zoe)).isIncomplete());
        assertEquals(stored, stored(ZOE));

        attributes.put("role", Collections.singletonList("staff"));
        zoe.setAttribute(Constants.PLF, (List<Object>) null);
        final DistributedUserLayout layout = layout(zoe, profile(zoe));
        assertFalse(layout.isIncomplete());
        assertTrue(tabNames(layout.getLayout()).contains(vendor.storedString("Umbenannt 名前 🎉")));
        assertEquals(stored, stored(ZOE));
    }

    /** The change that is kept during the outage doesn't undo a later one */
    @Test
    public void aPortletMovedAgainDuringAnOutageStaysThere() throws Exception {
        importAll();
        signInAsZoe();
        final String portlet = "u11l1n14";
        final String ownColumn = zoesSession().getParentId("n" + structIdOf(ZOE, "CHAN_ID = 107"));
        change(m -> m.moveNode(portlet, FIXTURE_LAST_COLUMN, null));
        final List<String> stored = stored(ZOE);

        answerAudience(this::failedSource);
        assertNotEquals(FIXTURE_LAST_COLUMN, zoesSession().getParentId(portlet));
        assertEquals(stored, stored(ZOE));
        change(m -> m.moveNode(portlet, ownColumn, null));

        answerAudience(() -> true);
        assertEquals(ownColumn, zoesSession().getParentId(portlet));
        assertEquals("one place", 1, positionsOf(portlet));
    }

    /** A file can name two places. The user's next move decides */
    @Test
    public void aPortletWithTwoPlacesStaysWhereItIsMoved() throws Exception {
        importAll();
        final String portlet = "u10l1n10";
        final org.dom4j.Element file =
                store.exportLayout(person("fixture-zoe", ZOE), profile(person("fixture-zoe", ZOE)));
        final org.dom4j.Element positions =
                (org.dom4j.Element)
                        file.selectSingleNode(
                                "//*[local-name()='positionSet'][../@name='Column'][../../@name[starts-with(., 'Mine')]]");
        final org.dom4j.Element column = positions.getParent();
        final org.dom4j.Element before =
                (org.dom4j.Element) column.selectSingleNode("preceding-sibling::folder");
        before.add(positions.createCopy());
        store.importLayout(file);
        assertEquals(2, positionsOf(portlet));
        assertEquals(
                "the last one counts",
                zoesSession().getParentId("n" + structIdOf(ZOE, "CHAN_ID = 107")),
                zoesSession().getParentId(portlet));

        change(m -> m.moveNode(portlet, "u10l1s8", null));
        assertEquals("u10l1s8", zoesSession().getParentId(portlet));
        assertEquals("it is where the fragment has it", 0, positionsOf(portlet));
    }

    private static final String FIXTURE_LAST_COLUMN = "u10l1s15";

    private int positionsOf(String nodeId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?"
                        + " AND TYPE = 'dlm:position' AND NAME = ?",
                Integer.class,
                ZOE,
                nodeId);
    }

    /** The new fragment has a locked tab, and the tabs of the user have to go after it */
    @Test
    public void ownTabsKeepTheirOrderWhenAFragmentWithALockedTabIsNew() throws Exception {
        importAll();
        answerAudience(() -> false);
        signInAsZoe();
        final DistributedLayoutManager manager = zoesSession();
        addTab(manager, "New");
        manager.saveUserLayout();
        final String root = manager.getRootFolderId();
        change(
                m -> {
                    final List<String> tabs = Collections.list(m.getChildIds(root));
                    final int last = tabs.size() - 1;
                    return m.moveNode(tabs.get(last), root, tabs.get(last - 1));
                });

        answerAudience(() -> true);
        final String mine = vendor.storedString("Mine ✓ « » &");
        final String locked = vendor.storedString("Zweiter Reiter Ω");
        for (int signIn = 1; signIn <= 3; signIn++) {
            final List<String> tabs = tabNames(signInAsZoe().getLayout());
            tabs.retainAll(Arrays.asList("New", mine, locked));
            assertEquals("sign-in " + signIn, Arrays.asList(locked, "New", mine), tabs);
        }
    }

    @Test
    public void userWithoutChangesCanChangeTheLayoutWhileASourceOfGroupsFails() throws Exception {
        importAll();
        answerAudience(this::failedSource);
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);

        assertFalse(manager.isFragmentMissing());
        assertTrue(manager.getDistributedUserLayout().isIncomplete());
        addTab(manager, "Mine");
        manager.saveUserLayout();

        assertTrue(
                tabNames(signIn(person("newbie", NEWBIE), profile).getUserLayoutDOM())
                        .contains("Mine"));
    }

    private boolean failedSource() {
        SourceFailures.add("ldap", new IllegalStateException("Connection refused"));
        return false;
    }

    private boolean missingGroup() {
        throw new MissingGroupException("Deleted", "local.1");
    }

    /**
     * A reset gives the owner the layout id 0, and the fragment shows the system's layout. The
     * subscriber's changes to the owner's old layout stay until the owner saves a new one.
     */
    @Test
    public void subscriberKeepsChangesAfterAResetOfTheFragmentOwner() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        resetFragmentOwner();

        assertTrue(signInAsZoe().isFragmentMissing());
        assertEquals("rows after the sign-in", stored, stored(ZOE));

        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();
        assertEquals("page without the reset", page, outline(signInAsZoe().getLayout()));

        resetFragmentOwner();
        final IPerson owner = person("fixture-lo", FIXTURE_LO);
        final IUserProfile profile = profile(owner);
        layout(owner, profile);
        store.setUserLayout(owner, profile, RDBMDistributedLayoutStore.getPLF(owner), false);
        clearFragments();
        assertFalse(signInAsZoe().isFragmentMissing());
        assertFalse("a change to the old layout", stored(ZOE).toString().contains("=u10l1s7"));
    }

    /** The owner's layout is read with the owner's own profile, which needs no stylesheets */
    @Test
    public void subscriberKeepsChangesWhileTheOwnersProfileHasNoStylesheets() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        profile(person("fixture-lo", FIXTURE_LO));
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET STRUCTURE_SS_ID = 0, THEME_SS_ID = 0 WHERE USER_ID = ?",
                FIXTURE_LO);
        clearFragments();

        final DistributedUserLayout layout = signInAsZoe();
        assertFalse(layout.isFragmentMissing());
        assertEquals(page, outline(layout.getLayout()));
        assertEquals(stored, stored(ZOE));
    }

    /**
     * The owner has a layout id and a row for it, but no nodes. The system's layout is read then.
     */
    @Test
    public void subscriberKeepsChangesWhileTheOwnersLayoutHasNoNodes() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        jdbc.update("DELETE FROM UP_LAYOUT_PARAM WHERE USER_ID = ?", FIXTURE_LO);
        jdbc.update("DELETE FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();

        assertTrue(signInAsZoe().isFragmentMissing());
        assertEquals("rows after the sign-in", stored, stored(ZOE));

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        assertEquals(page, outline(signInAsZoe().getLayout()));
    }

    /**
     * The file has node ids in place of paths, so it can't be imported. The export says so once,
     * and doesn't fail, because a full export would skip every later type.
     */
    @Test
    public void exportOfASubscriberAfterAResetOfTheFragmentOwnerWarns() {
        importAll();
        signInAsZoe();
        resetFragmentOwner();

        final List<String> warnings = new ArrayList<>();
        final org.dom4j.Element exported = exportWithWarnings("fixture-zoe", warnings);

        assertEquals("u10l1s7", exported.valueOf("//@dlm:origin"));
        assertEquals(warnings.toString(), 1, warnings.size());
        assertTrue(warnings.get(0), warnings.get(0).contains("user 'fixture-zoe' is damaged"));
        assertTrue(warnings.get(0), warnings.get(0).endsWith("[fixture-lo]"));

        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();
        store.importLayout(exported);
        assertTrue(
                "the change to the owner's tab is lost",
                stored(ZOE).toString().contains("dlm:origin=## DLM: ORPHANED DATA ##"));
        importFixture("fixture-zoe.layout.xml");
        warnings.clear();
        exportWithWarnings("fixture-zoe", warnings);
        assertEquals(Collections.emptyList(), warnings);
    }

    /**
     * One exporter lives as long as the portal, and must not keep the system's layout as the
     * owner's
     */
    @Test
    public void exporterSeesTheOwnersLayoutOnceItIsBack() {
        importAll();
        signInAsZoe();
        final String file = export("fixture-zoe").asXML();
        jdbc.update("DELETE FROM UP_LAYOUT_PARAM WHERE USER_ID = ?", FIXTURE_LO);
        jdbc.update("DELETE FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();
        final LayoutExporter exporter = exporter();
        assertNotEquals(file, exporter.exportData("fixture-zoe").second.asXML());

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();

        assertEquals(file, exporter.exportData("fixture-zoe").second.asXML());
    }

    /** The export of a running portal has the user's latest changes, however often it is asked */
    @Test
    public void exporterSeesALaterChangeOfTheUser() {
        importAll();
        final LayoutExporter exporter = exporter();
        final String before = exporter.exportData("fixture-zoe").second.asXML();

        store.importLayout(read(before.replace("Umbenannt", "Later")));

        final String after = exporter.exportData("fixture-zoe").second.asXML();
        assertTrue(after, after.contains("Later"));
        assertFalse(after, after.contains("Umbenannt"));
    }

    private void importSystemLayoutWithATab() {
        store.importLayout(
                read(
                        fixture("system.layout.xml")
                                .replace(
                                        "</folder>\n</layout>",
                                        "<folder hidden=\"false\" immutable=\"false\""
                                                + " name=\"System tab\" type=\"regular\""
                                                + " unremovable=\"false\"/></folder></layout>")));
    }

    private org.dom4j.Element exportWithWarnings(String userName, List<String> warnings) {
        return logging(warnings, "The export", () -> export(userName));
    }

    /** Adds the store's messages with that start to the list */
    private static <T> T logging(List<String> messages, String start, Supplier<T> action) {
        final ch.qos.logback.classic.Logger log =
                (ch.qos.logback.classic.Logger)
                        LoggerFactory.getLogger(RDBMDistributedLayoutStore.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        log.addAppender(appender);
        try {
            return action.get();
        } finally {
            log.detachAppender(appender);
            for (final ILoggingEvent event : appender.list) {
                if (event.getMessage().startsWith(start)) {
                    messages.add(event.getFormattedMessage());
                }
            }
        }
    }

    /** Only the users with changes to the missing fragment are kept from changing their layouts */
    @Test
    public void userWithoutChangesToAMissingFragmentCanChangeTheLayout() throws Exception {
        importAll();
        profile(person("welcome-lo", WELCOME_LO));
        deleteLayout(WELCOME_LO);
        clearFragments();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);

        assertFalse(manager.isFragmentMissing());
        // This looks for the tab in every fragment, and in the missing one first
        final IUserLayoutFolderDescription tab =
                (IUserLayoutFolderDescription) manager.getNode(firstTabOf(FIXTURE_LO, 1, manager));
        tab.setName("Hello");
        assertTrue(manager.updateNode(tab));
        addTab(manager, "Mine");
        manager.saveUserLayout();

        final List<String> tabs =
                tabNames(signIn(person("newbie", NEWBIE), profile).getUserLayoutDOM());
        assertTrue(tabs.toString(), tabs.containsAll(Arrays.asList("Hello", "Mine")));
    }

    /** A change to the system's layout, which a fragment shows before its owner's first save */
    @Test
    public void changeToTheSystemsLayoutInAFragmentDoesNotKeepTheUserFromChanges()
            throws Exception {
        importAll();
        importSystemLayoutWithATab();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        profile(person("fixture-lo", FIXTURE_LO));
        resetFragmentOwner();
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        // Under the layout id 0. Her own copy of the system's layout has the tab too.
        final String systemTab = firstTabOf(FIXTURE_LO, 0, manager);
        final IUserLayoutFolderDescription tab =
                (IUserLayoutFolderDescription) manager.getNode(systemTab);
        tab.setName("Renamed");
        assertTrue(manager.updateNode(tab));
        manager.saveUserLayout();
        assertTrue(stored(NEWBIE).toString(), stored(NEWBIE).toString().contains("=u10l0s"));

        assertFalse(signIn(person("newbie", NEWBIE), profile).isFragmentMissing());
    }

    /** Every kind of change is refused before it reaches the session's or the stored layout */
    @Test
    public void changesAreRefusedWhileAFragmentIsMissing() throws Exception {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        final List<String> stored = stored(ZOE);
        deleteLayout(FIXTURE_LO);
        clearFragments();
        final DistributedLayoutManager manager = signIn(profile(person("fixture-zoe", ZOE)));
        assertTrue(manager.isFragmentMissing());
        final List<String> shown = outline(manager.getUserLayoutDOM());
        final String tabId = "s" + structIdOf(ZOE, "NAME LIKE 'Mine%'");
        final String portletId = "n" + structIdOf(ZOE, "CHAN_ID = 107");

        assertRefused(() -> addTab(manager, "New"));
        assertRefused(() -> addColumn(manager, tabId));
        assertRefused(() -> manager.moveNode(portletId, tabId, null));
        assertRefused(() -> manager.deleteNode(tabId));
        final IUserLayoutFolderDescription tab =
                (IUserLayoutFolderDescription) manager.getNode(tabId);
        tab.setName("Renamed");
        assertRefused(() -> manager.updateNode(tab));

        assertEquals("the page", shown, outline(manager.getUserLayoutDOM()));
        manager.saveUserLayout();
        assertEquals("rows after a save", stored, stored(ZOE));

        // The same session gets the fragment back when it next asks before a change
        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        assertFalse(manager.isFragmentMissing());
        assertEquals(page, outline(manager.getUserLayoutDOM()));
        addTab(manager, "New");
        manager.saveUserLayout();
        final List<String> tabs = tabNames(signInAsZoe().getLayout());
        assertTrue(
                tabs.toString(),
                tabs.containsAll(Arrays.asList(vendor.storedString("Umbenannt 名前 🎉"), "New")));
    }

    /** The user moved a portlet out of the fragment, to the first place of a column of her own */
    @Test
    public void movedPortletKeepsItsPlaceWhileItsFragmentIsMissing() throws Exception {
        importAll();
        signInAsZoe();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager before = signIn(profile);
        final String own = "n" + structIdOf(ZOE, "CHAN_ID = 107");
        final String column = before.getParentId(own);
        final String moved = "u10l1n12";
        assertTrue(before.moveNode(moved, column, own));
        before.saveUserLayout();
        final List<String> order = Collections.list(signIn(profile).getChildIds(column));
        assertEquals(Arrays.asList(moved, own), order.subList(0, 2));
        deleteLayout(FIXTURE_LO);
        clearFragments();

        final DistributedLayoutManager without = signIn(profile);
        assertEquals(Collections.singletonList(own), Collections.list(without.getChildIds(column)));
        without.saveUserLayout();

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        assertEquals(order, Collections.list(signIn(profile).getChildIds(column)));
    }

    /** The layout API refuses a change in the user's language, and stores nothing */
    @Test
    public void layoutActionWhileAFragmentIsMissingAnswers409InTheUsersLanguage() throws Exception {
        importAll();
        signInAsZoe();
        final List<String> stored = stored(ZOE);
        deleteLayout(FIXTURE_LO);
        clearFragments();
        final DistributedLayoutManager manager = signIn(profile(person("fixture-zoe", ZOE)));
        // As in mvcContext.xml
        final ReloadableResourceBundleMessageSource messages =
                new ReloadableResourceBundleMessageSource();
        messages.setBasename("classpath:/properties/i18n/Messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setAlwaysUseMessageFormat(true);
        messages.setFallbackToSystemLocale(false);

        final String[][] expected = {
            {"en", "Your change wasn't saved, because part of your page"},
            {"fr", "Votre modification n'a pas été enregistrée, car"},
            {"es", "No se guardó el cambio, porque una parte de su página"}
        };
        for (final String[] language : expected) {
            final MockHttpServletRequest request = new MockHttpServletRequest();
            request.addPreferredLocale(Locale.forLanguageTag(language[0]));
            final MockHttpServletResponse response = new MockHttpServletResponse();
            final UpdatePreferencesServlet servlet = servlet(request, manager);
            servlet.setMessageSource(messages);

            final Object error =
                    servlet.addTab(request, response, new String[] {"100"}).getModel().get("error");

            assertEquals(409, response.getStatus());
            assertTrue(error.toString(), error.toString().startsWith(language[1]));
        }
        assertEquals(stored, stored(ZOE));
    }

    /**
     * The sessions of a user share the merged layout, so a change in the older one is refused too
     */
    @Test
    public void olderSessionKeepsChangesWhenAFragmentGoesMissing() throws Exception {
        importAll();
        signInAsZoe();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager older = signIn(profile);
        assertFalse(older.isFragmentMissing());
        // A change that the older session makes with the fragment, and saves without it
        addTab(older, "Before");
        deleteLayout(FIXTURE_LO);
        clearFragments();
        signIn(profile);

        assertRefused(() -> addTab(older, "After"));
        older.saveUserLayout();

        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();
        final List<String> tabs = tabNames(signInAsZoe().getLayout());
        assertTrue(
                tabs.toString(),
                tabs.containsAll(Arrays.asList(vendor.storedString("Umbenannt 名前 🎉"), "Before")));
        assertFalse(tabs.toString(), tabs.contains("After"));
    }

    /** The administrators' list of fragments leaves out the layout of the missing one */
    @Test
    public void fragmentLayoutCopiesWithoutTheMissingFragment() {
        importAll();
        profile(person("fixture-lo", FIXTURE_LO));
        deleteLayout(FIXTURE_LO);
        clearFragments();

        final Set<String> owners = store.getFragmentLayoutCopies().keySet();
        assertTrue(owners.toString(), owners.contains("welcome-lo"));
        assertFalse(owners.toString(), owners.contains("fixture-lo"));
    }

    private void resetFragmentOwner() {
        // As UserLayoutHelperImpl.resetUserLayout. The rows of the old layout stay.
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 0 WHERE USER_ID = ?", FIXTURE_LO);
        clearFragments();
    }

    private List<String> stored(int userId) {
        final List<String> stored = rows(userId);
        stored.addAll(storedPreferences(userId));
        return stored;
    }

    private static void assertRefused(ThrowingRunnable change) {
        final PortalException refused = assertThrows(PortalException.class, change);
        assertTrue(refused.toString(), refused.getMessage().contains("is missing"));
    }

    private static String firstTabOf(int owner, int layoutId, DistributedLayoutManager manager) {
        final Element root =
                (Element) manager.getUserLayoutDOM().getDocumentElement().getFirstChild();
        for (Node child = root.getFirstChild(); child != null; child = child.getNextSibling()) {
            final String id = ((Element) child).getAttribute("ID");
            if (id.startsWith("u" + owner + "l" + layoutId + "s")) {
                return id;
            }
        }
        throw new AssertionError("no tab of user " + owner);
    }

    /**
     * The owner signs in and saves a first layout, as any user with an imported profile does. The
     * owner's profile has style preferences, which an import can store too.
     */
    @Test
    public void fragmentOwnerWithAnImportedProfileSavesAFirstLayout() {
        importAll();
        deleteLayout(FIXTURE_LO);
        clearFragments();
        final IPerson owner = person("fixture-lo", FIXTURE_LO);
        final IUserProfile profile = profile(owner);
        assertFalse("style preferences", storedPreferences(FIXTURE_LO).isEmpty());

        layout(owner, profile);
        store.setUserLayout(owner, profile, RDBMDistributedLayoutStore.getPLF(owner), false);

        clearFragments();
        assertNotNull(signInAsZoe());
    }

    /**
     * The owner of a fragment has a profile without a layout id and without stylesheets. The
     * fragment is read with the system's profile then, whose layout id is 1 once it was imported.
     * It isn't the owner's, so the fragment's users can sign in.
     */
    @Test
    public void subscriberSignsInWhileTheOwnersProfileHasNoLayoutIdAndNoStylesheets() {
        importAll();
        deleteLayout(FIXTURE_LO);
        profile(person("fixture-lo", FIXTURE_LO));
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET LAYOUT_ID = 0, STRUCTURE_SS_ID = 0, THEME_SS_ID = 0"
                        + " WHERE USER_ID = ?",
                FIXTURE_LO);
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE USER_ID = ?", SYSTEM);
        clearFragments();

        assertNotNull(firstSignIn());
        final List<String> stored = stored(ZOE);
        assertTrue(signInAsZoe().isFragmentMissing());
        assertEquals("rows after the sign-in", stored, stored(ZOE));
    }

    /** A subscriber's layout is imported before the owner's: the error names the owner */
    @Test
    public void importOfASubscriberBeforeTheFragmentOwnersLayoutFails() {
        importAll();
        final List<String> rows = rows(ZOE);
        deleteLayout(FIXTURE_LO);
        clearFragments();

        try {
            importFixture("fixture-zoe.layout.xml");
            fail("an import that loses the changes to the fragment");
        } catch (RuntimeException e) {
            assertTrue(
                    e.toString(),
                    String.valueOf(rootCause(e).getMessage()).contains("'fixture-lo'"));
        }
        assertEquals(rows, rows(ZOE));
    }

    /** The export would have the ids of the fragment's nodes in place of their paths */
    @Test
    public void exportOfASubscriberWhileTheFragmentOwnerHasNoLayoutFails() {
        importAll();
        deleteLayout(FIXTURE_LO);

        try {
            export("fixture-zoe");
            fail("an export with ids of nodes");
        } catch (RuntimeException e) {
            assertTrue(
                    e.toString(),
                    String.valueOf(rootCause(e).getMessage()).contains("'fixture-lo'"));
        }
    }

    /** A layout whose UP_USER_LAYOUT row is missing isn't replaced */
    @Test
    public void nodesWithoutALayoutRowAreKept() {
        importAll();
        jdbc.update("DELETE FROM UP_USER_LAYOUT WHERE USER_ID = ?", ZOE);
        final List<String> rows = rows(ZOE);

        try {
            signInAsZoe();
            fail("a sign-in with the system's layout");
        } catch (RuntimeException e) {
            assertEquals(rows, rows(ZOE));
        }
    }

    private DistributedUserLayout signInAsZoe() {
        final IPerson zoe = person("fixture-zoe", ZOE);
        return layout(zoe, profile(zoe));
    }

    /** As after a restart, or once the caches have expired */
    private void clearFragments() {
        for (final String cache :
                new String[] {
                    USER_VIEWS,
                    "org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors",
                    "org.apereo.portal.layout.dlm.RDBMDistributedLayoutStore.fragmentNodeInfoCache"
                }) {
            cacheManager.getCache(cache).clear();
        }
    }

    private static Throwable rootCause(Throwable e) {
        return e.getCause() == null ? e : rootCause(e.getCause());
    }

    private void deleteLayout(int userId) {
        for (final String table :
                new String[] {"UP_LAYOUT_PARAM", "UP_LAYOUT_STRUCT", "UP_USER_LAYOUT"}) {
            jdbc.update("DELETE FROM " + table + " WHERE USER_ID = ?", userId);
        }
    }

    /**
     * The export of an imported layout gives back the file the portal ships, apart from the
     * differences pinned in the golden (comments and the order of attributes are not compared).
     */
    @Test
    public void exportGivesBackTheImportedFiles() throws Exception {
        importAll();

        final List<String> lines = new ArrayList<>();
        for (final Object[] user :
                new Object[][] {
                    {"fixture-zoe", ZOE, "fixture-zoe.layout.xml"},
                    {"fixture-lo", FIXTURE_LO, "fixture-lo.fragment-layout.xml"},
                    {"system", SYSTEM, "system.layout.xml"}
                }) {
            final IPerson person = person((String) user[0], (Integer) user[1]);
            final List<String> exported = outline(dom(store.exportLayout(person, profile(person))));
            // The file's text as this database's columns store it
            final List<String> shipped = new ArrayList<>();
            for (final String line : outline(parse(fixture((String) user[2])))) {
                shipped.add(vendor == DatabaseVendor.SQLSERVER ? vendorLine(line) : line);
            }
            lines.add("-- " + user[2] + ": exported, not in the file");
            lines.addAll(minus(exported, shipped));
            lines.add("-- " + user[2] + ": in the file, not exported");
            lines.addAll(minus(shipped, exported));
        }
        verify("dlm/export-differences.txt", lines);
    }

    /** Importing an exported layout again writes the same rows */
    @Test
    public void importOfAnExportWritesTheSameRows() {
        importAll();
        final List<String> rows = rows(ZOE);
        final IPerson zoe = person("fixture-zoe", ZOE);
        final org.dom4j.Element exported = store.exportLayout(zoe, profile(zoe));

        store.importLayout(exported);

        assertEquals(rows, rows(ZOE));
    }

    /** Exporting the layout of a user without any profile or layout writes nothing (MOD-I154) */
    @Test
    public void exportOfAUserWithoutALayoutWritesNothing() {
        importAll();
        final List<String> rows = rows(NEWBIE);

        assertNull(export("newbie"));

        assertEquals(rows, rows(NEWBIE));
    }

    /**
     * A user who has a layout and another profile, but no "default" one: the export has the user's
     * own layout, as it had when it stored a "default" profile first, and writes nothing. The
     * import stores that profile, and the user sees the same page.
     */
    @Test
    public void exportOfALayoutWithoutTheDefaultProfileWritesNothing() {
        importAll();
        jdbc.update("UPDATE UP_USER_PROFILE SET PROFILE_FNAME = 'other' WHERE USER_ID = ?", ZOE);
        final IPerson zoe = person("fixture-zoe", ZOE);
        final List<String> page =
                outline(layout(zoe, store.getUserProfileByFname(zoe, "other")).getLayout());
        final List<String> rows = rows(ZOE);

        final org.dom4j.Element exported = export("fixture-zoe");

        assertEquals("rows after the export", rows, rows(ZOE));
        final IPerson again = person("fixture-zoe", ZOE);
        assertEquals(
                "layout exported with a stored default profile",
                outline(dom(store.exportLayout(again, profile(again)))),
                outline(dom(exported)));

        jdbc.update("DELETE FROM UP_USER_PROFILE WHERE USER_ID = ?", ZOE);
        jdbc.update("DELETE FROM UP_LAYOUT_PARAM WHERE USER_ID = ?", ZOE);
        jdbc.update("DELETE FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?", ZOE);
        jdbc.update("DELETE FROM UP_USER_LAYOUT WHERE USER_ID = ?", ZOE);
        store.importLayout(exported);
        final IPerson imported = person("fixture-zoe", ZOE);
        assertEquals(
                "page after the import",
                withoutOwnIds(page),
                withoutOwnIds(outline(layout(imported, profile(imported)).getLayout())));
    }

    /** An import numbers the user's own nodes again */
    private static List<String> withoutOwnIds(List<String> outline) {
        return outline.stream()
                .map(line -> line.replaceAll(" ID=\"[ns][0-9]+\"", ""))
                .collect(Collectors.toList());
    }

    /**
     * A user whose "default" profile has no layout, as an older export stored it, and who saved a
     * layout under another profile: the export has the user's own layout, not the system's.
     */
    @Test
    public void exportOfADefaultProfileWithoutALayoutHasTheUsersOwnLayout() {
        importAll();
        final List<String> own = outline(dom(export("fixture-zoe")));
        saveTheLayoutUnderAnotherProfile(ZOE);

        assertEquals(own, outline(dom(export("fixture-zoe"))));
    }

    /** The same user: the export doesn't raise the next node id to the system user's */
    @Test
    public void exportOfADefaultProfileWithoutALayoutWritesNothing() {
        importAll();
        saveTheLayoutUnderAnotherProfile(ZOE);
        jdbc.update("UPDATE UP_USER SET NEXT_STRUCT_ID = 1 WHERE USER_ID = ?", ZOE);
        final List<String> rows = rows(ZOE);

        export("fixture-zoe");

        assertEquals(rows, rows(ZOE));
    }

    /**
     * The same for a fragment's owner, after the export of a subscriber has read the layout that
     * the fragment shows, which is the system's: one export has one cache of layouts.
     */
    @Test
    public void exportOfAFragmentOwnerAfterASubscriberHasTheOwnersOwnLayout() {
        importAll();
        final List<String> own = outline(dom(export("fixture-lo")));
        saveTheLayoutUnderAnotherProfile(FIXTURE_LO);
        final LayoutExporter exporter = exporter();

        exporter.exportData("fixture-zoe");

        assertEquals(own, outline(dom(exporter.exportData("fixture-lo").second)));
    }

    /** A sign-in under such a "default" profile has the user's own layout, too */
    @Test
    public void signInUnderADefaultProfileWithoutALayoutHasTheUsersOwnLayout() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        final List<String> own = outline(store.getFragmentLayout(zoe, profile(zoe)));
        saveTheLayoutUnderAnotherProfile(ZOE);

        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        assertEquals(own, outline(store.getFragmentLayout(zoe, profile)));
        assertEquals("the profile has it now", 1, profile.getLayoutId());
    }

    /** The changes of a subscriber name the nodes of a fragment by the id of the owner's layout */
    @Test
    public void fragmentOfAnOwnerWithoutALayoutInTheDefaultProfileIsTheOwners() {
        importAll();
        final List<String> page = outline(signInAsZoe().getLayout());
        saveTheLayoutUnderAnotherProfile(FIXTURE_LO);
        clearFragments();

        assertEquals(page, outline(signInAsZoe().getLayout()));
    }

    /** An export looks up the layouts of the fragments' owners, and stores no profile for them */
    @Test
    public void exportOfASubscriberWritesNothingForTheFragmentOwner() {
        importAll();
        final List<String> own = outline(dom(export("fixture-zoe")));
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET PROFILE_FNAME = 'other' WHERE USER_ID = ?", FIXTURE_LO);
        cacheManager.getCache(USER_VIEWS).clear(); // as in the JVM of a dataExport
        final List<String> rows = rows(FIXTURE_LO);

        final List<String> exported = outline(dom(export("fixture-zoe")));

        assertEquals("the owner's rows", rows, rows(FIXTURE_LO));
        assertEquals("the subscriber's layout", own, exported);
    }

    /** The user has a layout, but the "default" profile has the layout id 0 and another has 1 */
    private void saveTheLayoutUnderAnotherProfile(int userId) {
        jdbc.update(
                "INSERT INTO UP_USER_PROFILE (USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME,"
                        + " DESCRIPTION, LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID)"
                        + " SELECT USER_ID, 900, 'other', PROFILE_NAME, DESCRIPTION, 1,"
                        + " STRUCTURE_SS_ID, THEME_SS_ID FROM UP_USER_PROFILE WHERE USER_ID = ?",
                userId);
        jdbc.update(
                "UPDATE UP_USER_PROFILE SET LAYOUT_ID = 0"
                        + " WHERE USER_ID = ? AND PROFILE_FNAME = 'default'",
                userId);
    }

    /** A user with a layout and no profile at all: the export still writes nothing */
    @Test
    public void exportOfALayoutWithoutAnyProfileWritesNothing() {
        importAll();
        jdbc.update("DELETE FROM UP_USER_PROFILE WHERE USER_ID = ?", ZOE);
        jdbc.update("UPDATE UP_USER SET NEXT_STRUCT_ID = 1 WHERE USER_ID = ?", ZOE);
        final List<String> rows = rows(ZOE);

        final org.dom4j.Element exported = export("fixture-zoe");

        assertEquals("rows after the export", rows, rows(ZOE));
        final IPerson again = person("fixture-zoe", ZOE);
        assertEquals(
                "layout exported with a stored default profile",
                outline(dom(store.exportLayout(again, profile(again)))),
                outline(dom(exported)));
    }

    /**
     * A layout node whose portlet was deleted: the user's own node shows as the placeholder
     * channel, and the next save drops it. A fragment's node (xkcd) still shows the definition the
     * fragment was activated with, until the fragment's cached view is rebuilt.
     */
    @Test
    public void portletThatNoLongerExists() {
        importAll();
        portlets.remove("snappy");
        portlets.remove("xkcd");

        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        final List<String> lines = outline(layout(zoe, profile).getLayout());
        lines.add("-- rows after a save");
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);
        lines.addAll(rows(ZOE));
        verify("dlm/missing-portlet.txt", lines);
    }

    /**
     * A deleted portlet that is not the last node of its folder: the next save drops its node and
     * keeps the nodes after it. Here fixture-rich-content in zoe's second column is followed by her
     * position set, which places the xkcd portlet she moved there. The save used to return before
     * it saved the next sibling, and every node after the deleted portlet was lost.
     */
    @Test
    public void deletedPortletKeepsItsFollowingSiblingsOnSave() {
        importAll();
        portlets.remove("fixture-rich-content");

        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        layout(zoe, profile);
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);

        final List<String> rows = rows(ZOE);
        final String stored = String.join("\n", rows);
        assertTrue(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 13 next=0 child=15 "));
        assertFalse(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 14 "));
        assertTrue(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 15 next=0 child=16 "));
        assertTrue(stored, stored.contains("name=u10l1n10 type=dlm:position"));
        verify("dlm/missing-portlet-siblings.txt", rows);
    }

    /**
     * Two deleted portlets in a row, ahead of a portlet that still exists and the user's position
     * set: the save drops both and keeps the column's other nodes.
     */
    @Test
    public void twoDeletedPortletsInARowKeepTheNodesAfterThem() {
        importAll();
        final String column =
                "<channel fname=\"fixture-rich-content\" unremovable=\"false\" hidden=\"false\""
                        + " immutable=\"false\"/>";
        final String layout = fixture("fixture-zoe.layout.xml");
        assertEquals(1, layout.split(column, -1).length - 1);
        store.importLayout(
                read(
                        layout.replace(
                                column,
                                "<channel fname=\"bookmarks\" unremovable=\"false\""
                                        + " hidden=\"false\" immutable=\"false\"/>"
                                        + "<channel fname=\"calendar\" unremovable=\"false\""
                                        + " hidden=\"false\" immutable=\"false\"/>"
                                        + column)));
        portlets.remove("bookmarks");
        portlets.remove("calendar");

        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        layout(zoe, profile);
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);

        final String stored = String.join("\n", rows(ZOE));
        assertFalse(stored, stored.contains(" chan=104 "));
        assertFalse(stored, stored.contains(" chan=105 "));
        final String richContent = structIdOf(ZOE, "CHAN_ID = 107");
        assertNotNull(stored, richContent);
        // The column's first child is now fixture-rich-content, followed by the position set
        assertTrue(
                stored,
                stored.contains(" child=" + richContent + " ext=null chan=null name=Column"));
        assertTrue(stored, stored.contains("name=u10l1n10 type=dlm:position"));
    }

    /** A deleted portlet that is its folder's only child leaves the folder, empty, in place */
    @Test
    public void deletedPortletThatIsTheOnlyChildLeavesItsFolderEmpty() {
        importAll();
        portlets.remove("snappy");

        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        layout(zoe, profile);
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);

        final String stored = String.join("\n", rows(ZOE));
        assertTrue(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 11 next=13 child=0 "));
        assertFalse(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 12 "));
        assertTrue(stored, stored.contains("UP_LAYOUT_STRUCT 20 1 13 next=0 child=14 "));
    }

    private String structIdOf(int userId, String condition) {
        final List<Integer> ids =
                jdbc.queryForList(
                        "SELECT STRUCT_ID FROM UP_LAYOUT_STRUCT WHERE USER_ID = ? AND " + condition,
                        Integer.class,
                        userId);
        return ids.size() == 1 ? String.valueOf(ids.get(0)) : null;
    }

    /** Import refuses a layout that places a portlet the portal doesn't have */
    @Test
    public void importOfAPortletThatDoesNotExist() {
        importAll();
        portlets.remove("snappy");
        final List<String> rows = rows(ZOE);

        try {
            importFixture("fixture-zoe.layout.xml");
            fail("import of a layout with an unknown portlet");
        } catch (IllegalArgumentException e) {
            assertEquals(
                    "No portlet with fname=snappy exists referenced by node n12 from layout for"
                            + " fixture-zoe",
                    e.getMessage());
        }
        assertEquals("rows after the failed import", rows, rows(ZOE));
    }

    /** Import refuses a layout of a user the portal doesn't know */
    @Test
    public void importOfAnUnknownUser() {
        try {
            store.importLayout(
                    read(
                            "<layout xmlns:dlm=\"http://www.uportal.org/layout/dlm\""
                                    + " username=\"nobody\"><folder name=\"Root folder\" type=\"root\""
                                    + " hidden=\"false\" immutable=\"false\" unremovable=\"true\"/>"
                                    + "</layout>"));
            fail("import for an unknown user");
        } catch (RuntimeException e) {
            assertEquals(
                    "Unrecognized user nobody; you must import users before their layouts or set"
                            + " org.apereo.portal.io.layout.errorOnMissingUser to false.",
                    e.getMessage());
        }
    }

    /**
     * A fragment that was removed from the portal: the user's changes to its nodes are left out of
     * the merged layout, and the read saves the user's layout without them, also without the user's
     * delete of the Welcome calendar. The tab order and the column order of the favorites have no
     * effect without the fragment, and go too.
     */
    @Test
    public void fragmentThatWasRemoved() {
        importAll();
        fragments.remove("Welcome");

        final IPerson zoe = person("fixture-zoe", ZOE);
        final List<String> lines = outline(layout(zoe, profile(zoe)).getLayout());
        lines.add("-- rows after the read");
        lines.addAll(rows(ZOE));
        verify("dlm/removed-fragment.txt", lines);
    }

    /** Profiles: lookup, copy, update, the system profiles and the error for an unknown name */
    @Test
    public void profiles() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);

        final IUserProfile profile = profile(zoe);
        assertEquals("zoe's profile was copied at the import", 104, profile.getProfileId());
        assertEquals(1, profile.getLayoutId());
        assertEquals("default", profile.getProfileFname());
        assertEquals("HTML browser profile", profile.getProfileName());
        assertEquals(stylesheetId(STRUCTURE), profile.getStructureStylesheetId());
        assertEquals(stylesheetId(THEME), profile.getThemeStylesheetId());
        assertFalse(profile.isSystemProfile());
        assertEquals(Collections.singleton(104), store.getUserProfileList(zoe).keySet());

        final IUserProfile system = store.getSystemProfileByFname("default");
        assertTrue(system.isSystemProfile());
        assertEquals(1, system.getProfileId());
        assertEquals(1, store.getSystemProfileList().size());

        profile.setThemeStylesheetId(stylesheetId(STRUCTURE));
        profile.setStructureStylesheetId(stylesheetId(THEME));
        profile.setProfileName("Renamed");
        store.updateUserProfile(zoe, profile);
        final IUserProfile updated = profile(zoe);
        assertEquals(stylesheetId(STRUCTURE), updated.getThemeStylesheetId());
        assertEquals(stylesheetId(THEME), updated.getStructureStylesheetId());
        assertEquals("Renamed", updated.getProfileName());

        try {
            store.getUserProfileByFname(zoe, "respondr");
            fail("a profile the system user doesn't have");
        } catch (RuntimeException e) {
            assertEquals(
                    "Unable to find User Profile for userId 0 and profile respondr",
                    e.getMessage());
        }
    }

    /** The hidden, immutable and unremovable flags each come from their own column */
    @Test
    public void nodeFlagsAreReadFromTheirOwnColumns() {
        importAll();
        jdbc.update(
                "UPDATE UP_LAYOUT_STRUCT SET HIDDEN = 'Y', IMMUTABLE = 'N', UNREMOVABLE = 'N'"
                        + " WHERE USER_ID = ? AND STRUCT_ID = 11",
                ZOE);
        jdbc.update(
                "UPDATE UP_LAYOUT_STRUCT SET HIDDEN = 'N', IMMUTABLE = 'Y', UNREMOVABLE = 'N'"
                        + " WHERE USER_ID = ? AND STRUCT_ID = 13",
                ZOE);
        jdbc.update(
                "UPDATE UP_LAYOUT_STRUCT SET HIDDEN = 'N', IMMUTABLE = 'N', UNREMOVABLE = 'Y'"
                        + " WHERE USER_ID = ? AND STRUCT_ID = 12",
                ZOE);

        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        final Document layout = layout(zoe, profile).getLayout();

        assertEquals("true/false/false", flags(layout.getElementById("s11")));
        assertEquals("false/true/false", flags(layout.getElementById("s13")));
        assertEquals("false/false/true", flags(layout.getElementById("n12")));

        // And the save writes each flag back to its own column
        jdbc.update(
                "UPDATE UP_LAYOUT_STRUCT SET HIDDEN = NULL, IMMUTABLE = NULL, UNREMOVABLE = NULL WHERE USER_ID = ?",
                ZOE);
        store.setUserLayout(zoe, profile, RDBMDistributedLayoutStore.getPLF(zoe), false);
        assertEquals("YNN", storedFlags(11));
        assertEquals("NYN", storedFlags(13));
        assertEquals("NNY", storedFlags(12));
    }

    private String storedFlags(int structId) {
        return jdbc.queryForObject(
                "SELECT HIDDEN, IMMUTABLE, UNREMOVABLE FROM UP_LAYOUT_STRUCT"
                        + " WHERE USER_ID = ? AND STRUCT_ID = ?",
                (rs, n) -> rs.getString(1) + rs.getString(2) + rs.getString(3),
                ZOE,
                structId);
    }

    private static String flags(Element element) {
        assertNotNull(element);
        return element.getAttribute("hidden")
                + "/"
                + element.getAttribute("immutable")
                + "/"
                + element.getAttribute("unremovable");
    }

    /**
     * A structure attribute on a fragment node that the user changed (here the width of the
     * favorites column) is stored under the fragment node's id.
     */
    @Test
    public void importOfAStructureAttributeOnAFragmentNode() {
        importAll();
        final String column = "name=\"Column\" type=\"favorite_column\" unremovable=\"false\">";
        final String layout = fixture("fixture-zoe.layout.xml");
        assertEquals(1, layout.split(column, -1).length - 1);
        store.importLayout(
                read(
                        layout.replace(
                                column,
                                column
                                        + "<structure-attribute><name>width</name>"
                                        + "<value>55%</value></structure-attribute>")));

        assertTrue(
                storedPreferences(ZOE).toString(),
                storedPreferences(ZOE)
                        .contains(
                                "UP_SS_USER_PREFS "
                                        + ZOE
                                        + " 104 "
                                        + STRUCTURE
                                        + " u"
                                        + FAVORITE_LO
                                        + "l1s5 width=55%"));
    }

    /** The export leaves out a deleted portlet. It used to write a placeholder channel for it. */
    @Test
    public void exportOfAPortletThatNoLongerExists() {
        importAll();
        portlets.remove("snappy");
        final IPerson zoe = person("fixture-zoe", ZOE);

        final List<String> lines = new ArrayList<>();
        for (final String line : outline(dom(store.exportLayout(zoe, profile(zoe))))) {
            if (line.contains(" channel ")) {
                lines.add(line);
            }
        }
        verify("dlm/export-missing-portlet.txt", lines);
    }

    /**
     * The export of a layout with a deleted portlet can be imported again. Its position goes with
     * it. The portlets after it keep their places and preferences.
     */
    @Test
    public void exportWithoutADeletedPortletCanBeImported() {
        importAll();
        importZoeWithBookmarks("bookmarks");
        entity(
                "n" + structIdOf(ZOE, "CHAN_ID = 107"),
                new PortletPreferenceImpl("color", false, "red"));
        portlets.remove("bookmarks");

        final List<String> warnings = new ArrayList<>();
        final org.dom4j.Element exported = exportWithWarnings("fixture-zoe", warnings);

        final String deleted = "n" + structIdOf(ZOE, "CHAN_ID = 104");
        assertEquals(
                List.of(
                        "The export of the layout of user 'fixture-zoe' leaves out the node "
                                + deleted
                                + ". Its portlet was deleted or isn't approved."),
                warnings);
        assertFalse(exported.asXML(), exported.asXML().contains(MissingPortletDefinition.FNAME));
        assertFalse(exported.asXML(), exported.asXML().contains("\"" + deleted + "\""));

        entities.clear();
        store.importLayout(exported);
        assertZoeHasRichContentWithItsPreference();
    }

    /**
     * An export of uPortal 5 has a placeholder for a deleted portlet, and its paths count it. The
     * import leaves it out with its position, and imports the rest.
     */
    @Test
    public void importOfAPlaceholderLeavesItOut() {
        importAll();

        importZoeWithBookmarks(MissingPortletDefinition.FNAME);

        assertZoeHasRichContentWithItsPreference();
    }

    /** As above, for a portal that is set to leave out every portlet that it doesn't have */
    @Test
    public void importThatIgnoresMissingPortletsLeavesThemOut() {
        importAll();
        portlets.remove("bookmarks");
        final RDBMDistributedLayoutStore target = AopTestUtils.getTargetObject(store);
        target.setErrorOnMissingPortlet(false);
        try {
            importZoeWithBookmarks("bookmarks");
        } finally {
            target.setErrorOnMissingPortlet(true);
        }

        assertZoeHasRichContentWithItsPreference();
    }

    /** zoe's layout with a portlet before fixture-rich-content, and a preference of each */
    private void importZoeWithBookmarks(String fname) {
        final String second = "fixture-zoe:/layout/folder/folder[2]/folder[2]/channel";
        final org.dom4j.Element layout = read(fixture("fixture-zoe.layout.xml"));
        final org.dom4j.Element richContent =
                (org.dom4j.Element)
                        layout.selectSingleNode("//channel[@fname='fixture-rich-content']");
        final org.dom4j.Element before = richContent.createCopy();
        before.addAttribute("fname", fname);
        final List<org.dom4j.Node> column = richContent.getParent().content();
        column.add(column.indexOf(richContent), before);

        final org.dom4j.Element position =
                (org.dom4j.Element)
                        layout.selectSingleNode("//dlm:position[@fname='fixture-rich-content']");
        final org.dom4j.Element positionBefore = position.createCopy();
        positionBefore.addAttribute("fname", fname);
        positionBefore.addAttribute("name", second + "[1]");
        position.addAttribute("name", second + "[2]");
        final List<org.dom4j.Node> positions = position.getParent().content();
        positions.add(positions.indexOf(position), positionBefore);

        final org.dom4j.Element preferences = layout.addElement("preferences");
        addPreference(preferences, second + "[1]", fname, "blue");
        addPreference(preferences, second + "[2]", "fixture-rich-content", "red");
        store.importLayout(layout);
    }

    private static void addPreference(
            org.dom4j.Element preferences, String entity, String fname, String value) {
        final org.dom4j.Element entry = preferences.addElement("entry");
        entry.addAttribute("entity", entity);
        entry.addAttribute("channel", fname);
        entry.addAttribute("name", "color");
        entry.addElement("value").setText(value);
    }

    /** zoe's own column has fixture-rich-content and then xkcd, and nothing of another portlet */
    private void assertZoeHasRichContentWithItsPreference() {
        final Document layout = signInAsZoe().getLayout();
        final String nodeId = "n" + structIdOf(ZOE, "CHAN_ID = 107");
        assertEquals(
                List.of("fixture-rich-content", "xkcd"),
                fnamesOf((Element) layout.getElementById(nodeId).getParentNode()));
        assertEquals(List.of("entity " + nodeId + " color=[red]"), entityLines());
        assertEquals(
                List.of(nodeId, "u" + FIXTURE_LO + "l1n10"),
                jdbc.queryForList(
                        "SELECT NAME FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?"
                                + " AND TYPE = 'dlm:position' AND NAME LIKE '%n%' ORDER BY STRUCT_ID",
                        String.class, ZOE));
    }

    private static List<String> fnamesOf(Element column) {
        final List<String> fnames = new ArrayList<>();
        for (final Element portlet : elementsIn(column)) {
            fnames.add(portlet.getAttribute("fname"));
        }
        return fnames;
    }

    /**
     * Two portlets in a row of a fragment's column were deleted. After an export and import of the
     * owner and the subscriber, the subscriber's change to the portlet after them is still there.
     */
    @Test
    public void subscriberKeepsAChangeAfterDeletedPortletsOfAFragment() {
        importAll();
        final org.dom4j.Element fragment = read(fixture("fixture-lo.fragment-layout.xml"));
        final org.dom4j.Element first = fragmentNode(fragment, "u" + FIXTURE_LO + "l1n9");
        final List<org.dom4j.Node> column = first.getParent().content();
        for (int i = 1; i <= 2; i++) {
            final String fname = "deleted-" + i;
            portlets.put(fname, portlet(fname, 200 + i));
            final org.dom4j.Element deleted = first.createCopy();
            deleted.addAttribute("ID", "n" + (20 + i));
            deleted.addAttribute("fname", fname);
            column.add(column.indexOf(first) + i, deleted);
        }
        importFragment(fragment);
        portlets.remove("deleted-1");
        portlets.remove("deleted-2");
        clearFragments();
        final List<String> page = allFnames(signInAsZoe().getLayout());
        assertEquals(2, Collections.frequency(page, MissingPortletDefinition.FNAME));
        page.removeAll(List.of(MissingPortletDefinition.FNAME));

        final org.dom4j.Element owner = export("fixture-lo");
        final org.dom4j.Element subscriber = export("fixture-zoe");
        store.importLayout(owner);
        clearFragments();
        store.importLayout(subscriber);

        assertEquals(page, allFnames(signInAsZoe().getLayout()));
    }

    /**
     * A fragment and a subscriber as uPortal 5.17.9 exported them after two portlets in a row were
     * deleted. The subscriber's paths count one of them, so each means the next portlet now. The
     * fname finds the right one. A parameter has no fname, so it is dropped, with a warning.
     */
    @Test
    public void filesOfUPortal5WithTwoDeletedPortletsInARow() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        importFixture("two-deleted-portlets.fragment-layout.xml");
        clearFragments();

        final List<String> warnings =
                warningsOf(() -> importFixture("two-deleted-portlets.layout.xml"));

        final Document layout = signInAsZoe().getLayout();
        final String column = "u" + FIXTURE_LO + "l1s8";
        assertEquals(
                List.of("fixture-rich-content", "salon"), fnamesOf(layout.getElementById(column)));
        assertEquals(
                List.of("fixture-rich-content", "xkcd"),
                fnamesOf((Element) layout.getElementById(XKCD).getParentNode()));
        assertEquals(List.of("entity " + XKCD + " size=[big]"), entityLines());
        assertFalse(
                String.join("\n", outline(layout)),
                String.join("\n", outline(layout)).contains("fixtureParameter"));
        assertEquals(
                List.of(
                        "The import of the layout of user 'fixture-zoe' drops a change to the portlet"
                                + " fixture-lo:/layout/folder/folder[3]/folder/channel[4], because"
                                + " the file can mean another portlet: fixtureParameter"),
                warnings);
    }

    /** The second of the two is the first portlet of the next column here */
    @Test
    public void twoDeletedPortletsInARowCanBeInTwoColumns() {
        importAll();
        final String placeholder = "<channel fname=\"DLMStaticMissingChannel\" ID=\"n31\"/>";
        final org.dom4j.Element owner = read(fixture("fixture-lo.fragment-layout.xml"));
        final org.dom4j.Element tab = (org.dom4j.Element) owner.selectNodes("folder/folder").get(2);
        ((org.dom4j.Element) tab.selectNodes("folder").get(0)).add(read(placeholder));
        ((org.dom4j.Element) tab.selectNodes("folder").get(1))
                .elements()
                .add(0, read(placeholder.replace("n31", "n32")));
        store.importLayout(owner);
        clearFragments();
        final String target = "fixture-lo:/layout/folder/folder[3]/folder[2]/channel[2]";

        final List<String> warnings =
                warningsOf(
                        () ->
                                store.importLayout(
                                        read(
                                                fixture("two-deleted-portlets.layout.xml")
                                                        .replaceAll(
                                                                "(dlm:target=)\"[^\"]*\"",
                                                                "$1\"" + target + "\""))));

        assertEquals(
                List.of(
                        "The import of the layout of user 'fixture-zoe' drops a change to the portlet "
                                + target
                                + ", because the file can mean another portlet: fixtureParameter"),
                warnings);
    }

    /** The fname can't say which of the two xkcd the file means, so nothing is changed */
    @Test
    public void changesToAPortletThatIsTwiceAfterTheDeletedOnesAreDropped() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        store.importLayout(
                read(
                        fixture("two-deleted-portlets.fragment-layout.xml")
                                .replace("fname=\"salon\"", "fname=\"xkcd\"")));
        clearFragments();

        final List<String> warnings =
                warningsOf(() -> importFixture("two-deleted-portlets.layout.xml"));

        final String dropped =
                "The import of the layout of user 'fixture-zoe' drops a change to the portlet"
                        + " fixture-lo:/layout/folder/folder[3]/folder/channel[4], because the file"
                        + " can mean another portlet: ";
        assertEquals(
                List.of(
                        dropped + "fixtureParameter",
                        dropped + "dlm:position",
                        dropped + "preference size"),
                warnings);
        final Element column = signInAsZoe().getLayout().getElementById("u" + FIXTURE_LO + "l1s8");
        assertEquals(List.of("fixture-rich-content", "xkcd", "xkcd"), fnamesOf(column));
        assertEquals(List.of(), entityLines());
    }

    /** The paths of a user's own nodes are found in the file itself, also at a second import */
    @Test
    public void aSecondImportOfTheFileOfUPortal5IsTheSame() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        importFixture("two-deleted-portlets.fragment-layout.xml");
        final String placeholder = "<channel fname=\"" + MissingPortletDefinition.FNAME + "\"/>";
        final String channel = "<channel fname=\"fixture-rich-content\" unremovable=\"false\"";
        final String file =
                fixture("two-deleted-portlets.layout.xml")
                        .replace(channel, placeholder + placeholder + channel + "/>" + channel)
                        .replace(
                                "fixture-zoe:/layout/folder/folder[2]/folder[2]/channel\"",
                                "fixture-zoe:/layout/folder/folder[2]/folder[2]/channel[3]\"");
        clearFragments();
        store.importLayout(read(file));
        final List<String> first = outline(signInAsZoe().getLayout());

        final List<String> warnings = warningsOf(() -> store.importLayout(read(file)));

        assertEquals(warnings.toString(), 1, warnings.size());
        assertTrue(warnings.get(0), warnings.get(0).endsWith("fixtureParameter"));
        assertEquals(first, outline(signInAsZoe().getLayout()));
    }

    /** A user's copy of a fragment's portlet, which holds changes to it, has the path as origin */
    @Test
    public void theOriginOfAPortletIsFoundByFname() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        importFixture("two-deleted-portlets.fragment-layout.xml");
        clearFragments();
        final org.dom4j.Element layout = read(fixture("two-deleted-portlets.layout.xml"));
        final org.dom4j.Element tab = (org.dom4j.Element) layout.selectSingleNode("folder/folder");
        tab.addElement("channel")
                .addAttribute("fname", "xkcd")
                .addAttribute("hidden", "false")
                .addAttribute("immutable", "false")
                .addAttribute("unremovable", "false")
                .addAttribute(
                        tab.attribute("origin").getQName(),
                        "fixture-lo:/layout/folder/folder[3]/folder/channel[4]");

        store.importLayout(layout);

        final String stored = stored(ZOE).toString();
        assertTrue(stored, stored.contains("dlm:origin=" + XKCD));
        assertFalse(stored, stored.contains("dlm:origin=u" + FIXTURE_LO + "l1n34"));
    }

    /** The path of a portlet before the deleted ones means the same portlet in every version */
    @Test
    public void aParameterOfAPortletBeforeTheDeletedOnesIsImported() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        importFixture("two-deleted-portlets.fragment-layout.xml");
        clearFragments();
        final String target = "dlm:target=\"fixture-lo:/layout/folder/folder[3]/folder/channel";
        final String file = fixture("two-deleted-portlets.layout.xml");
        assertTrue(file, file.contains(target + "[4]\""));

        store.importLayout(read(file.replace(target + "[4]\"", target + "\"")));

        final Element richContent =
                signInAsZoe().getLayout().getElementById("u" + FIXTURE_LO + "l1n9");
        assertEquals(1, elementsIn(richContent).size());
        assertEquals("fixtureParameter", elementsIn(richContent).get(0).getAttribute("name"));
    }

    /** The same change to a parameter stays without deleted portlets in the owner's file */
    @Test
    public void aParameterOfAFragmentsPortletIsImported() {
        importAll();
        portlets.put("salon", portlet("salon", 201));
        importFixture("two-deleted-portlets.fragment-layout.xml");
        importFixture("fixture-lo.fragment-layout.xml");
        clearFragments();

        store.importLayout(
                read(
                        fixture("two-deleted-portlets.layout.xml")
                                .replace(
                                        "dlm:target=\"fixture-lo:/layout/folder/folder[3]/folder/channel[4]\"",
                                        "dlm:target=\"fixture-lo:/layout/folder/folder[3]/folder/channel[2]\"")));

        final Element xkcd = signInAsZoe().getLayout().getElementById(XKCD);
        assertEquals(1, elementsIn(xkcd).size());
        assertEquals("fixtureParameter", elementsIn(xkcd).get(0).getAttribute("name"));
    }

    /**
     * A subscriber's changes to a portlet that its fragment doesn't have any more. The export wrote
     * them with the node's id, which can be another node in the portal that imports the file.
     */
    @Test
    public void changesToADeletedPortletOfAFragmentAreNotExported() {
        importAll();
        portlets.remove("xkcd");
        portlets.remove("calendar");
        clearFragments();

        final List<String> warnings = new ArrayList<>();
        final String exported = exportWithWarnings("fixture-zoe", warnings).asXML();

        assertEquals(
                List.of(
                        "The export of the layout of user 'fixture-zoe' leaves out changes to nodes"
                                + " that the layouts of these users don't have any more:"
                                + " [fixture-lo, welcome-lo]"),
                warnings);
        assertFalse(exported, exported.contains("u" + FIXTURE_LO + "l1n10"));
        assertFalse(exported, exported.contains("u" + WELCOME_LO + "l1n13"));
        assertTrue(exported, exported.contains("fname=\"fixture-rich-content\""));
        store.importLayout(read(exported));
        assertEquals("a second export", exported, export("fixture-zoe").asXML());
    }

    /** A file that an earlier version wrote with node ids */
    @Test
    public void theImportDropsNodeIdsOfAnotherPortal() {
        importAll();
        final String path = "welcome-lo:/layout/folder/folder[3]/folder[2]/channel";
        final String file = fixture("fixture-zoe.layout.xml");
        assertTrue(file, file.contains(path));

        final List<String> warnings =
                warningsOf(
                        () ->
                                store.importLayout(
                                        read(file.replace(path, "u" + FIXTURE_LO + "l1n12"))));

        assertEquals(
                List.of(
                        "The import of the layout of user 'fixture-zoe' drops a dlm:delete of an"
                                + " unknown node: u10l1n12"),
                warnings);
        final List<String> fnames = allFnames(signInAsZoe().getLayout());
        assertEquals("one is a favorite", 2, Collections.frequency(fnames, "phd-comics"));
        assertTrue(fnames.toString(), fnames.contains("calendar"));
    }

    private static List<String> warningsOf(Runnable work) {
        final ch.qos.logback.classic.Logger log =
                (ch.qos.logback.classic.Logger)
                        LoggerFactory.getLogger(RDBMDistributedLayoutStore.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        log.addAppender(appender);
        try {
            work.run();
        } finally {
            log.detachAppender(appender);
        }
        return appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.startsWith("The import"))
                .collect(Collectors.toList());
    }

    /**
     * Users change their layouts at random, and portlets that the layouts place are deleted. After
     * an export and import, a user must have lost the deleted portlets and nothing else, and every
     * change must be on the portlet that it was made to. The seeds are fixed, and a failure names
     * its seed and the steps.
     */
    @Test
    public void randomLayoutsKeepTheirChangesThroughExportAndImport() throws Exception {
        final PortletDefinitionRegistryLocator locator =
                new PortletDefinitionRegistryLocator(portletDefinitionRegistry);
        locator.afterPropertiesSet();
        try {
            importFragments();
            for (int i = 1; i <= SPARE_PORTLETS; i++) {
                portlets.put("spare-" + i, portlet("spare-" + i, 200 + i));
            }
            for (final String fname : portlets.keySet()) {
                parameter(fname, null);
            }
            final Map<String, IPortletDefinition> all = new LinkedHashMap<>(portlets);
            for (int seed = 0; seed < 40; seed++) {
                portlets.putAll(all);
                final List<String> steps = new ArrayList<>(List.of("seed " + seed));
                try {
                    randomRoundTrip(new Random(seed), steps);
                } catch (RuntimeException e) {
                    throw new AssertionError(steps.toString(), e);
                }
            }
        } finally {
            locator.destroy();
        }
    }

    private static final int SPARE_PORTLETS = 6;

    private void randomRoundTrip(Random random, List<String> steps) throws Exception {
        importFragment(fragmentWithSparePortlets(random));
        deleteLayout(ZOE);
        entities.clear();
        changeAtRandom(random, steps);
        // Of a portlet that she opened by its address
        entity("ctf.90", new PortletPreferenceImpl("feed", false, "outside the layout"));

        final List<String> deleted = new ArrayList<>(portlets.keySet());
        // The hidden folders have these
        deleted.removeAll(
                List.of("dynamic-respondr-skin", "fragment-admin-exit", "personalization-gallery"));
        Collections.shuffle(deleted, random);
        deleted.subList(random.nextInt(7), deleted.size()).clear();
        portlets.keySet().removeAll(deleted);
        steps.add("deleted from the portal: " + deleted);
        clearFragments();
        final List<String> before = columnsWithChanges();

        final org.dom4j.Element fixtureFragment = export("fixture-lo");
        final org.dom4j.Element welcomeFragment = export("welcome-lo");
        final org.dom4j.Element layout = export("fixture-zoe");
        assertFalse(
                "internal ids in the file: " + steps,
                layout.asXML().matches("(?s).*\"u[0-9]+l[0-9]+[ns].*"));
        assertFalse(steps.toString(), layout.asXML().contains("outside the layout"));
        entities.keySet().retainAll(List.of("ctf.90"));
        importFragment(fixtureFragment);
        importFragment(welcomeFragment);
        store.importLayout(layout);

        assertEquals(steps.toString(), before, columnsWithChanges());
        assertTrue(steps.toString(), entities.containsKey("ctf.90"));
    }

    /** The fixture fragment, with up to three more portlets at random places in each column */
    private static org.dom4j.Element fragmentWithSparePortlets(Random random) {
        final org.dom4j.Element fragment = fixtureWithTabToDelete();
        int id = 40;
        for (final String columnId : List.of("s8", "s11", "s15")) {
            final List<org.dom4j.Node> column = node(fragment, columnId).content();
            for (int i = random.nextInt(4); i > 0; i--) {
                final org.dom4j.Element portlet = node(fragment, "n16").createCopy();
                portlet.addAttribute("ID", "n" + id++);
                portlet.addAttribute("fname", "spare-" + (1 + random.nextInt(SPARE_PORTLETS)));
                column.add(random.nextInt(column.size() + 1), portlet);
            }
        }
        return fragment;
    }

    /** Zoe adds a tab, moves and removes portlets, and sets parameters and preferences. */
    private void changeAtRandom(Random random, List<String> steps) throws Exception {
        DistributedLayoutManager manager = zoesSession();
        final String tab = addTab(manager, "Mine");
        addOwnPortlet(manager, addTabColumn(manager, tab));
        addPortlet(manager, addTabColumn(manager, tab));
        for (int i = 3 + random.nextInt(8); i > 0; i--) {
            final List<Element> columns = visibleColumns(manager);
            final List<Element> shown = new ArrayList<>();
            columns.forEach(column -> shown.addAll(elementsIn(column)));
            final String portlet = shown.get(random.nextInt(shown.size())).getAttribute("ID");
            final String column = columns.get(random.nextInt(columns.size())).getAttribute("ID");
            switch (random.nextInt(6)) {
                case 0:
                    steps.add("remove " + portlet + " " + manager.deleteNode(portlet));
                    break;
                case 1:
                    steps.add("parameter " + portlet);
                    setParameter(manager, portlet, "value " + i);
                    manager = zoesSession();
                    break;
                case 2:
                    steps.add("preference " + portlet);
                    entity(portlet, new PortletPreferenceImpl("color", false, "color " + i));
                    break;
                default:
                    final boolean moved = manager.moveNode(portlet, column, null);
                    steps.add("move " + portlet + " to " + column + " " + moved);
            }
        }
        manager.saveUserLayout();
    }

    /** Zoe's columns, each with its portlets and her changes to them, without deleted portlets */
    private List<String> columnsWithChanges() throws Exception {
        final List<String> lines = new ArrayList<>();
        for (final Element column : visibleColumns(zoesSession())) {
            lines.add(((Element) column.getParentNode()).getAttribute("name"));
            for (final Element portlet : elementsIn(column)) {
                final String fname = portlet.getAttribute("fname");
                if (MissingPortletDefinition.FNAME.equals(fname)) {
                    continue;
                }
                final StringBuilder line = new StringBuilder("  " + fname);
                for (final Element parameter : elementsIn(portlet)) {
                    line.append(' ').append(parameter.getAttribute("value"));
                }
                final IPortletEntity entity = entities.get(portlet.getAttribute("ID"));
                if (entity != null) {
                    for (final IPortletPreference preference : entity.getPortletPreferences()) {
                        line.append(' ').append(Arrays.toString(preference.getValues()));
                    }
                }
                lines.add(line.toString());
            }
        }
        return lines;
    }

    private static List<Element> visibleColumns(DistributedLayoutManager manager) {
        final List<Element> columns = new ArrayList<>();
        final Document layout = manager.getUserLayoutDOM();
        for (final Element tab : elementsIn(layout.getElementById(manager.getRootFolderId()))) {
            if ("regular".equals(tab.getAttribute("type"))) {
                columns.addAll(elementsIn(tab));
            }
        }
        return columns;
    }

    private static List<String> allFnames(Document layout) {
        final List<String> fnames = new ArrayList<>();
        final NodeList channels = layout.getElementsByTagName("channel");
        for (int i = 0; i < channels.getLength(); i++) {
            fnames.add(((Element) channels.item(i)).getAttribute("fname"));
        }
        return fnames;
    }

    /**
     * A fragment owner's own layout: the owned fragment is named on the root, hidden folders are
     * kept, no other fragment is merged in, and a channel whose portlet was deleted is left out.
     */
    @Test
    public void fragmentOwnersOwnLayout() {
        importAll();
        portlets.remove("xkcd");

        final IPerson owner = person("fixture-lo", FIXTURE_LO);
        final DistributedUserLayout layout = layout(owner, profile(owner));
        final List<String> lines = outline(layout.getLayout());
        lines.addAll(
                preferences(
                        "structure", layout.getDistributedStructureStylesheetUserPreferences()));
        verify("dlm/fragment-owner-layout.txt", lines);
    }

    /**
     * Portlet preferences: the export adds a {@code preferences} element with an entry per
     * preference of each portlet entity it can place, named by pathref. The import gives the
     * entities on the layout those preferences and deletes the user's other entities.
     *
     * <p>The portlets on the user's own tabs keep theirs too (here snappy's "color"). The export
     * used to remove the {@code ID} attributes before it looked up each entity's node, so only
     * entities on fragment nodes were found, and the import then deleted the others.
     */
    @Test
    public void portletPreferencesThroughExportAndImport() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        entity("n12", new PortletPreferenceImpl("color", false, "red", "blue"));
        entity("u10l1n10", new PortletPreferenceImpl("size", false, "big"));
        entity("n99", new PortletPreferenceImpl("orphan", false, "x"));

        final org.dom4j.Element exported = store.exportLayout(zoe, profile(zoe));
        final List<String> lines = new ArrayList<>();
        String preferences = null;
        for (final String line : outline(dom(exported))) {
            if (line.matches("/\\d+ preferences")) {
                preferences = line.substring(0, line.indexOf(' '));
            }
            if (preferences != null && line.startsWith(preferences)) {
                lines.add(line);
            }
        }

        entities.clear();
        entity("n14", new PortletPreferenceImpl("stale", false, "old"));
        store.importLayout(exported);
        lines.add("-- entities after the import");
        lines.addAll(entityLines());
        final String all = String.join("\n", lines);
        assertTrue(all, all.contains("entry channel=\"snappy\""));
        assertTrue(all, all.contains("entity n12 color=[red, blue]"));
        assertTrue(all, all.contains("entity u10l1n10 size=[big]"));
        verify("dlm/portlet-preferences.txt", lines);
    }

    /**
     * A user stored preferences in a portlet opened by its address, which isn't in the layout. The
     * export has no place for them, so it leaves them out, and the import doesn't delete them.
     */
    @Test
    public void preferencesOfAPortletThatIsNotInTheLayoutStay() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        entity("n12", new PortletPreferenceImpl("color", false, "red"));
        entity("ctf.90", new PortletPreferenceImpl("feed", false, "news"));

        final org.dom4j.Element exported = store.exportLayout(zoe, profile(zoe));
        assertEquals(1, exported.selectNodes("preferences/entry").size());

        store.importLayout(exported);
        final List<String> after = entityLines();
        assertTrue(after.toString(), after.contains("entity ctf.90 feed=[news]"));
    }

    /** Ids for new nodes come from UP_USER.NEXT_STRUCT_ID, one counter for every kind */
    @Test
    public void newNodeIds() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        final int next =
                jdbc.queryForObject(
                        "SELECT NEXT_STRUCT_ID FROM UP_USER WHERE USER_ID = ?", Integer.class, ZOE);

        assertEquals("n" + (next + 1), store.generateNewChannelSubscribeId(zoe));
        assertEquals("s" + (next + 2), store.generateNewFolderId(zoe));
        assertEquals("d" + (next + 3), store.getNextStructDirectiveId(zoe));
    }

    /**
     * Structure attributes: a subscriber's value that equals the fragment's is removed from the
     * subscriber's stored preferences when the layout is read.
     */
    @Test
    public void subscriberPreferenceEqualToTheFragmentsIsRemovedOnRead() {
        importAll();
        final IPerson zoe = person("fixture-zoe", ZOE);
        final IUserProfile profile = profile(zoe);
        final String fragmentColumn = "u" + FIXTURE_LO + "l1s8";
        transaction.execute(
                status -> {
                    final IStylesheetUserPreferences preferences =
                            stylesheetUserPreferencesDao.getStylesheetUserPreferences(
                                    stylesheetDescriptorDao.getStylesheetDescriptorByName(
                                            STRUCTURE),
                                    zoe,
                                    profile);
                    preferences.setLayoutAttribute(fragmentColumn, "width", "70%");
                    preferences.setLayoutAttribute(fragmentColumn, "hidden", "x");
                    stylesheetUserPreferencesDao.storeStylesheetUserPreferences(preferences);
                    return null;
                });

        layout(zoe, profile);

        final List<String> stored = storedPreferences(ZOE);
        final String prefix = "UP_SS_USER_PREFS " + ZOE + " " + profile.getProfileId() + " ";
        assertFalse(
                stored.toString(),
                stored.contains(
                        prefix + STRUCTURE + " " + prefLine(fragmentColumn, "width", "70%")));
        assertTrue(
                stored.toString(),
                stored.contains(
                        prefix + STRUCTURE + " " + prefLine(fragmentColumn, "hidden", "x")));
    }

    // ---------------------------------------------------------------- moved out of a deleted
    // folder

    /** The Welcome tab, its column with Bookmarks, and its column with Calendar and the files */
    private static final String WELCOME_TAB = "u" + WELCOME_LO + "l1s7";

    private static final String WELCOME_FIRST = "u" + WELCOME_LO + "l1s8";
    private static final String WELCOME_SECOND = "u" + WELCOME_LO + "l1s12";
    private static final String CALENDAR = "u" + WELCOME_LO + "l1n13";
    private static final String FILES = "u" + WELCOME_LO + "l1n14";

    /** The fixture fragment's two tabs, with the columns and the portlet that the tests change */
    private static final String FIXTURE_TAB = "u" + FIXTURE_LO + "l1s7";

    private static final String FIXTURE_FIRST = "u" + FIXTURE_LO + "l1s8";
    private static final String FIXTURE_OTHER_TAB = "u" + FIXTURE_LO + "l1s14";
    private static final String FIXTURE_OTHER_COLUMN = "u" + FIXTURE_LO + "l1s15";
    private static final String XKCD = "u" + FIXTURE_LO + "l1n10";

    /**
     * A user moves a fragment's portlet to another column and then removes the portlet's original
     * column. The portlet stays where the user put it. It was lost at the next sign-in, and the
     * portlet that was still in the column goes with it.
     */
    @Test
    public void aMovedPortletStaysWhenItsOriginalColumnIsRemoved() throws Exception {
        importFragments();
        final DistributedLayoutManager manager = zoesSession();
        assertTrue(manager.moveNode(CALENDAR, WELCOME_FIRST, null));
        assertTrue(manager.deleteNode(WELCOME_SECOND));
        manager.saveUserLayout();

        final String expected = WELCOME_FIRST + " bookmarks calendar";
        assertEquals(List.of(expected), columnsOf(zoesSession(), WELCOME_TAB));
        final List<String> stored = rows(ZOE);
        assertEquals(List.of(expected), columnsOf(zoesSession(), WELCOME_TAB));
        assertEquals("a sign-in changes nothing", stored, rows(ZOE));
    }

    /** Each step in a session of its own, and both portlets in the order the user gave them */
    @Test
    public void twoMovedPortletsStayInTheirOrder() throws Exception {
        importFragments();
        change(m -> m.moveNode(FILES, WELCOME_FIRST, null));
        change(m -> m.moveNode(CALENDAR, WELCOME_FIRST, null));
        change(m -> m.deleteNode(WELCOME_SECOND));

        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks esup-filemanager-demo calendar"),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    /** The whole tab goes, and the portlet is on a tab of the user's own */
    @Test
    public void aPortletMovedToTheUsersOwnTabStaysWhenItsTabIsRemoved() throws Exception {
        importFragments();
        importFragment(fixtureWithTabToDelete());
        final DistributedLayoutManager manager = zoesSession();
        final String tab = addTab(manager, "Mine");
        final String column = addTabColumn(manager, tab);
        assertTrue(manager.moveNode(XKCD, column, null));
        assertTrue(manager.deleteNode(FIXTURE_TAB));
        manager.saveUserLayout();

        final DistributedLayoutManager next = zoesSession();
        assertEquals(List.of(column + " xkcd"), columnsOf(next, tab));
        assertNull(next.getUserLayoutDOM().getElementById(FIXTURE_TAB));
        assertFalse(fnamesIn(next).contains("fixture-rich-content"));
    }

    /** A column moved to another tab stays with its portlets when its original tab goes */
    @Test
    public void aMovedColumnStaysWhenItsOriginalTabIsRemoved() throws Exception {
        importFragments();
        importFragment(fixtureWithTabToDelete());
        change(m -> m.moveNode(FIXTURE_FIRST, FIXTURE_OTHER_TAB, null));
        change(m -> m.moveNode(XKCD, FIXTURE_OTHER_COLUMN, null));
        change(m -> m.deleteNode(FIXTURE_TAB));

        assertEquals(
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon xkcd",
                        FIXTURE_FIRST + " fixture-rich-content"),
                columnsOf(zoesSession(), FIXTURE_OTHER_TAB));

        // The owner locks the portlet: it returns to its column, which the user kept
        final org.dom4j.Element locked = fixtureWithTabToDelete();
        setPermission(locked, XKCD, "moveAllowed", "false");
        importFragment(locked);
        assertEquals(
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon",
                        FIXTURE_FIRST + " fixture-rich-content xkcd"),
                columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
    }

    /**
     * The user puts portlets into a column, a new one and another fragment's, moves the column to
     * another tab, and then removes the old tab. The portlets were lost at the next sign-in.
     */
    @Test
    public void portletsPutIntoAColumnBeforeItsMoveStayWhenItsOriginalTabIsRemoved()
            throws Exception {
        importFragments();
        importFragment(fixtureWithTabToDelete());
        change(m -> m.moveNode(FILES, FIXTURE_FIRST, null));
        change(m -> addOwnPortlet(m, FIXTURE_FIRST) != null);
        change(m -> m.moveNode(FIXTURE_FIRST, FIXTURE_OTHER_TAB, null));
        change(m -> m.deleteNode(FIXTURE_TAB));

        final List<String> expected =
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon",
                        FIXTURE_FIRST + " fixture-rich-content xkcd esup-filemanager-demo snappy");
        assertEquals(expected, columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
        assertEquals(expected, columnsOf(zoesSession(), FIXTURE_OTHER_TAB));

        // What goes with the column later doesn't come back
        change(m -> m.deleteNode(FIXTURE_FIRST));
        assertEquals(expected.subList(0, 1), columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
        assertFalse(fnamesIn(zoesSession()).contains("esup-filemanager-demo"));
        assertFalse(fnamesIn(zoesSession()).contains("snappy"));
    }

    /** The same with a tab of the user's own as the old tab */
    @Test
    public void portletsPutIntoAColumnStayWhenTheUsersOwnTabIsRemoved() throws Exception {
        importFragments();
        final DistributedLayoutManager manager = zoesSession();
        final String tab = addTab(manager, "Mine");
        assertTrue(manager.moveNode(FIXTURE_FIRST, tab, null));
        addOwnPortlet(manager, FIXTURE_FIRST);
        assertTrue(manager.moveNode(FIXTURE_FIRST, FIXTURE_OTHER_TAB, null));
        assertTrue(manager.deleteNode(tab));
        manager.saveUserLayout();

        assertEquals(
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon",
                        FIXTURE_FIRST + " fixture-rich-content xkcd snappy"),
                columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
    }

    /**
     * A layout from before the portlets went along with the column's move: it has them under the
     * old tab.
     */
    @Test
    public void portletsStoredUnderTheRemovedOldTabStay() throws Exception {
        importFragments();
        importFragment(fixtureWithTabToDelete());
        final DistributedLayoutManager manager = zoesSession();
        addOwnPortlet(manager, FIXTURE_FIRST);
        assertTrue(manager.moveNode(FIXTURE_FIRST, FIXTURE_OTHER_TAB, null));
        final Document plf = (Document) manager.owner.getAttribute(Constants.PLF);
        plf.getElementById(FIXTURE_TAB).appendChild(plf.getElementById(FIXTURE_FIRST));
        assertTrue(manager.deleteNode(FIXTURE_TAB));
        manager.saveUserLayout();

        final List<String> expected =
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon",
                        FIXTURE_FIRST + " fixture-rich-content xkcd snappy");
        assertEquals(expected, columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
        assertEquals(expected, columnsOf(zoesSession(), FIXTURE_OTHER_TAB));
    }

    /**
     * The user's portlet is in a fragment's column. The owner moves the column to another tab and
     * removes the old one. An export after that had the old tab, which nothing leads to anymore,
     * and the import gave the user an empty tab for it.
     */
    @Test
    public void aPortletInAColumnThatTheOwnerMovedStaysThroughExportAndImport() throws Exception {
        importFragments();
        change(m -> addOwnPortlet(m, FIXTURE_FIRST) != null);
        final org.dom4j.Element layout = fixtureWithTabToDelete();
        final org.dom4j.Element column = fragmentNode(layout, FIXTURE_FIRST);
        fragmentNode(layout, FIXTURE_TAB).detach();
        fragmentNode(layout, FIXTURE_OTHER_TAB).add(column.detach());
        importFragment(layout);

        final List<String> expected =
                List.of(
                        FIXTURE_OTHER_COLUMN + " daily-business-cartoon",
                        FIXTURE_FIRST + " fixture-rich-content xkcd snappy");
        final DistributedLayoutManager manager = zoesSession();
        final List<String> tabs = tabNames(manager.getUserLayoutDOM());
        assertEquals(expected, columnsOf(manager, FIXTURE_OTHER_TAB));

        final IPerson zoe = person("fixture-zoe", ZOE);
        store.importLayout(store.exportLayout(zoe, profile(zoe)));
        final DistributedLayoutManager next = zoesSession();
        assertEquals(expected, columnsOf(next, FIXTURE_OTHER_TAB));
        assertEquals(tabs, tabNames(next.getUserLayoutDOM()));
    }

    /**
     * The user moves a portlet from Welcome into a column of another fragment, moves the column to
     * another tab and removes its old tab. When the column can't be on that tab anymore, it goes,
     * and the portlet is back in Welcome at once. It was missing until the second sign-in.
     */
    @Test
    public void aPortletIsBackAtOnceWhenTheOwnerLocksTheColumnItWasMovedTo() throws Exception {
        moveFilesWithAColumn();
        final org.dom4j.Element locked = fixtureWithTabToDelete();
        setPermission(locked, FIXTURE_FIRST, "moveAllowed", "false");
        importFragment(locked);
        assertFilesAreInWelcome();
    }

    @Test
    public void aPortletIsBackAtOnceWhenTheOwnerRemovesTheTabItWasMovedTo() throws Exception {
        moveFilesWithAColumn();
        final org.dom4j.Element layout = fixtureWithTabToDelete();
        fragmentNode(layout, FIXTURE_OTHER_TAB).detach();
        importFragment(layout);
        assertFilesAreInWelcome();
    }

    private void moveFilesWithAColumn() throws Exception {
        importFragments();
        importFragment(fixtureWithTabToDelete());
        change(m -> m.moveNode(FILES, FIXTURE_FIRST, null));
        change(m -> m.moveNode(FIXTURE_FIRST, FIXTURE_OTHER_TAB, null));
        change(m -> m.deleteNode(FIXTURE_TAB));
    }

    private void assertFilesAreInWelcome() throws Exception {
        final List<String> expected =
                List.of(
                        WELCOME_FIRST + " bookmarks",
                        WELCOME_SECOND + " calendar esup-filemanager-demo");
        for (int signIn = 0; signIn < 2; signIn++) {
            final DistributedLayoutManager manager = zoesSession();
            assertEquals(expected, columnsOf(manager, WELCOME_TAB));
            assertNull(manager.getUserLayoutDOM().getElementById(FIXTURE_FIRST));
        }
    }

    /** Moved back before the column went: the portlet goes with its column */
    @Test
    public void aPortletMovedBackGoesWithItsColumn() throws Exception {
        importFragments();
        change(m -> m.moveNode(CALENDAR, WELCOME_FIRST, null));
        change(m -> m.moveNode(CALENDAR, WELCOME_SECOND, null));
        change(m -> m.deleteNode(WELCOME_SECOND));

        assertWelcomeHasOnlyBookmarks();
    }

    /** What the user deletes stays deleted, before or after its original column goes */
    @Test
    public void aMovedPortletThatTheUserDeletedStaysDeleted() throws Exception {
        importFragments();
        change(m -> m.moveNode(CALENDAR, WELCOME_FIRST, null));
        change(m -> m.moveNode(FILES, WELCOME_FIRST, null));
        change(m -> m.deleteNode(CALENDAR));
        change(m -> m.deleteNode(WELCOME_SECOND));
        change(m -> m.deleteNode(FILES));

        assertWelcomeHasOnlyBookmarks();
    }

    /** All in one session, with one save */
    @Test
    public void aMovedPortletDeletedInTheSameSessionStaysDeleted() throws Exception {
        importFragments();
        final DistributedLayoutManager manager = zoesSession();
        assertTrue(manager.moveNode(CALENDAR, WELCOME_FIRST, null));
        assertTrue(manager.moveNode(FILES, WELCOME_FIRST, null));
        assertTrue(manager.deleteNode(CALENDAR));
        assertTrue(manager.deleteNode(WELCOME_SECOND));
        assertTrue(manager.deleteNode(FILES));
        manager.saveUserLayout();

        assertWelcomeHasOnlyBookmarks();
    }

    /** The column that the portlet was moved to goes too, a fragment's or the user's own */
    @Test
    public void aMovedPortletGoesWithTheColumnItWasMovedTo() throws Exception {
        importFragments();
        change(m -> m.moveNode(XKCD, FIXTURE_OTHER_COLUMN, null));
        change(m -> m.deleteNode(FIXTURE_FIRST));
        assertTrue(fnamesIn(zoesSession()).contains("xkcd"));
        change(m -> m.deleteNode(FIXTURE_OTHER_COLUMN));
        assertFalse(fnamesIn(zoesSession()).contains("xkcd"));

        final DistributedLayoutManager manager = zoesSession();
        final String column = addTabColumn(manager, addTab(manager, "Mine"));
        assertTrue(manager.moveNode(CALENDAR, column, null));
        assertTrue(manager.deleteNode(WELCOME_SECOND));
        manager.saveUserLayout();
        assertTrue(fnamesIn(zoesSession()).contains("calendar"));
        change(m -> m.deleteNode(column));
        assertWelcomeHasOnlyBookmarks();
    }

    /** The fragment's owner removes the portlet: it goes for the user too */
    @Test
    public void aMovedPortletGoesWhenTheOwnerRemovesIt() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();

        importWithout("welcome-lo.fragment-layout.xml", CALENDAR);

        assertWelcomeHasOnlyBookmarks();
    }

    /** The fragment's owner removes the original column, with the portlet in it */
    @Test
    public void aMovedPortletGoesWhenTheOwnerRemovesItsColumn() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();

        importWithout("welcome-lo.fragment-layout.xml", WELCOME_SECOND);

        assertWelcomeHasOnlyBookmarks();
    }

    /**
     * The fragment's owner locks the portlet's place. A locked portlet returns to its original
     * column, and the user removed that column.
     */
    @Test
    public void aMovedPortletGoesWhenTheOwnerLocksItsPlace() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();

        importLocked("welcome-lo.fragment-layout.xml", CALENDAR, "moveAllowed");

        assertWelcomeHasOnlyBookmarks();
    }

    /**
     * The fragment's owner forbids users to delete the column. It shows again, without the moved
     * portlet and without the one that the user deleted with the column.
     */
    @Test
    public void aMovedPortletStaysWhenTheOwnerLocksItsRemovedColumn() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();

        importLocked("welcome-lo.fragment-layout.xml", WELCOME_SECOND, "deleteAllowed");

        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar", WELCOME_SECOND),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    /**
     * A portlet of a fragment that was removed from the portal goes with it. The next sign-in
     * forgets the move and the deletion, so a fragment that is new again is as its owner made it.
     */
    @Test
    public void aMovedPortletGoesWithItsFragment() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();

        final FragmentDefinition welcome = fragments.remove("Welcome");
        assertFalse(fnamesIn(zoesSession()).contains("calendar"));

        fragments.put("Welcome", welcome);
        assertEquals(
                List.of(
                        WELCOME_FIRST + " bookmarks",
                        WELCOME_SECOND + " calendar esup-filemanager-demo"),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    /** The export names the moved portlet and the deleted column, and the import keeps both */
    @Test
    public void aMovedPortletStaysThroughExportAndImport() throws Exception {
        importFragments();
        moveCalendarAndRemoveItsColumn();
        final IPerson zoe = person("fixture-zoe", ZOE);

        final org.dom4j.Element exported = store.exportLayout(zoe, profile(zoe));
        final DistributedLayoutManager manager = zoesSession();
        assertTrue(manager.deleteNode(CALENDAR));
        manager.saveUserLayout();
        assertWelcomeHasOnlyBookmarks();
        store.importLayout(exported);

        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar"),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    /** The fragments, and no layout of zoe's own */
    private void importFragments() {
        importFixture("system.layout.xml");
        importFixture("welcome-lo.fragment-layout.xml");
        importFixture("_favorite-lo.fragment-layout.xml");
        importFixture("fixture-lo.fragment-layout.xml");
    }

    private void moveCalendarAndRemoveItsColumn() throws Exception {
        change(m -> m.moveNode(CALENDAR, WELCOME_FIRST, null));
        change(m -> m.deleteNode(WELCOME_SECOND));
        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar"),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    private void assertWelcomeHasOnlyBookmarks() throws Exception {
        for (int i = 0; i < 2; i++) {
            final DistributedLayoutManager manager = zoesSession();
            assertEquals(List.of(WELCOME_FIRST + " bookmarks"), columnsOf(manager, WELCOME_TAB));
            assertFalse(fnamesIn(manager).contains("calendar"));
            assertFalse(fnamesIn(manager).contains("esup-filemanager-demo"));
        }
    }

    private DistributedLayoutManager zoesSession() throws Exception {
        return signIn(profile(person("fixture-zoe", ZOE)));
    }

    /** One change in a session of its own, saved */
    private void change(Predicate<DistributedLayoutManager> change) throws Exception {
        final DistributedLayoutManager manager = zoesSession();
        assertTrue(change.test(manager));
        manager.saveUserLayout();
    }

    /** The fragment's owner removes a node from the fragment */
    private void importWithout(String fixture, String nodeId) {
        final org.dom4j.Element layout = read(fixture(fixture));
        fragmentNode(layout, nodeId).detach();
        importFragment(layout);
    }

    /** The fragment's owner sets one of a node's permissions to false */
    private void importLocked(String fixture, String nodeId, String permission) {
        final org.dom4j.Element layout = read(fixture(fixture));
        setPermission(layout, nodeId, permission, "false");
        importFragment(layout);
    }

    /** The fixture fragment, with a first tab that the users may remove */
    private static org.dom4j.Element fixtureWithTabToDelete() {
        final org.dom4j.Element layout = read(fixture("fixture-lo.fragment-layout.xml"));
        setPermission(layout, FIXTURE_TAB, "deleteAllowed", "true");
        return layout;
    }

    private static void setPermission(
            org.dom4j.Element layout, String nodeId, String permission, String value) {
        fragmentNode(layout, nodeId)
                .addAttribute(org.dom4j.QName.get(permission, "dlm", Constants.NS_URI), value);
    }

    private void importFragment(org.dom4j.Element layout) {
        store.importLayout(layout);
        clearFragments();
    }

    /** The node in the fragment's file, by its id in the users' layouts */
    private static org.dom4j.Element fragmentNode(org.dom4j.Element layout, String nodeId) {
        final String id = nodeId.substring(nodeId.indexOf("l1") + 2);
        return (org.dom4j.Element) layout.selectSingleNode("//*[@ID='" + id + "']");
    }

    /** Each column of the tab, as its id and its portlets' fnames */
    private static List<String> columnsOf(DistributedLayoutManager manager, String tabId) {
        final List<String> columns = new ArrayList<>();
        final Document layout = manager.getUserLayoutDOM();
        for (final Element column : elementsIn(layout.getElementById(tabId))) {
            final StringBuilder line = new StringBuilder(column.getAttribute("ID"));
            for (final Element portlet : elementsIn(column)) {
                line.append(' ').append(portlet.getAttribute("fname"));
            }
            columns.add(line.toString());
        }
        return columns;
    }

    private static List<Element> elementsIn(Element parent) {
        final List<Element> elements = new ArrayList<>();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element) {
                elements.add((Element) child);
            }
        }
        return elements;
    }

    /** The fnames of all portlets in the layout */
    private static List<String> fnamesIn(DistributedLayoutManager manager) {
        final List<String> fnames = new ArrayList<>();
        final NodeList portlets = manager.getUserLayoutDOM().getElementsByTagName("channel");
        for (int i = 0; i < portlets.getLength(); i++) {
            fnames.add(((Element) portlets.item(i)).getAttribute("fname"));
        }
        return fnames;
    }

    /** Adds snappy at the end of the column, and returns its id */
    private String addOwnPortlet(DistributedLayoutManager manager, String columnId) {
        final UserLayoutChannelDescription portlet = new UserLayoutChannelDescription();
        portlet.setId("tbd");
        portlet.setName("snappy");
        portlet.setTitle("snappy");
        portlet.setFunctionalName("snappy");
        portlet.setChannelPublishId(portlets.get("snappy").getPortletDefinitionId().getStringId());
        portlet.setChannelTypeId("1");
        return manager.addNode(portlet, columnId, null).getId();
    }

    private static String addTabColumn(DistributedLayoutManager manager, String tabId) {
        final UserLayoutFolderDescription column = new UserLayoutFolderDescription();
        column.setName("Column");
        column.setId("tbd");
        column.setFolderType(IUserLayoutFolderDescription.REGULAR_TYPE);
        column.setHidden(false);
        column.setUnremovable(false);
        column.setImmutable(false);
        return manager.addNode(column, tabId, null).getId();
    }

    // ---------------------------------------------------------------- two sessions of one user

    /**
     * One user signed in twice: each session adds a tab and saves. Each session saves its own copy
     * of the user's layout, so the later save replaces the earlier session's tab, as in 5.17. A new
     * sign-in sees only the later session's tab.
     */
    @Test
    public void laterSaveFromAnotherSessionReplacesTheEarlierSessionsEdit() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final DistributedLayoutManager second = signIn(profile);

        addTab(first, "From the first");
        first.saveUserLayout();
        addTab(second, "From the second");
        second.saveUserLayout();

        final List<String> stored = rows(ZOE);
        assertFalse(stored.toString(), stored.toString().contains("name=From the first "));
        assertTrue(stored.toString(), stored.toString().contains("name=From the second "));
        final List<String> tabs = tabNames(signIn(profile).getUserLayoutDOM());
        assertFalse(tabs.toString(), tabs.contains("From the first"));
        assertTrue(tabs.toString(), tabs.contains("From the second"));
    }

    /**
     * The first page after a new tab takes the tab's position out of the stored layout. Another tab
     * is saved while that page loads: after it read the layout, and before it has the lock for its
     * own save. The page must not save the layout without that tab. Nor may the next change in the
     * page's session, which starts from what the page read.
     */
    @Test
    public void aPageThatLoadsDuringAChangeKeepsTheChange() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        addTab(manager, "First");
        manager.saveUserLayout();
        addTab(manager, "Second");

        final RDBMDistributedLayoutStore target = AopTestUtils.getTargetObject(store);
        final BeforeTheLock before = new BeforeTheLock(dataSource, manager::saveUserLayout);
        ReflectionTestUtils.setField(target, "jdbcOperations", before);
        final DistributedLayoutManager page;
        try {
            page = signIn(profile);
        } finally {
            target.setDataSource(dataSource);
        }
        assertTrue("the page wanted to save", before.done);
        assertStoredAndLoaded(profile, page, "First", "Second");

        addTab(page, "Third");
        page.saveUserLayout();
        assertStoredAndLoaded(profile, page, "First", "Second", "Third");
    }

    private void assertStoredAndLoaded(
            IUserProfile profile, DistributedLayoutManager manager, String... tabs)
            throws Exception {
        final List<String> expected = List.of(tabs);
        final List<String> loaded = tabNames(manager.getUserLayoutDOM());
        assertTrue(loaded.toString(), loaded.containsAll(expected));
        final List<String> stored = tabNames(signIn(profile).getUserLayoutDOM());
        assertTrue(stored.toString(), stored.containsAll(expected));
    }

    /**
     * Runs a save when the store asks for the lock on the user's profiles, the first time. With a
     * save in another thread, the store would wait there until that one is committed.
     */
    private static final class BeforeTheLock extends JdbcTemplate {
        private final Runnable save;
        private boolean done;

        BeforeTheLock(DataSource dataSource, Runnable save) {
            super(dataSource);
            this.save = save;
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
                save.run();
            }
            try {
                return method.invoke(connection, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    /**
     * The marketplace asks the store for the layout, with the person of the session. In the middle
     * of a change, the person's own layout is ahead of the stored one. That is no change of another
     * request, so the person has to keep it.
     */
    @Test
    public void aReadOfTheStoreDuringAChangeOfTheSessionKeepsTheChange() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        try (IUserLayoutManager.KeptLayout kept = manager.keepLayout()) {
            addTab(manager, "First");
            layout(manager.owner, profile);
            manager.saveUserLayout();
        }
        assertStoredAndLoaded(profile, manager, "First");
    }

    /** Without a change in between, the page saves what its merge took out. */
    @Test
    public void aPageSavesWhatItsMergeTookOut() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        addTab(manager, "First");
        manager.saveUserLayout();
        final List<String> saved = rows(ZOE);

        layout(person("fixture-zoe", ZOE), profile);

        final List<String> cleaned = rows(ZOE);
        assertTrue(cleaned.toString(), cleaned.toString().contains("name=First "));
        assertTrue(saved.size() + " " + cleaned.size(), cleaned.size() < saved.size());
    }

    /**
     * The earlier session then renames its tab, which the stored layout no longer has. The layout
     * action answers 400 and leaves the layout as it is; it answered 500 with a stack trace.
     */
    @Test
    public void renameOfATabAnotherSessionsSaveRemovedAnswers400() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final DistributedLayoutManager second = signIn(profile);
        final String tabId = addTab(first, "From the first");
        first.saveUserLayout();
        addTab(second, "From the second");
        second.saveUserLayout();
        // A third sign-in evicts the user's cached layout, and the first session reads it again
        signIn(profile);
        final List<String> stored = rows(ZOE);

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("tabId", tabId);
        request.setParameter("tabName", "Renamed");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final ModelAndView answer = servlet(request, first).renameTab(request, response);

        assertEquals(400, response.getStatus());
        assertEquals(
                Collections.singletonMap("error", "Unable to locate node with id: " + tabId),
                answer.getModel());
        assertEquals("rows after the rename", stored, rows(ZOE));
    }

    /**
     * changeColumns deletes its columns one after the other. When the second one is gone, the
     * action answers 400, and the first must not stay deleted in the session: the next action's
     * save would write that.
     */
    @Test
    public void changeColumnsThatFailsPartWayLeavesTheLayoutAsItWas() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        final String tabId = addTab(manager, "Columns");
        final String keep = addColumn(manager, tabId);
        final String deleted = addColumn(manager, tabId);
        manager.saveUserLayout();
        // A save after a load leaves out the positions that the layout has anyway
        manager.loadUserLayout(true);
        manager.saveUserLayout();
        final List<String> stored = rows(ZOE);

        assertEquals(
                400,
                changeColumns(
                        manager,
                        tabId,
                        new String[] {"100"},
                        new String[] {deleted, "s9999"},
                        keep));
        assertEquals(
                "the session's columns",
                Arrays.asList(keep, deleted),
                Collections.list(manager.getChildIds(tabId)));
        manager.saveUserLayout();
        assertEquals("rows after the next save", stored, rows(ZOE));
    }

    /** The gallery sends only the widths. The last column goes, and its portlets stay in order. */
    @Test
    public void fewerWidthsRemoveTheLastColumnsAndKeepTheirPortlets() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        final String tabId = addTab(manager, "Columns");
        final String first = addColumn(manager, tabId);
        final String second = addColumn(manager, tabId);
        final String third = addColumn(manager, tabId);
        final String inFirst = addPortlet(manager, first);
        final String inSecond = addPortlet(manager, second);
        final String inThird = addPortlet(manager, third);
        final String alsoInThird = addPortlet(manager, third);
        manager.saveUserLayout();

        assertEquals(200, changeColumns(manager, tabId, "50", "50"));

        DistributedLayoutManager stored = signIn(profile);
        assertEquals(Arrays.asList(first, second), children(stored, tabId));
        assertEquals(Collections.singletonList(inFirst), children(stored, first));
        assertEquals(Arrays.asList(inSecond, inThird, alsoInThird), children(stored, second));

        assertEquals(200, changeColumns(manager, tabId, "100"));

        stored = signIn(profile);
        assertEquals(Collections.singletonList(first), children(stored, tabId));
        assertEquals(
                Arrays.asList(inFirst, inSecond, inThird, alsoInThird), children(stored, first));
    }

    @Test
    public void threeColumnsToOneKeepTheOrderOfTheirPortlets() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager manager = signIn(profile);
        final String tabId = addTab(manager, "Columns");
        final List<String> portlets = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            portlets.add(addPortlet(manager, addColumn(manager, tabId)));
        }
        manager.saveUserLayout();

        assertEquals(200, changeColumns(manager, tabId, "100"));

        final DistributedLayoutManager stored = signIn(profile);
        final List<String> columns = children(stored, tabId);
        assertEquals(1, columns.size());
        assertEquals(portlets, children(stored, columns.get(0)));
    }

    /**
     * On the fragment's first tab, Word of the Day may not leave the second column. The first
     * column goes in its place. Its portlets come from the fragment too, and keep their ids.
     */
    @Test
    public void aColumnWithAPortletThatMayNotMoveStays() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        final String tabId = fragmentTab(manager);
        final List<String> columns = children(manager, tabId);
        assertEquals(
                Arrays.asList("fixture-rich-content", "xkcd"), fnames(manager, columns.get(0)));
        final List<String> expected = new ArrayList<>(children(manager, columns.get(1)));
        expected.addAll(children(manager, columns.get(0)));

        assertEquals(200, changeColumns(manager, tabId, "100"));

        final DistributedLayoutManager stored = signIn(person("newbie", NEWBIE), profile);
        assertEquals(columns.subList(1, 2), children(stored, tabId));
        assertEquals(
                Arrays.asList("phd-comics", "word-of-the-day", "fixture-rich-content", "xkcd"),
                fnames(stored, columns.get(1)));
        assertEquals(expected, children(stored, columns.get(1)));
    }

    /** With a request that names the locked column, nothing changes. */
    @Test
    public void aNamedColumnWithAPortletThatMayNotMoveIsRefused() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        final String tabId = fragmentTab(manager);
        final List<String> columns = children(manager, tabId);
        final List<String> locked = children(manager, columns.get(1));

        assertEquals(
                403,
                changeColumns(
                        manager,
                        tabId,
                        new String[] {"100"},
                        new String[] {columns.get(1)},
                        columns.get(0)));

        assertEquals(columns, children(manager, tabId));
        assertEquals(locked, children(manager, columns.get(1)));
        manager.saveUserLayout();
        assertEquals(locked, children(signIn(person("newbie", NEWBIE), profile), columns.get(1)));
    }

    /** The first column takes no portlets, so the second one stays and takes them. */
    @Test
    public void aColumnThatTakesNoPortletsGoesBeforeTheOneThatDoes() throws Exception {
        importAll();
        final org.dom4j.Element fragment = fragmentWithoutMoveLock();
        node(fragment, "s8")
                .addAttribute(
                        org.dom4j.QName.get("addChildAllowed", "dlm", Constants.NS_URI), "false");
        store.importLayout(fragment);
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        final String tabId = fragmentTab(manager);
        final String second = children(manager, tabId).get(1);
        addPortlet(manager, addColumn(manager, tabId));

        assertEquals(200, changeColumns(manager, tabId, "100"));

        final DistributedLayoutManager stored = signIn(person("newbie", NEWBIE), profile);
        assertEquals(Collections.singletonList(second), children(stored, tabId));
        assertEquals(
                Arrays.asList(
                        "phd-comics",
                        "word-of-the-day",
                        "fixture-rich-content",
                        "xkcd",
                        "bookmarks"),
                fnames(stored, second));
    }

    /** A folder that the fragment has in the column moves with its portlets. */
    @Test
    public void aFragmentsFolderInARemovedColumnMovesWithItsPortlets() throws Exception {
        importAll();
        final org.dom4j.Element fragment = fragmentWithoutMoveLock();
        final org.dom4j.Element nested =
                node(fragment, "s11")
                        .addElement("folder")
                        .addAttribute("ID", "s20")
                        .addAttribute("name", "Nested")
                        .addAttribute("type", "regular")
                        .addAttribute("hidden", "false")
                        .addAttribute("immutable", "false")
                        .addAttribute("unremovable", "false");
        nested.addElement("channel")
                .addAttribute("ID", "n21")
                .addAttribute("fname", "snappy")
                .addAttribute("hidden", "false")
                .addAttribute("immutable", "false")
                .addAttribute("unremovable", "false");
        store.importLayout(fragment);
        final IUserProfile profile = profile(person("newbie", NEWBIE));
        final DistributedLayoutManager manager = signIn(person("newbie", NEWBIE), profile);
        final String tabId = fragmentTab(manager);
        final List<String> columns = children(manager, tabId);
        final List<String> expected = new ArrayList<>(children(manager, columns.get(0)));
        expected.addAll(children(manager, columns.get(1)));
        final String folder = expected.get(4);

        assertEquals(200, changeColumns(manager, tabId, "100"));

        for (int i = 0; i < 2; i++) {
            final DistributedLayoutManager stored = signIn(person("newbie", NEWBIE), profile);
            assertEquals(columns.subList(0, 1), children(stored, tabId));
            assertEquals(expected, children(stored, columns.get(0)));
            assertEquals(Collections.singletonList("snappy"), fnames(stored, folder));
        }
    }

    /**
     * Three columns to one on the Welcome tab: the fragment's portlets keep their ids, which the
     * user's preferences and window states are stored under. The second sign-in changes nothing.
     */
    @Test
    public void aFragmentsPortletsKeepTheirIdsWhenColumnsGo() throws Exception {
        importFragments();
        final DistributedLayoutManager manager = zoesSession();
        final String own = addPortlet(manager, addColumn(manager, WELCOME_TAB));
        final List<String> expected = new ArrayList<>(children(manager, WELCOME_FIRST));
        expected.addAll(Arrays.asList(CALENDAR, FILES, own));

        assertEquals(200, changeColumns(manager, WELCOME_TAB, "100"));

        List<String> stored = null;
        for (int i = 0; i < 2; i++) {
            final DistributedLayoutManager next = zoesSession();
            assertEquals(Collections.singletonList(WELCOME_FIRST), children(next, WELCOME_TAB));
            assertEquals(expected, children(next, WELCOME_FIRST));
            if (stored != null) {
                assertEquals(stored, rows(ZOE));
            }
            stored = rows(ZOE);
        }
    }

    /** What the fragment's owner does later still reaches the portlets. */
    @Test
    public void theOwnerCanRemoveOrLockAPortletAfterItsColumnWent() throws Exception {
        importFragments();
        assertEquals(200, changeColumns(zoesSession(), WELCOME_TAB, "100"));
        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar esup-filemanager-demo"),
                columnsOf(zoesSession(), WELCOME_TAB));

        importWithout("welcome-lo.fragment-layout.xml", CALENDAR);
        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks esup-filemanager-demo"),
                columnsOf(zoesSession(), WELCOME_TAB));

        importLocked("welcome-lo.fragment-layout.xml", FILES, "moveAllowed");
        assertFalse(fnamesIn(zoesSession()).contains("esup-filemanager-demo"));
    }

    /** A portlet that the user may not see doesn't keep its column, and goes with it. */
    @Test
    public void aPortletThatTheUserMayNotSeeGoesWithItsColumn() throws Exception {
        importFragments();
        final String files =
                portlets.get("esup-filemanager-demo").getPortletDefinitionId().getStringId();
        forbidden.add(files);
        assertEquals(200, changeColumns(zoesSession(), WELCOME_TAB, "100"));
        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar"),
                columnsOf(zoesSession(), WELCOME_TAB));

        forbidden.clear();

        assertEquals(
                List.of(WELCOME_FIRST + " bookmarks calendar"),
                columnsOf(zoesSession(), WELCOME_TAB));
    }

    /** The fragment's portlets had moved and their column was deleted when the action failed. */
    @Test
    public void aFailureAfterAFragmentsPortletsMovedTakesTheMovesBack() throws Exception {
        importFragments();
        final DistributedLayoutManager manager = zoesSession();
        manager.saveUserLayout();
        final List<String> before = columnsOf(manager, WELCOME_TAB);
        final List<String> stored = layoutRows();

        assertEquals(
                400,
                changeColumns(
                        manager,
                        WELCOME_TAB,
                        new String[] {"100"},
                        new String[] {WELCOME_SECOND, "s9999"},
                        WELCOME_FIRST));

        assertEquals(before, columnsOf(manager, WELCOME_TAB));
        manager.saveUserLayout();
        assertEquals("rows after the next save", stored, layoutRows());
        assertEquals(before, columnsOf(zoesSession(), WELCOME_TAB));
    }

    /** Without the counters for node ids and saves, which a failed action uses up too */
    private List<String> layoutRows() {
        return rows(ZOE).stream()
                .filter(row -> row.startsWith("UP_LAYOUT_"))
                .collect(Collectors.toList());
    }

    /** The fixture fragment, with a Word of the Day that may leave its column */
    private static org.dom4j.Element fragmentWithoutMoveLock() {
        final org.dom4j.Element fragment = read(fixture("fixture-lo.fragment-layout.xml"));
        final org.dom4j.Element portlet = node(fragment, "n13");
        portlet.remove(portlet.attribute("moveAllowed"));
        return fragment;
    }

    private static org.dom4j.Element node(org.dom4j.Element layout, String id) {
        return (org.dom4j.Element) layout.selectSingleNode("//*[@ID='" + id + "']");
    }

    /** The id of the fixture fragment's first tab in the user's layout. */
    private static String fragmentTab(DistributedLayoutManager manager) {
        return children(manager, manager.getRootFolderId()).stream()
                .filter(id -> manager.getNode(id).getName().startsWith("\u00dcn\u00efc\u00f8d"))
                .findFirst()
                .orElseThrow(AssertionError::new);
    }

    private static List<String> children(DistributedLayoutManager manager, String nodeId) {
        return Collections.list(manager.getChildIds(nodeId));
    }

    /**
     * A failed reload leaves the session without its own layout, and another session can cache the
     * merged layout before the next change. The delete then failed with a NullPointerException.
     */
    @Test
    public void aChangeAfterAFailedReloadReadsTheSessionsOwnLayoutAgain() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final String tabId = addTab(first, "Deleted");
        first.saveUserLayout();
        first.owner.setAttribute(Constants.PLF, (List<Object>) null);
        signIn(profile);

        assertTrue(first.deleteNode(tabId));
        first.saveUserLayout();

        final List<String> tabs = tabNames(signIn(profile).getUserLayoutDOM());
        assertFalse(tabs.toString(), tabs.contains("Deleted"));
    }

    private static List<String> fnames(DistributedLayoutManager manager, String columnId) {
        return children(manager, columnId).stream()
                .map(id -> (IUserLayoutChannelDescription) manager.getNode(id))
                .map(IUserLayoutChannelDescription::getFunctionalName)
                .collect(Collectors.toList());
    }

    /** Changes the columns as the gallery does, and returns the answer's status. */
    private int changeColumns(DistributedLayoutManager manager, String tabId, String... widths)
            throws Exception {
        return changeColumns(manager, tabId, widths, null, null);
    }

    private int changeColumns(
            DistributedLayoutManager manager,
            String tabId,
            String[] widths,
            String[] deleted,
            String acceptor)
            throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final EntityManager entityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                entityManagerFactory, new EntityManagerHolder(entityManager));
        try {
            final UpdatePreferencesServlet servlet = servlet(request, manager);
            servlet.setStylesheetUserPreferencesService(
                    mock(IStylesheetUserPreferencesService.class));
            servlet.changeColumns(request, response, tabId, widths, deleted, acceptor);
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            entityManager.close();
        }
        return response.getStatus();
    }

    /** Adds Bookmarks at the end of the column, and returns its id. */
    private String addPortlet(DistributedLayoutManager manager, String columnId) {
        final UserLayoutChannelDescription portlet = new UserLayoutChannelDescription();
        portlet.setId("tbd");
        portlet.setName("Bookmarks");
        portlet.setTitle("Bookmarks");
        portlet.setFunctionalName("bookmarks");
        portlet.setChannelPublishId(
                portlets.get("bookmarks").getPortletDefinitionId().getStringId());
        portlet.setChannelTypeId("1");
        return manager.addNode(portlet, columnId, null).getId();
    }

    private static String addColumn(DistributedLayoutManager manager, String tabId) {
        final UserLayoutFolderDescription column = new UserLayoutFolderDescription();
        column.setName("Column");
        column.setId("tbd");
        column.setFolderType(IUserLayoutFolderDescription.REGULAR_TYPE);
        return manager.addNode(column, tabId, null).getId();
    }

    /**
     * Both sessions change the one cached layout document. A change waits while the document is
     * held, so that two sessions don't change it at once: concurrent adds to one folder could lose
     * a node from the folder's child list, and the next add under that node failed with a
     * NullPointerException in HandlerUtils.createOrMovePLFOwnedNode.
     */
    @Test
    public void addNodeWaitsWhileAnotherSessionHoldsTheSharedLayout() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final DistributedLayoutManager second = signIn(profile);
        final Document shared = first.getUserLayoutDOM();
        assertSame("the sessions share the cached layout", shared, second.getUserLayoutDOM());

        assertWaitsForTheLayout("addNode", shared, second, () -> addTab(second, "From the second"));

        assertTrue(tabNames(shared).contains("From the second"));
    }

    /**
     * Everything else that changes the shared layout document, or reads it, waits too: a change in
     * another session adds to the document's id map and moves nodes between child lists.
     */
    @Test
    public void readsAndUpdatesWaitWhileAnotherSessionHoldsTheSharedLayout() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final DistributedLayoutManager second = signIn(profile);
        final Document shared = first.getUserLayoutDOM();
        assertSame("the sessions share the cached layout", shared, second.getUserLayoutDOM());
        final String root = second.getRootFolderId();
        final String left = addTab(second, "Left");
        final String right = addTab(second, "Right");
        final IUserLayoutFolderDescription renamed =
                (IUserLayoutFolderDescription) second.getNode(left);
        renamed.setName("Renamed");
        // Fetched here, because getNode waits too
        final IUserLayoutNodeDescription leftNode = second.getNode(left);

        final Map<String, Callable<?>> operations = new LinkedHashMap<>();
        operations.put("updateNode", () -> second.updateNode(renamed));
        operations.put(
                "setUserPreference",
                () -> {
                    UserPrefsHandler.setUserPreference(shared, left, "width", second.owner);
                    return null;
                });
        operations.put("getNode", () -> second.getNode(left));
        operations.put("getParentId", () -> second.getParentId(left));
        operations.put("getNextSiblingId", () -> second.getNextSiblingId(left));
        operations.put("getPreviousSiblingId", () -> second.getPreviousSiblingId(right));
        operations.put("getChildIds", () -> second.getChildIds(root));
        operations.put("canAddNode", () -> second.canAddNode(leftNode, root, right));
        operations.put("canMoveNode", () -> second.canMoveNode(right, root, left));
        operations.put("canDeleteNode", () -> second.canDeleteNode(right));
        operations.put("moveNode", () -> second.moveNode(right, root, left));
        operations.put("getAllSubscribedChannels", second::getAllSubscribedChannels);
        operations.put("getSubscribeId", () -> second.getSubscribeId("no-such-portlet"));
        operations.put("getSubscribeId in", () -> second.getSubscribeId(root, "no-such-portlet"));
        operations.put("getUserLayoutReader", second::getUserLayoutReader);
        operations.put("getNodeDescription", () -> second.getUserLayout().getNodeDescription(left));
        operations.put("layout getParentId", () -> second.getUserLayout().getParentId(left));
        operations.put("layout getChildIds", () -> second.getUserLayout().getChildIds(root));
        operations.put("layout getRootId", () -> second.getUserLayout().getRootId());
        operations.put(
                "layout findNodeId",
                () -> second.getUserLayout().findNodeId(new PortletSubscribeIdResolver("none")));
        operations.put("deleteNode", () -> second.deleteNode(right));
        final List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Callable<?>> operation : operations.entrySet()) {
            try {
                assertWaitsForTheLayout(operation.getKey(), shared, second, operation.getValue());
            } catch (AssertionError e) {
                problems.add(e.getMessage());
            }
        }
        assertEquals(Collections.emptyList(), problems);

        assertEquals(
                "renamed in this session's own layout",
                "Renamed",
                ((Document) second.owner.getAttribute(Constants.PLF))
                        .getElementById(left)
                        .getAttribute("name"));
        assertFalse("deleted", tabNames(shared).contains("Right"));
    }

    /** A render reads its layout events for a long time. It must see one state of the layout. */
    @Test
    public void aRenderDoesNotSeeAnotherSessionsLaterChange() throws Exception {
        importAll();
        final IUserProfile profile = profile(person("fixture-zoe", ZOE));
        final DistributedLayoutManager first = signIn(profile);
        final DistributedLayoutManager second = signIn(profile);
        final String before = addTab(first, "Before");

        final XMLEventReader render = second.getUserLayoutReader();
        assertTrue(render.nextEvent().isStartDocument());
        final String during = addTab(first, "During");

        final List<String> ids = new ArrayList<>();
        while (render.hasNext()) {
            final XMLEvent event = render.nextEvent();
            if (event.isStartElement()) {
                final Attribute id = event.asStartElement().getAttributeByName(new QName("ID"));
                if (id != null) {
                    ids.add(id.getValue());
                }
            }
        }
        assertTrue(ids.toString(), ids.contains(before));
        assertFalse(ids.toString(), ids.contains(during));
    }

    /**
     * Runs {@code operation} of {@code session} in a thread while this one holds the layout
     * document. It must wait for that document, and not hold the session's own monitor meanwhile: a
     * request that keeps database rows locked and waits for that monitor would close a circle that
     * the database can't see.
     */
    private static void assertWaitsForTheLayout(
            String name, Document shared, DistributedLayoutManager session, Callable<?> operation)
            throws Exception {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread thread =
                new Thread(
                        () -> {
                            try {
                                operation.call();
                            } catch (Throwable e) {
                                failure.set(e);
                            }
                        });
        final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        boolean waitsForTheLayout = false;
        boolean holdsTheSession = false;
        synchronized (shared) {
            thread.start();
            final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!waitsForTheLayout
                    && thread.getState() != Thread.State.TERMINATED
                    && System.nanoTime() < deadline) {
                // Blocked on the shared document, not on another monitor on the way
                final ThreadInfo[] infos =
                        threads.getThreadInfo(new long[] {thread.getId()}, true, false);
                final LockInfo lock = infos[0] == null ? null : infos[0].getLockInfo();
                waitsForTheLayout =
                        lock != null
                                && infos[0].getThreadState() == Thread.State.BLOCKED
                                && lock.getIdentityHashCode() == System.identityHashCode(shared);
                if (waitsForTheLayout) {
                    holdsTheSession =
                            Arrays.stream(infos[0].getLockedMonitors())
                                    .anyMatch(
                                            m ->
                                                    m.getIdentityHashCode()
                                                            == System.identityHashCode(session));
                } else {
                    Thread.sleep(10);
                }
            }
        }
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertFalse(name + " ends once the layout is free", thread.isAlive());
        if (failure.get() != null) {
            throw new AssertionError(name + " failed", failure.get());
        }
        assertTrue(name + " waits for the shared layout", waitsForTheLayout);
        assertFalse(name + " holds the session's monitor while it waits", holdsTheSession);
    }

    /**
     * A layout without its root folder can't be shown, so the sign-in resets it. The user signs in
     * with the default layout, and loses nothing else.
     */
    @Test
    public void aLayoutWithoutARootFolderIsResetAtTheSignIn() throws Exception {
        importAll();
        final IPerson newbie = person("newbie", NEWBIE);
        final List<String> defaultTabs =
                tabNames(signIn(newbie, profile(newbie)).getUserLayoutDOM());
        breakRootFolder(ZOE);

        final DistributedLayoutManager manager = zoesSession();

        assertEquals(defaultTabs, tabNames(manager.getUserLayoutDOM()));
        assertEquals(
                "root",
                manager.getUserLayoutDOM()
                        .getElementById(manager.getRootFolderId())
                        .getAttribute("type"));
        assertEquals(List.of(0), layoutIds(ZOE));
        Mockito.verify(userIdentityStore, never()).removePortalUID(anyInt());
        Mockito.verify(userIdentityStore, never()).removePortalUID(anyString());

        assertEquals("the next sign-in", defaultTabs, tabNames(zoesSession().getUserLayoutDOM()));
    }

    /** The profiles of a user share one layout, and it is read by the id in any of them. */
    @Test
    public void aBrokenLayoutIsResetInAllProfilesOfTheUser() throws Exception {
        importAll();
        zoesSession();
        saveTheLayoutUnderAnotherProfile(ZOE);
        jdbc.update("UPDATE UP_USER_PROFILE SET LAYOUT_ID = 1 WHERE USER_ID = ?", ZOE);
        breakRootFolder(ZOE);

        zoesSession().getRootFolderId();

        assertEquals(List.of(0, 0), layoutIds(ZOE));
    }

    /** What the user changes after the reset is saved, and the broken layout is gone. */
    @Test
    public void theLayoutAfterAResetCanBeChanged() throws Exception {
        importAll();
        breakRootFolder(ZOE);
        final DistributedLayoutManager manager = zoesSession();

        addTab(manager, "After the reset");
        manager.saveUserLayout();

        final List<String> tabs = tabNames(zoesSession().getUserLayoutDOM());
        assertTrue(tabs.toString(), tabs.contains("After the reset"));
    }

    private void breakRootFolder(int userId) {
        assertEquals(
                1,
                jdbc.update(
                        "UPDATE UP_LAYOUT_STRUCT SET TYPE = 'regular'"
                                + " WHERE USER_ID = ? AND TYPE = 'root'",
                        userId));
    }

    private List<Integer> layoutIds(int userId) {
        return jdbc.queryForList(
                "SELECT LAYOUT_ID FROM UP_USER_PROFILE WHERE USER_ID = ?", Integer.class, userId);
    }

    /** The portal's own, but for the cache, which is this test's. */
    private IUserLayoutHelper userLayoutHelper() {
        final UserLayoutHelperImpl helper = new UserLayoutHelperImpl();
        helper.setDataSource(dataSource);
        helper.setUserIdentityStore(userIdentityStore);
        helper.setUserLayoutStore(store);
        helper.setStylesheetDescriptorDao(stylesheetDescriptorDao);
        helper.setStylesheetUserPreferencesDao(stylesheetUserPreferencesDao);
        helper.setUsernameTaggedCacheEntryPurger(mock(UsernameTaggedCacheEntryPurger.class));
        return helper;
    }

    /** A new session of zoe: a layout manager wired as the portal's prototype bean, signed in */
    private DistributedLayoutManager signIn(IUserProfile profile) throws Exception {
        return signIn(person("fixture-zoe", ZOE), profile);
    }

    private DistributedLayoutManager signIn(IPerson person, IUserProfile profile) throws Exception {
        final DistributedLayoutManager manager = new DistributedLayoutManager(person, profile);
        manager.setAuthorizationService(authorizationService);
        manager.setUserIdentityStore(userIdentityStore);
        manager.setUserLayoutHelper(userLayoutHelper());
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

    /** Adds a tab as the layout API's addTab does, and returns its id */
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

    private UpdatePreferencesServlet servlet(
            MockHttpServletRequest request, DistributedLayoutManager manager) {
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        final IUserInstance userInstance = mock(IUserInstance.class);
        final UserPreferencesManager preferencesManager = mock(UserPreferencesManager.class);
        when(userInstanceManager.getUserInstance(request)).thenReturn(userInstance);
        when(userInstance.getPreferencesManager()).thenReturn(preferencesManager);
        // The portal's UserLayoutManagerFactory wraps each session's layout manager
        when(preferencesManager.getUserLayoutManager())
                .thenReturn(new TransientUserLayoutManagerWrapper(manager));
        when(userInstance.getPerson()).thenReturn(manager.owner);
        final UpdatePreferencesServlet servlet = new UpdatePreferencesServlet();
        servlet.setUserInstanceManager(userInstanceManager);
        servlet.setMessageSource(mock(MessageSource.class));
        return servlet;
    }

    // ---------------------------------------------------------------- data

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

    private static String fixture(String name) {
        try (InputStream in =
                RDBMDistributedLayoutStoreCharacterizationTest.class
                        .getClassLoader()
                        .getResourceAsStream(FIXTURES + name)) {
            assertNotNull("fixture " + name, in);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static IPerson person(String userName, int id) {
        final IPerson person = new PersonImpl();
        person.setUserName(userName);
        person.setID(id);
        return person;
    }

    /**
     * Reads the layout as a portal request does: with an entity manager open for the whole request
     * (OpenEntityManagerInViewFilter), so the stylesheet preferences stay managed while the store
     * updates them.
     */
    private DistributedUserLayout layout(IPerson person, IUserProfile profile) {
        final EntityManager entityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                entityManagerFactory, new EntityManagerHolder(entityManager));
        try {
            return store.getUserLayout(person, profile);
        } finally {
            TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            entityManager.close();
        }
    }

    /** Exports the layout as dataExport does */
    private org.dom4j.Element export(String userName) {
        final Tuple<String, org.dom4j.Element> exported = exporter().exportData(userName);
        return exported == null ? null : exported.second;
    }

    private LayoutExporter exporter() {
        final LayoutExporter exporter = new LayoutExporter();
        exporter.setUserLayoutStore(store);
        exporter.setUserIdentityStore(userIdentityStore);
        return exporter;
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

    /** The identity store's answers, from UP_USER */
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

    /** An in-memory portlet entity DAO for zoe's entities */
    private void answerEntities() {
        entities.clear();
        when(portletEntityDao.getPortletEntitiesForUser(anyInt()))
                .thenAnswer(
                        i ->
                                i.<Integer>getArgument(0) == ZOE
                                        ? new LinkedHashSet<>(entities.values())
                                        : Collections.emptySet());
        when(portletEntityDao.getPortletEntity(anyString(), anyInt()))
                .thenAnswer(
                        i ->
                                i.<Integer>getArgument(1) == ZOE
                                        ? entities.get(i.<String>getArgument(0))
                                        : null);
        when(portletEntityDao.createPortletEntity(any(), anyString(), anyInt()))
                .thenAnswer(i -> entity(i.getArgument(1)));
        doAnswer(i -> entities.remove(i.<IPortletEntity>getArgument(0).getLayoutNodeId()))
                .when(portletEntityDao)
                .deletePortletEntity(any());
        when(portletEntityRegistry.shouldBePersisted(any())).thenReturn(false);
    }

    private IPortletEntity entity(String layoutNodeId, IPortletPreference... preferences) {
        final List<IPortletPreference> stored = new ArrayList<>(Arrays.asList(preferences));
        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getLayoutNodeId()).thenReturn(layoutNodeId);
        when(entity.getUserId()).thenReturn(ZOE);
        when(entity.getPortletPreferences()).thenReturn(stored);
        when(entity.setPortletPreferences(any()))
                .thenAnswer(
                        i -> {
                            stored.clear();
                            if (i.getArgument(0) != null) {
                                stored.addAll(i.getArgument(0));
                            }
                            return true;
                        });
        entities.put(layoutNodeId, entity);
        return entity;
    }

    private List<String> entityLines() {
        final List<String> lines = new ArrayList<>();
        for (final IPortletEntity entity : entities.values()) {
            final StringBuilder line = new StringBuilder("entity " + entity.getLayoutNodeId());
            for (final IPortletPreference preference : entity.getPortletPreferences()) {
                line.append(' ')
                        .append(preference.getName())
                        .append('=')
                        .append(Arrays.toString(preference.getValues()));
            }
            lines.add(line.toString());
        }
        return lines;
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

    private int stylesheetId(String name) {
        return (int)
                transaction
                        .execute(
                                status ->
                                        stylesheetDescriptorDao.getStylesheetDescriptorByName(name))
                        .getId();
    }

    private String createTable(String table) throws IOException {
        final String ddl = ddlFile();
        for (final String line : fixtureLines("org/apereo/portal/hibernate/ddl/" + ddl)) {
            if (line.toLowerCase(Locale.ROOT)
                    .startsWith("create table " + table.toLowerCase(Locale.ROOT) + " (")) {
                return line;
            }
        }
        throw new IllegalStateException("No " + table + " in " + ddl);
    }

    /** The 5.17 schema of each database the DB integration workflow runs */
    private String ddlFile() {
        switch (vendor) {
            case HSQLDB:
                return "hsqldb.sql";
            case POSTGRESQL:
                return "postgres-16.sql";
            case MYSQL:
                return "mysql-8.4.sql";
            case MARIADB:
                return "mariadb-11.4.sql";
            case SQLSERVER:
                return "sqlserver-2022.sql";
            case ORACLE:
                return "oracle-23.sql";
            default:
                throw new IllegalStateException(vendor.id());
        }
    }

    private static List<String> fixtureLines(String resource) throws IOException {
        try (InputStream in =
                RDBMDistributedLayoutStoreCharacterizationTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
            assertNotNull(resource, in);
            final List<String> lines = new ArrayList<>();
            for (final String line :
                    new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                lines.add(line.trim());
            }
            return lines;
        }
    }

    /**
     * The store writes some table names in lower case ({@code up_user}) and most in upper case. The
     * portal needs {@code lower_case_table_names=1} on MySQL and MariaDB for that (MOD-I73), and
     * the DB integration workflow's service containers can't set a server option. Where names are
     * case sensitive, the tables get lower-case names and upper-case views, which the store reads
     * and writes through as it would with that setting.
     */
    private boolean caseSensitiveTableNames() {
        if (vendor != DatabaseVendor.MYSQL && vendor != DatabaseVendor.MARIADB) {
            return false;
        }
        return jdbc.queryForObject("SELECT @@lower_case_table_names", Integer.class) == 0;
    }

    private void dropTables() {
        for (int i = TABLES.length - 1; i >= 0; i--) {
            final String table = TABLES[i];
            final String[] statements =
                    caseSensitiveNames
                            ? new String[] {
                                "DROP VIEW " + table, "DROP TABLE " + table.toLowerCase(Locale.ROOT)
                            }
                            : new String[] {"DROP TABLE " + table};
            for (final String statement : statements) {
                try {
                    jdbc.execute(statement);
                } catch (org.springframework.dao.DataAccessException e) {
                    // not there: the first test, or the last one cleaned up
                }
            }
        }
    }

    // ---------------------------------------------------------------- rendering

    private void verify(String golden, List<String> lines) {
        GoldenFiles.verify(golden, lines, vendor, "layout store", this::vendorLine);
    }

    /**
     * A golden line as this database returns it. SQL Server converts the text of its {@code
     * varchar} columns to its code page. Oracle stores an empty string as null, so an empty value
     * in a row line ({@code name= }) reads back as {@code name=null}.
     */
    private String vendorLine(String line) {
        switch (vendor) {
            case SQLSERVER:
                return DatabaseVendor.sqlServerVarchar(line);
            case ORACLE:
                return line.replaceAll("=(?= |$)", "=null");
            default:
                return line;
        }
    }

    /**
     * One line per element: its position among its parent's elements from the root, its name and
     * its attributes in name order, so a golden shows a moved node as well as a changed one.
     */
    static List<String> outline(Document document) {
        final List<String> lines = new ArrayList<>();
        outline(document.getDocumentElement(), "", lines);
        return lines;
    }

    private static void outline(Element element, String path, List<String> lines) {
        final StringBuilder line = new StringBuilder(path.isEmpty() ? "/" : path);
        line.append(' ').append(element.getNodeName());
        final NamedNodeMap attributes = element.getAttributes();
        final Map<String, String> sorted = new TreeMap<>();
        for (int i = 0; i < attributes.getLength(); i++) {
            final Attr attribute = (Attr) attributes.item(i);
            sorted.put(attribute.getName(), attribute.getValue());
        }
        sorted.forEach(
                (name, value) ->
                        line.append(' ').append(name).append("=\"").append(value).append('"'));
        final StringBuilder text = new StringBuilder();
        int position = 0;
        final List<Object[]> children = new ArrayList<>();
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                children.add(new Object[] {child, path + "/" + (++position)});
            } else if (child.getNodeType() == Node.TEXT_NODE
                    || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                text.append(child.getNodeValue().trim());
            }
        }
        if (text.length() > 0) {
            line.append(" text=\"").append(text).append('"');
        }
        lines.add(line.toString());
        for (final Object[] child : children) {
            outline((Element) child[0], (String) child[1], lines);
        }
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

    private static Document dom(org.dom4j.Element element) {
        try {
            return new org.dom4j.io.DOMWriter().write(element.getDocument());
        } catch (org.dom4j.DocumentException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> minus(List<String> lines, List<String> other) {
        final List<String> result = new ArrayList<>(lines);
        for (final String line : other) {
            result.remove(line);
        }
        return result;
    }

    private static List<String> preferences(String kind, IStylesheetUserPreferences preferences) {
        final List<String> lines = new ArrayList<>();
        for (final String nodeId : preferences.getAllLayoutAttributeNodeIds()) {
            final Map<String, String> attributes =
                    preferences
                            .populateLayoutAttributes(nodeId, new MapPopulator<String, String>())
                            .getMap();
            for (final Map.Entry<String, String> attribute : new TreeMap<>(attributes).entrySet()) {
                lines.add(kind + " " + prefLine(nodeId, attribute.getKey(), attribute.getValue()));
            }
        }
        Collections.sort(lines);
        return lines;
    }

    private static String prefLine(String nodeId, String name, String value) {
        return nodeId + " " + name + "=" + value;
    }

    /** The user's stylesheet preferences as stored, for each profile and stylesheet */
    private List<String> storedPreferences(int userId) {
        final List<Integer> profiles =
                jdbc.queryForList(
                        "SELECT PROFILE_ID FROM UP_USER_PROFILE WHERE USER_ID = ?",
                        Integer.class,
                        userId);
        return transaction.execute(
                status -> {
                    final List<String> lines = new ArrayList<>();
                    for (final int profileId : profiles) {
                        for (final String stylesheet : new String[] {STRUCTURE, THEME}) {
                            final IStylesheetUserPreferences preferences =
                                    stylesheetUserPreferencesDao.getStylesheetUserPreferences(
                                            stylesheetDescriptorDao.getStylesheetDescriptorByName(
                                                    stylesheet),
                                            userId,
                                            profileId);
                            if (preferences == null) {
                                continue;
                            }
                            final String prefix =
                                    "UP_SS_USER_PREFS "
                                            + userId
                                            + " "
                                            + profileId
                                            + " "
                                            + stylesheet;
                            for (final String line : preferences("", preferences)) {
                                lines.add(prefix + line);
                            }
                        }
                    }
                    Collections.sort(lines);
                    return lines;
                });
    }

    private String stylesheetNameOf(long id) {
        return transaction.execute(status -> stylesheetName(id));
    }

    private String stylesheetName(long id) {
        final IStylesheetDescriptor descriptor =
                stylesheetDescriptorDao.getStylesheetDescriptor(id);
        return descriptor == null ? "?" + id : descriptor.getName();
    }

    /** The user's rows in the layout tables, in key order, stylesheet ids by name */
    private List<String> rows(int userId) {
        final List<String> lines = new ArrayList<>();
        lines.addAll(
                jdbc.query(
                        "SELECT USER_ID, USER_NAME, USER_DFLT_LAY_ID, NEXT_STRUCT_ID,"
                                + " LST_CHAN_UPDT_DT FROM UP_USER WHERE USER_ID = ?",
                        (rs, n) ->
                                "UP_USER "
                                        + rs.getInt(1)
                                        + " "
                                        + rs.getString(2)
                                        + " dflt_lay="
                                        + rs.getObject(3)
                                        + " next_struct="
                                        + rs.getObject(4)
                                        + " lst_chan_updt="
                                        + (rs.getObject(5) == null ? "null" : "set"),
                        userId));
        lines.addAll(
                jdbc.query(
                        "SELECT USER_ID, PROFILE_ID, PROFILE_FNAME, PROFILE_NAME, DESCRIPTION,"
                                + " LAYOUT_ID, STRUCTURE_SS_ID, THEME_SS_ID FROM UP_USER_PROFILE"
                                + " WHERE USER_ID = ? ORDER BY PROFILE_ID",
                        (rs, n) ->
                                "UP_USER_PROFILE "
                                        + rs.getInt(1)
                                        + " "
                                        + rs.getInt(2)
                                        + " "
                                        + rs.getString(3)
                                        + " name="
                                        + rs.getString(4)
                                        + " layout="
                                        + rs.getObject(6)
                                        + " structure="
                                        + stylesheetNameOf(rs.getLong(7))
                                        + " theme="
                                        + stylesheetNameOf(rs.getLong(8)),
                        userId));
        lines.addAll(
                jdbc.query(
                        "SELECT USER_ID, LAYOUT_ID, LAYOUT_TITLE, INIT_STRUCT_ID FROM UP_USER_LAYOUT"
                                + " WHERE USER_ID = ? ORDER BY LAYOUT_ID",
                        (rs, n) ->
                                "UP_USER_LAYOUT "
                                        + rs.getInt(1)
                                        + " "
                                        + rs.getInt(2)
                                        + " title="
                                        + rs.getString(3)
                                        + " init="
                                        + rs.getObject(4),
                        userId));
        lines.addAll(
                jdbc.query(
                        "SELECT USER_ID, LAYOUT_ID, STRUCT_ID, NEXT_STRUCT_ID, CHLD_STRUCT_ID,"
                                + " EXTERNAL_ID, CHAN_ID, NAME, TYPE, HIDDEN, IMMUTABLE,"
                                + " UNREMOVABLE FROM UP_LAYOUT_STRUCT WHERE USER_ID = ?"
                                + " ORDER BY LAYOUT_ID, STRUCT_ID",
                        (rs, n) ->
                                "UP_LAYOUT_STRUCT "
                                        + rs.getInt(1)
                                        + " "
                                        + rs.getInt(2)
                                        + " "
                                        + rs.getInt(3)
                                        + " next="
                                        + rs.getObject(4)
                                        + " child="
                                        + rs.getObject(5)
                                        + " ext="
                                        + rs.getString(6)
                                        + " chan="
                                        + rs.getObject(7)
                                        + " name="
                                        + rs.getString(8)
                                        + " type="
                                        + rs.getString(9)
                                        + " flags="
                                        + rs.getString(10)
                                        + rs.getString(11)
                                        + rs.getString(12),
                        userId));
        lines.addAll(
                jdbc.query(
                        "SELECT USER_ID, LAYOUT_ID, STRUCT_ID, STRUCT_PARM_NM, STRUCT_PARM_VAL"
                                + " FROM UP_LAYOUT_PARAM WHERE USER_ID = ?"
                                + " ORDER BY LAYOUT_ID, STRUCT_ID, STRUCT_PARM_NM",
                        (rs, n) ->
                                "UP_LAYOUT_PARAM "
                                        + rs.getInt(1)
                                        + " "
                                        + rs.getInt(2)
                                        + " "
                                        + rs.getInt(3)
                                        + " "
                                        + rs.getString(4)
                                        + "="
                                        + rs.getString(5),
                        userId));
        return lines;
    }
}
