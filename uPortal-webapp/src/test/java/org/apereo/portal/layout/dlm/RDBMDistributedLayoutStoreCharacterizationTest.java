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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import javax.xml.parsers.DocumentBuilderFactory;
import net.sf.ehcache.Ehcache;
import org.apereo.portal.AuthorizationException;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.events.IPortalLayoutEventFactory;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.jdbc.IDatabaseMetadata;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.TransientUserLayoutManagerWrapper;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.dlm.remoting.UpdatePreferencesServlet;
import org.apereo.portal.layout.node.IUserLayoutFolderDescription;
import org.apereo.portal.layout.node.UserLayoutFolderDescription;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.jpa.PortletPreferenceImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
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
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.GoldenFiles;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.MapPopulator;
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
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.context.MessageSource;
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

    /** The layout cache that all sessions of a user share, as the portal's is */
    private LayoutCachingService layoutCachingService;

    @Autowired
    @Qualifier("transient")
    private IPortletEntityDao portletEntityDao;

    @Autowired private IPortletEntityRegistry portletEntityRegistry;

    @Autowired
    @Qualifier("org.apereo.portal.layout.dlm.FragmentActivator.userViews")
    private Ehcache userViews;

    @Autowired
    @Qualifier("org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors")
    private Ehcache userViewErrors;

    @Autowired
    @Qualifier("org.apereo.portal.layout.dlm.RDBMDistributedLayoutStore.fragmentNodeInfoCache")
    private Ehcache fragmentNodeInfoCache;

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

    @Before
    public void setUp() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        layoutCachingService = new LayoutCachingService();
        layoutCachingService.setLayoutCache(new ConcurrentMapCache("layouts"));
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
        for (final Ehcache cache :
                new Ehcache[] {userViews, userViewErrors, fragmentNodeInfoCache}) {
            cache.removeAll();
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
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.canRender(anyString()))
                .thenAnswer(i -> !forbidden.contains(i.<String>getArgument(0)));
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
     * A fragment that was removed from the portal, or whose audience no longer includes the user:
     * the user's changes to its nodes are left out of the merged layout, and the read saves the
     * user's layout without them.
     *
     * <p>Questionable: the read itself drops the user's delete of the Welcome calendar and the
     * whole tab order from the stored layout (the first and last rows of the golden), so they don't
     * come back when the fragment does. The favorites fragment, still there, loses its column order
     * too.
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

    /**
     * Questionable: the export of a layout with a deleted portlet writes the placeholder channel
     * ({@code fname="DLMStaticMissingChannel"}), which the import then refuses. The export's step
     * that drops channels without an fname never matches, since the placeholder has one.
     */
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

        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread adding =
                new Thread(
                        () -> {
                            try {
                                addTab(second, "From the second");
                            } catch (Throwable e) {
                                failure.set(e);
                            }
                        });
        final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        boolean waitsForTheLayout = false;
        synchronized (shared) {
            adding.start();
            final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!waitsForTheLayout
                    && adding.getState() != Thread.State.TERMINATED
                    && System.nanoTime() < deadline) {
                // Blocked on the shared document, not on another monitor on the way
                final LockInfo lock = threads.getThreadInfo(adding.getId()).getLockInfo();
                waitsForTheLayout =
                        adding.getState() == Thread.State.BLOCKED
                                && lock != null
                                && lock.getIdentityHashCode() == System.identityHashCode(shared);
                if (!waitsForTheLayout) {
                    Thread.sleep(10);
                }
            }
            assertFalse(
                    "added while the layout is held", tabNames(shared).contains("From the second"));
        }
        adding.join(TimeUnit.SECONDS.toMillis(10));

        assertTrue("the add waits for the shared layout", waitsForTheLayout);
        assertNull(failure.get());
        assertTrue(tabNames(shared).contains("From the second"));
    }

    /** A new session of zoe: a layout manager wired as the portal's prototype bean, signed in */
    private DistributedLayoutManager signIn(IUserProfile profile) throws Exception {
        final DistributedLayoutManager manager =
                new DistributedLayoutManager(person("fixture-zoe", ZOE), profile);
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
