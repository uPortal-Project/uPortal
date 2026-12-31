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
package org.apereo.portal.io.xml;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import jakarta.servlet.Filter;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.naming.Name;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.stream.StreamSource;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolConfiguration;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.groups.ComponentGroupServiceDescriptor;
import org.apereo.portal.groups.CompositeEntityIdentifier;
import org.apereo.portal.groups.EntityGroupImpl;
import org.apereo.portal.groups.IComponentGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.IIndividualGroupService;
import org.apereo.portal.groups.RDBMEntityGroupStore;
import org.apereo.portal.groups.ReferenceIndividualGroupServiceFactory;
import org.apereo.portal.groups.smartldap.SmartLdapEntitySearcher;
import org.apereo.portal.groups.smartldap.SmartLdapEntityStore;
import org.apereo.portal.groups.smartldap.SmartLdapGroupStore;
import org.apereo.portal.io.PropertiesFilesIsIncludedUser;
import org.apereo.portal.io.xml.layout.ProfileImporter;
import org.apereo.portal.io.xml.permission.PermissionSetExporter;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletTypeRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManagerImpl;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.services.IAuthenticationListener;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.tenants.TemplateDataTenantOperationsListener;
import org.apereo.portal.tenants.TenantOperationResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.oxm.Unmarshaller;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.support.XmlWebApplicationContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Starts the portal's root context, as {@code PortalWebAppInitializer} does, and checks that the
 * import and export permissions know every type of data. The context has an importer of a site that
 * takes the authorization service directly. Spring then creates the service, and the target
 * providers with it, while it still collects the importers and exporters.
 */
public class RootContextImportExportTest {

    @TempDir public static File PORTAL_HOME;

    private static final List<String> ACTIVITIES =
            Arrays.asList("IMPORT_ENTITY", IPermission.EXPORT_ACTIVITY);

    private static XmlWebApplicationContext context;
    private static String portalHomeBefore;

    /** Keeps the database in memory while the test runs. */
    private static Connection database;

    @BeforeAll
    public static void setUp() throws Exception {
        // Default to an in-memory HSQLDB, as a local run and the normal CI job use. The DB
        // integration workflow gives this test a database of its own, never the JPA/DAO tests'
        // shared one, through the uportal.test.rootdb.* properties, with the schema export named
        // by uportal.test.rootdb.ddl.
        final String driver =
                System.getProperty("uportal.test.rootdb.driver", "org.hsqldb.jdbc.JDBCDriver");
        final String url =
                System.getProperty(
                        "uportal.test.rootdb.url", "jdbc:hsqldb:mem:RootContextImportExportTest");
        final String username = System.getProperty("uportal.test.rootdb.username", "sa");
        final String password = System.getProperty("uportal.test.rootdb.password", "");
        final String validationQuery =
                System.getProperty(
                        "uportal.test.rootdb.validationQuery",
                        "select 1 from INFORMATION_SCHEMA.SYSTEM_USERS");
        final String dialect =
                System.getProperty(
                        "uportal.test.rootdb.dialect", "org.hibernate.dialect.HSQLDialect");
        final String ddl = System.getProperty("uportal.test.rootdb.ddl", "hsqldb");
        Class.forName(driver);
        database = DriverManager.getConnection(url, username, password);
        createTables(ddl);
        Files.write(
                Files.createFile(PORTAL_HOME.toPath().resolve("uPortal.properties")),
                Arrays.asList(
                        "hibernate.connection.driver_class=" + driver,
                        "hibernate.connection.url=" + url,
                        "hibernate.connection.username=" + username,
                        "hibernate.connection.password=" + password,
                        "hibernate.connection.validationQuery=" + validationQuery,
                        "hibernate.dialect=" + dialect,
                        "org.apereo.portal.cache.cluster.enabled=false"),
                StandardCharsets.ISO_8859_1);
        portalHomeBefore = System.setProperty("portal.home", PORTAL_HOME.getPath());
        context = new XmlWebApplicationContext();
        context.setServletContext(
                new MockServletContext("file:src/main/webapp") {
                    @Override
                    public String getRealPath(String path) {
                        // The search index is written there
                        return new File(PORTAL_HOME, path).getPath();
                    }
                });
        context.setConfigLocation("classpath:/properties/contexts/*.xml");
        context.addBeanFactoryPostProcessor(
                beans ->
                        ((BeanDefinitionRegistry) beans)
                                .registerBeanDefinition(
                                        "siteImporter",
                                        BeanDefinitionBuilder.genericBeanDefinition(
                                                        SiteImporter.class)
                                                .addPropertyReference(
                                                        "authorizationService",
                                                        "authorizationService")
                                                .getBeanDefinition()));
        context.refresh();
    }

    public static class SiteImporter implements IDataImporter<Object> {
        private IAuthorizationService authorizationService;

        public void setAuthorizationService(IAuthorizationService authorizationService) {
            this.authorizationService = authorizationService;
        }

        @Override
        public Set<PortalDataKey> getImportDataKeys() {
            return Collections.singleton(new PortalDataKey(new QName("site-data"), null, null));
        }

        @Override
        public void importData(Object data) {
            authorizationService.forgetPermissionDecisions();
        }

        @Override
        public Unmarshaller getUnmarshaller() {
            return null;
        }
    }

    /** The tables and sequences of uPortal's schema export, without indexes and constraints. */
    private static void createTables(String ddl) throws Exception {
        try (BufferedReader schema =
                        new BufferedReader(
                                new InputStreamReader(
                                        RootContextImportExportTest.class.getResourceAsStream(
                                                "/org/apereo/portal/hibernate/ddl/" + ddl + ".sql"),
                                        StandardCharsets.UTF_8));
                Statement statement = database.createStatement()) {
            for (String line = schema.readLine(); line != null; line = schema.readLine()) {
                // MariaDB, MySQL and SQL Server keep the sequences in tables that the export seeds
                // with an insert; run those too so the generators have a value to read.
                if (line.matches("create (table|sequence) .*") || line.matches("insert into .*")) {
                    statement.execute(line);
                }
            }
            // The kinds of principals and of members of groups
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (2, 'org.apereo.portal.security.IPerson',"
                            + " 'IPerson')");
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (3, 'org.apereo.portal.groups.IEntityGroup',"
                            + " 'IEntityGroup')");
            statement.execute(
                    "INSERT INTO UP_ENTITY_TYPE VALUES (4,"
                            + " 'org.apereo.portal.portlet.om.IPortletDefinition',"
                            + " 'IPortletDefinition')");
            // The layout store reads the 'system' user; a real portal always has it.
            statement.execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (0, 'system')");
            // VersionVerifier compares these with the productVersions of applicationContext.xml
            int id = 0;
            for (String unit : Arrays.asList("PortalDb", "RawEventsDb", "AggrEventsDb")) {
                statement.execute(
                        "INSERT INTO UP_VERSION (VERSION_ID, ENTITY_VERSION, PRODUCT, MAJOR_VER,"
                                + " MINOR_VER, PATCH_VER) VALUES ("
                                + id++
                                + ", 0, '"
                                + unit
                                + "', 4, 1, 0)");
            }
        }
    }

    @AfterAll
    public static void tearDown() throws SQLException {
        if (context != null) {
            context.close();
        }
        database.close();
        if (portalHomeBefore == null) {
            System.clearProperty("portal.home");
        } else {
            System.setProperty("portal.home", portalHomeBefore);
        }
    }

    /** Other than the defaults of the pool, which changed after Tomcat 7. */
    @Test
    public void thePoolValidatesEvery30SecondsAndLogsFailedQueries() {
        final PoolConfiguration pool = context.getBean("PortalDb", PoolConfiguration.class);
        assertEquals(30_000, pool.getValidationInterval());
        assertTrue(pool.getRollbackOnReturn());
        assertTrue(
                pool.getJdbcInterceptors().contains("SlowQueryReport(logFailed=true)"),
                pool.getJdbcInterceptors());
        assertFalse(pool.getJdbcInterceptors().contains("trace"));
    }

    /** Also when nobody commits or rolls back, the locks are gone once the connection is back. */
    @Test
    public void aReturnedConnectionHasNoTransaction() throws Exception {
        final DataSource pool = context.getBean("PortalDb", DataSource.class);
        final Connection physical;
        try (Connection connection = pool.getConnection();
                Statement statement = connection.createStatement()) {
            physical = physical(connection);
            connection.setAutoCommit(false);
            statement.execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8820, 'unsaved')");
        }
        final String unsaved = "SELECT USER_NAME FROM UP_USER WHERE USER_ID = 8820";
        assertEquals(List.of(), column(unsaved));

        final List<Connection> held = new ArrayList<>();
        try {
            do {
                held.add(pool.getConnection());
            } while (physical(held.get(held.size() - 1)) != physical);
            assertTrue(held.get(held.size() - 1).getAutoCommit());
        } finally {
            for (final Connection connection : held) {
                connection.close();
            }
        }
        assertEquals(List.of(), column(unsaved));
    }

    /** The connection of the JDBC driver, which is the same each time the pool gives it out. */
    private static Connection physical(Connection connection) throws SQLException {
        return connection.unwrap(database.getClass());
    }

    @Test
    public void everyTypeOfDataIsATargetOfTheImportPermission() {
        final Set<String> types = new TreeSet<>();
        for (IPortalDataType type :
                context.getBean(IPortalDataHandlerService.class).getExportPortalDataTypes()) {
            types.add(type.getTypeId());
        }
        assertFalse(types.isEmpty());

        final Set<String> targets = new TreeSet<>();
        context.getBean(IPermissionTargetProviderRegistry.class)
                .getTargetProvider("portalDataTypeTargetProvider")
                .searchTargets("")
                .forEach(target -> targets.add(target.getKey()));

        assertEquals(types, targets);
    }

    @Test
    public void anAdministratorMayImportAndExportEveryType() {
        final IPermissionOwnerDao owners = context.getBean(IPermissionOwnerDao.class);
        new TransactionTemplate(
                        context.getBean("transactionManager", PlatformTransactionManager.class))
                .executeWithoutResult(
                        status -> {
                            final IPermissionOwner owner =
                                    owners.getOrCreatePermissionOwner(
                                            "uPortal System", IPermission.PORTAL_SYSTEM);
                            owners.getOrCreatePermissionActivity(
                                    owner,
                                    "Superuser",
                                    IPermission.ALL_PERMISSIONS_ACTIVITY,
                                    "portalSystemTargetProvider");
                            for (String activity : ACTIVITIES) {
                                owners.getOrCreatePermissionActivity(
                                        owner, activity, activity, "portalDataTypeTargetProvider");
                            }
                        });
        final IAuthorizationService service = context.getBean(IAuthorizationService.class);
        final IAuthorizationPrincipal admin = service.newPrincipal("admin", IPerson.class);
        final IPermission permission = service.newPermission(IPermission.PORTAL_SYSTEM, admin);
        permission.setActivity(IPermission.ALL_PERMISSIONS_ACTIVITY);
        permission.setTarget(IPermission.ALL_TARGET);
        permission.setType(IPermission.PERMISSION_TYPE_GRANT);
        service.addPermissions(new IPermission[] {permission});

        for (IPortalDataType type :
                context.getBean(IPortalDataHandlerService.class).getExportPortalDataTypes()) {
            for (String activity : ACTIVITIES) {
                assertTrue(
                        admin.hasPermission(IPermission.PORTAL_SYSTEM, activity, type.getTypeId()),
                        activity + " " + type.getTypeId());
            }
        }
    }

    /** The search for the missing group is cached, also when the import that needs it fails. */
    @Test
    public void aPermissionCanBeImportedAfterItsMissingGroup() throws SQLException {
        final String permission =
                "<permission-set"
                        + " script=\"classpath://org/apereo/portal/io/import-permission_set_v5-0.crn\">"
                        + "<owner>UP_SYSTEM</owner>"
                        + "<principal-type>org.apereo.portal.groups.IEntityGroup</principal-type>"
                        + "<principal><group>Late</group></principal><activity>VIEW</activity><target"
                        + " permission-type=\"GRANT\"><literal>late</literal></target>"
                        + "</permission-set>";
        final Throwable refused =
                assertThrows(RuntimeException.class, () -> importData(permission));
        assertEquals(
                "No group with the specified name was found:  Late",
                NestedExceptionUtils.getMostSpecificCause(refused).getMessage());

        importData(
                "<group"
                        + " script=\"classpath://org/apereo/portal/io/import-group_membership_v5-0.crn\">"
                        + "<name>Late</name><entity-type>org.apereo.portal.security.IPerson</entity-type>"
                        + "<creator>system</creator><description>Late</description></group>");
        importData(permission);

        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT PRINCIPAL_KEY, GROUP_ID FROM UP_PERMISSION, UP_GROUP"
                                        + " WHERE TARGET = 'late' AND GROUP_NAME = 'Late'")) {
            assertTrue(rows.next());
            assertEquals("local." + rows.getString("GROUP_ID"), rows.getString("PRINCIPAL_KEY"));
        }
    }

    /** An export of the set of a principal, into a new directory. */
    private static boolean exportSet(File directory, String type, String principal) {
        return context.getBean(IPortalDataHandlerService.class)
                .exportData(
                        "permission-set",
                        "UP_GONE|"
                                + type
                                + "|"
                                + principal
                                + "|VIEW|"
                                + (type.equals(GROUP) ? 3 : 2),
                        directory);
    }

    private static void storeGone(int principalType, String principal) throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.execute(
                    "INSERT INTO UP_PERMISSION (OWNER, PRINCIPAL_TYPE, PRINCIPAL_KEY, ACTIVITY,"
                            + " TARGET, PERMISSION_TYPE) VALUES ('UP_GONE', "
                            + principalType
                            + ", '"
                            + principal
                            + "', 'VIEW', 'here', 'DENY')");
        }
    }

    private static final String GROUP = IEntityGroup.class.getName();

    @Test
    public void theSetOfADeletedGroupIsNotExported() throws Exception {
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        final Logger logger = (Logger) LoggerFactory.getLogger(PermissionSetExporter.class);
        for (String group : Arrays.asList("local.99999", "pags.Gone")) {
            storeGone(3, group);
            final ListAppender<ILoggingEvent> log = new ListAppender<>();
            log.start();
            logger.addAppender(log);
            try {
                assertFalse(exportSet(directory, GROUP, group));
            } finally {
                logger.detachAppender(log);
            }
            assertEquals(1, log.list.size());
            assertEquals(
                    "The permission set of the group "
                            + group
                            + " (owner=UP_GONE, activity=VIEW) is not exported, because the group"
                            + " was deleted.",
                    log.list.get(0).getFormattedMessage());
        }
        assertEquals(0, directory.list().length);
    }

    /** Grouper gives no group while it's away, and the export must not lose the DENY then. */
    @Test
    public void theSetOfAGroupThatMayStillExistStopsTheExport() throws Exception {
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        storeGone(3, "grouper.staff");

        final RuntimeException failure =
                assertThrows(
                        RuntimeException.class, () -> exportSet(directory, GROUP, "grouper.staff"));

        assertEquals(
                "Can't export the permission set of the group grouper.staff (owner=UP_GONE,"
                        + " activity=VIEW), because the group can't be found. Export it when the"
                        + " source of the group answers, or remove the permissions if the group was"
                        + " deleted.",
                NestedExceptionUtils.getMostSpecificCause(failure).getMessage());
        assertEquals(0, directory.list().length);
    }

    @Test
    public void theSetOfAUserWhoIsNotIncludedIsNotExported() throws Exception {
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        storeGone(2, "someone");

        final PropertiesFilesIsIncludedUser included =
                context.getBean(PropertiesFilesIsIncludedUser.class);
        included.setUserNames(Collections.singleton("system"));
        try {
            assertFalse(exportSet(directory, IPerson.class.getName(), "someone"));
        } finally {
            included.setUserNames(Collections.singleton("*"));
        }

        assertEquals(0, directory.list().length);
    }

    /**
     * MariaDB, MySQL and SQL Server find "Ring" when asked for "ring", so that is what an import
     * sees.
     */
    @Test
    public void aGroupFileChangesOnlyTheGroupWithExactlyItsName() throws Exception {
        // This is the case where the database treats names that differ only in case as the same.
        // MariaDB, MySQL and SQL Server do that by themselves; HSQLDB needs its VARCHAR_IGNORECASE
        // type, which only it has. Where the column cannot ignore case (PostgreSQL, Oracle) the
        // names stay distinct, so this case does not arise and groupsWhoseNamesDiffer... applies.
        boolean simulated = false;
        if (!databaseIgnoresCase()) {
            simulated = tryIgnoreCase(true);
            assumeTrue(simulated, "needs a case-insensitive GROUP_NAME column");
        }
        try {
            importData(group("Ring", "first", "<literal>amy</literal>"));

            for (String name : Arrays.asList("ring", "RING")) {
                final Throwable refused =
                        assertThrows(
                                RuntimeException.class,
                                () -> importData(group(name, "other", "<literal>bob</literal>")));
                final String message =
                        NestedExceptionUtils.getMostSpecificCause(refused).getMessage();
                assertTrue(message.contains("'" + name + "'"), message);
                assertTrue(message.contains("'Ring'"), message);
            }
            assertEquals(Collections.singletonList("Ring first [amy]"), groups("ring"));

            importData(group("Ring", "second", "<literal>bob</literal>"));
            assertEquals(Collections.singletonList("Ring second [bob]"), groups("ring"));

            // UP_GROUP can have both, for example from the group manager
            execute(
                    "INSERT INTO UP_GROUP (GROUP_ID, CREATOR_ID, ENTITY_TYPE_ID, GROUP_NAME,"
                            + " DESCRIPTION) VALUES ('99001', 'system', 2, 'ring', 'low')");
            RDBMEntityGroupStore.forgetSearches();
            importData(group("ring", "low 2", "<literal>eve</literal>"));
            importData(group("Ring", "third", "<literal>amy</literal>"));
            assertEquals(Arrays.asList("Ring third [amy]", "ring low 2 [eve]"), groups("ring"));

            importData(group("Outer", "outer", "<group>ring</group>"));
            assertEquals(Collections.singletonList("Outer outer [99001]"), groups("outer"));
            assertThrows(
                    RuntimeException.class,
                    () -> importData(group("Outer", "outer", "<group>RING</group>")));

            assertTrue(exported("Ring").contains("<literal>amy</literal>"));
            assertFalse(exported("Ring").contains("<literal>eve</literal>"));
            assertTrue(exported("ring").contains("<literal>eve</literal>"));
            assertFalse(exported("ring").contains("<literal>amy</literal>"));
        } finally {
            if (simulated) {
                ignoreCase(false);
            }
        }
    }

    /** Two groups where the database keeps the case apart, one and a refusal where it does not. */
    @Test
    public void groupsWhoseNamesDifferInCaseAreTwoWhereTheDatabaseSaysSo() throws Exception {
        importData(group("Hall", "first", "<literal>amy</literal>"));
        if (databaseIgnoresCase()) {
            // MariaDB, MySQL and SQL Server: "hall" is the same name as "Hall" to the database, so
            // the second import is refused and one group is left.
            assertThrows(
                    RuntimeException.class,
                    () -> importData(group("hall", "second", "<literal>bob</literal>")));
            assertEquals(Collections.singletonList("Hall first [amy]"), groups("hall"));
        } else {
            // HSQLDB, PostgreSQL and Oracle: the names are two separate groups.
            importData(group("hall", "second", "<literal>bob</literal>"));
            assertEquals(Arrays.asList("Hall first [amy]", "hall second [bob]"), groups("hall"));
        }
    }

    /** Their entity types have the names of uPortal 4 and before. */
    @Test
    public void filesOfOlderVersionsAreImported() throws Exception {
        final String jasig = "classpath://org/jasig/portal/io/";
        for (final String version : Arrays.asList("3-0", "3-2")) {
            final String name = "Old " + version;
            importData(
                    group(name, "old", "<literal>amy</literal>")
                            .replace(
                                    "classpath://org/apereo/portal/io/import-group_membership_v5-0",
                                    jasig + "import-group_membership_v" + version)
                            .replace("org.apereo.portal.security", "org.jasig.portal.security"));
            assertEquals(
                    Collections.singletonList(name + " old [amy]"),
                    groups(name.toLowerCase(Locale.ROOT)));
        }
        // 2.6 had the members in files of their own
        importData(
                group("Old 2-6", "old", "")
                        .replace(
                                "classpath://org/apereo/portal/io/import-group_membership_v5-0",
                                jasig + "import-group_v2-6")
                        .replace(
                                "org.apereo.portal.security.IPerson",
                                "org.jasig.portal.ChannelDefinition"));
        assertEquals(Collections.singletonList("Old 2-6 old []"), groups("old 2-6"));

        importData(
                "<permission-set script=\""
                        + jasig
                        + "import-permission_set_v3-1.crn\"><owner>UP_OLD</owner>"
                        + "<principal-type>org.jasig.portal.groups.IEntityGroup</principal-type>"
                        + "<principal><group>Old 3-2</group></principal><activity>VIEW</activity>"
                        + "<target permission-type=\"GRANT\"><literal>old</literal></target>"
                        + "</permission-set>");
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT COUNT(*) FROM UP_PERMISSION, UP_ENTITY_TYPE"
                                        + " WHERE OWNER = 'UP_OLD' AND TARGET = 'old'"
                                        + " AND PRINCIPAL_TYPE = ENTITY_TYPE_ID"
                                        + " AND ENTITY_TYPE_NAME ="
                                        + " 'org.apereo.portal.groups.IEntityGroup'")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
        }

        final int types = count("UP_ENTITY_TYPE");
        for (final String version : Arrays.asList("2-6", "3-2")) {
            importData(
                    "<entity-type script=\""
                            + jasig
                            + "import-entity-type_v"
                            + version
                            + ".crn\"><name> org.jasig.portal.security.IPerson\n</name>"
                            + "<desc-name>IPerson</desc-name></entity-type>");
        }
        assertEquals(types, count("UP_ENTITY_TYPE"));
    }

    /** The quickstart data repeats groups of the required data without their members. */
    @Test
    public void aGroupFileWithoutMembersKeepsTheOnesThatAreStored() throws Exception {
        importData(group("Kept Members", "first", "<literal>amy</literal>"));
        importData(group("Kept Members", "second", ""));
        assertEquals(
                Collections.singletonList("Kept Members second [amy]"), groups("kept members"));
    }

    @Test
    public void theGroupsThatThePortalKnowsHaveTheirIds() throws Exception {
        final Map<String, String> ids =
                Map.of("Everyone", "0", "All categories", "1", "Portal Administrators", "2");
        for (final Map.Entry<String, String> id : ids.entrySet()) {
            importData(group(id.getKey(), "fixed", ""));
            assertEquals(
                    List.of(id.getValue()),
                    column(
                            "SELECT GROUP_ID FROM UP_GROUP WHERE GROUP_NAME = '"
                                    + id.getKey()
                                    + "'"));
        }
    }

    @Test
    public void membershipsOfPortletGroupsAreImported() throws Exception {
        createCategory("Outer Category");
        createCategory("Inner Category");
        importData(membership("Outer Category", "<group>Inner Category</group>"));
        assertEquals(
                column("SELECT GROUP_ID FROM UP_GROUP WHERE GROUP_NAME = 'Inner Category'"),
                column(
                        "SELECT MEMBER_KEY FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = (SELECT"
                                + " GROUP_ID FROM UP_GROUP WHERE GROUP_NAME = 'Outer Category')"));
    }

    /** The members of a group can be portlets, by their fnames. */
    @Test
    public void portletsAreImportedAsMembers() throws Exception {
        createCategory("Channel Portlets");
        importData(portletType("RoundTripPortletType", "/WEB-INF/flows/round-trip/a.xml"));
        importData(portletDefinition("channel-member", "Channel Portlets", List.of(), List.of()));
        final List<String> portlet =
                column(
                        "SELECT PORTLET_DEF_ID FROM UP_PORTLET_DEF"
                                + " WHERE PORTLET_FNAME = 'channel-member'");
        assertEquals(1, portlet.size());

        final String file =
                group("Some Portlets", "x", "<channel>channel-member</channel>")
                        .replace(IPerson.class.getName(), IPortletDefinition.class.getName());
        importData(file);
        importData(membership("Some Portlets", "<channel>channel-member</channel>"));
        assertEquals(List.of("Some Portlets x " + portlet), groups("some portlets"));

        assertRefused(
                "The specified member was not found:  no-such-portlet",
                file.replace("channel-member", "no-such-portlet"));
    }

    /** Neither a file of members nor one of permissions can have another element there. */
    @Test
    public void anUnknownKindOfMemberIsRefused() throws Exception {
        importData(group("Known Kinds", "x", "<literal>amy</literal>"));
        for (final String file :
                List.of(
                        group("Known Kinds", "x", "<person>Everyone</person>"),
                        membership("Known Kinds", "<person>Everyone</person>"),
                        permissionSet("amy", "KINDS", "x", "GRANT")
                                .replace("literal>", "person>"))) {
            assertRefused("Unsupported element type:  person", file);
        }
        assertEquals(List.of("Known Kinds x [amy]"), groups("known kinds"));
    }

    /** The file is refused as a whole. */
    @Test
    public void aPermissionSetWithAMissingGroupStoresNothing() throws Exception {
        final String good = permissionSet("amy", "WHOLE", "first", "GRANT");
        assertRefused(
                "No group with the specified name was found:  No Such Group",
                good.replace(
                        "</permission-set>",
                        "<target permission-type=\"GRANT\"><group>No Such Group</group></target>"
                                + "</permission-set>"));
        final String rows = "SELECT TARGET FROM UP_PERMISSION WHERE ACTIVITY = 'WHOLE'";
        assertEquals(List.of(), column(rows));
        importData(good);
        assertEquals(List.of("first"), column(rows));
    }

    @Test
    public void aFileNamesWhatIsMissing() throws Exception {
        final String permissions = permissionSet("amy", "MISSING", "x", "GRANT");
        assertRefused(
                "There is no group or literal in the element 'principal'",
                permissions.replaceAll("<principal>.*</principal>", ""));
        assertRefused(
                "There is no group or literal in the element 'target'",
                permissions.replaceAll("<literal>x</literal>", ""));
        assertRefused(
                "There is no entity type 'no.such.Type'",
                permissions.replace("org.apereo.portal.security.IPerson", "no.such.Type"));

        assertRefused(
                "Can't import a profile of the user 'nobody-here', who doesn't exist",
                profile("nobody-here", "missing", "MissingA", "MissingA"));
        execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8810, 'missingstylesheet')");
        importData(stylesheetDescriptor("MissingA", "classpath:/layout/missing-a.xsl"));
        assertRefused(
                "There is no stylesheet 'MissingB'",
                profile("missingstylesheet", "missing", "MissingA", "MissingB"));
        assertEquals(
                List.of(), column("SELECT PROFILE_ID FROM UP_USER_PROFILE WHERE USER_ID = 8810"));
    }

    private static void assertRefused(String message, String file) {
        final Throwable refused = assertThrows(RuntimeException.class, () -> importData(file));
        assertEquals(message, NestedExceptionUtils.getMostSpecificCause(refused).getMessage());
    }

    @Test
    public void onlyIncludedUsersAreExportedAsMembers() throws Exception {
        importData(group("Some Members", "x", "<literal>amy</literal><literal>bob</literal>"));
        final PropertiesFilesIsIncludedUser included =
                context.getBean(PropertiesFilesIsIncludedUser.class);
        included.setUserNames(Collections.singleton("bob"));
        try {
            final String exported = exported("Some Members");
            assertTrue(exported.contains("<literal>bob</literal>"), exported);
            assertFalse(exported.contains("amy"), exported);
        } finally {
            included.setUserNames(Collections.singleton("*"));
        }
    }

    /** The other activities have a permission for each target. */
    @Test
    public void aPrincipalHasOneMaxInactive() throws Exception {
        for (final String target : List.of("100", "200")) {
            for (final String activity : List.of("MAX_INACTIVE", "OTHER")) {
                importData(
                        "<permission-set"
                                + " script=\"classpath://org/apereo/portal/io/import-permission_set_v5-0.crn\">"
                                + "<owner>UP_IDLE</owner>"
                                + "<principal-type>org.apereo.portal.security.IPerson</principal-type>"
                                + "<principal><literal>amy</literal></principal><activity>"
                                + activity
                                + "</activity><target permission-type=\"GRANT\"><literal>"
                                + target
                                + "</literal></target></permission-set>");
            }
        }
        final String targets =
                "SELECT TARGET FROM UP_PERMISSION WHERE OWNER = 'UP_IDLE' AND ACTIVITY = '%s'"
                        + " ORDER BY TARGET";
        assertEquals(List.of("200"), column(String.format(targets, "MAX_INACTIVE")));
        assertEquals(List.of("100", "200"), column(String.format(targets, "OTHER")));
    }

    /** The files of the portlets have who may subscribe to them. */
    @Test
    public void aPermissionSetIsExportedWithoutPortlets() throws Exception {
        for (final String target : List.of("PORTLET_ID.7", "all")) {
            execute(
                    "INSERT INTO UP_PERMISSION (OWNER, PRINCIPAL_TYPE, PRINCIPAL_KEY, ACTIVITY,"
                            + " TARGET, PERMISSION_TYPE) VALUES ('UP_SUB', 2, 'amy', 'SUBSCRIBE', '"
                            + target
                            + "', 'GRANT')");
        }
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        assertTrue(
                context.getBean(IPortalDataHandlerService.class)
                        .exportData(
                                "permission-set",
                                "UP_SUB|" + IPerson.class.getName() + "|amy|SUBSCRIBE|2",
                                directory));
        final File file = new File(directory, "amy__SUBSCRIBE__UP_SUB.permission-set.xml");
        final String exported = Files.readString(file.toPath());
        assertTrue(exported.contains("<literal>all</literal>"), exported);
        assertFalse(exported.contains("PORTLET_ID"), exported);
    }

    @Test
    public void aProfileHasTheParametersOfItsStylesheets() throws Exception {
        execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8870, 'parameters')");
        importStylesheetsWithParameter("PStructure", "PTheme", "PDefault");
        final String file =
                profile("parameters", "p", "PStructure", "PTheme")
                        .replace(
                                "<structure name=\"PStructure\"/>",
                                stylesheet("structure", "PStructure", "s1"))
                        .replace("<theme name=\"PTheme\"/>", stylesheet("theme", "PTheme", "t1"));
        importData(file);
        final String exported = exportToFile("profile", "parameters|p").replaceAll(">\\s+<", "><");
        assertTrue(exported.contains(stylesheet("structure", "PStructure", "s1")), exported);
        assertTrue(exported.contains(stylesheet("theme", "PTheme", "t1")), exported);

        final ProfileImporter importer = context.getBean(ProfileImporter.class);
        importer.setForceDefaultTheme("true");
        importer.setDefaultThemeName("PDefault");
        try {
            importData(profile("parameters", "forced", "PStructure", "PTheme"));
        } finally {
            importer.setForceDefaultTheme("false");
        }
        final String forced = exportToFile("profile", "parameters|forced");
        assertTrue(forced.contains("<structure name=\"PStructure\""), forced);
        assertTrue(forced.contains("<theme name=\"PDefault\""), forced);
    }

    private static void importStylesheetsWithParameter(String... names) {
        for (final String name : names) {
            importData(
                    stylesheetDescriptor(name, "classpath:/layout/" + name + ".xsl")
                            .replace(
                                    "</uri>",
                                    "</uri><stylesheet-parameter><name>size</name>"
                                            + "<default-value>none</default-value>"
                                            + "<scope>PERSISTENT</scope></stylesheet-parameter>"));
        }
    }

    private static String stylesheet(String kind, String name, String size) {
        return "<"
                + kind
                + " name=\""
                + name
                + "\"><parameter><name>size</name><value>"
                + size
                + "</value></parameter></"
                + kind
                + ">";
    }

    private static String membership(String parent, String members) {
        return "<membership script=\"classpath://org/jasig/portal/io/import-membership_v2-6.crn\">"
                + "<parent>"
                + parent
                + "</parent><child>"
                + members
                + "</child></membership>";
    }

    private static List<String> column(String query) throws SQLException {
        final List<String> values = new ArrayList<>();
        try (Statement statement = database.createStatement();
                ResultSet rows = statement.executeQuery(query)) {
            while (rows.next()) {
                values.add(rows.getString(1));
            }
        }
        return values;
    }

    /** Files of new tenants still have the format of uPortal 2.6. */
    @Test
    public void aMembershipFileAddsMembers() throws Exception {
        importData(group("Acme Administrators", "tenant", ""));
        importData(group("Tenant Administrators", "all", "<literal>amy</literal>"));
        final String file = "membership/Administrators__Tenant_Administrators.membership.xml";
        importData(tenantFile(file));
        importData(
                "<membership script=\"classpath://org/jasig/portal/io/import-membership_v2-6.crn\">"
                        + "<parent>Tenant Administrators</parent>"
                        + "<child><literal>bob</literal></child></membership>");

        final String tenantGroup;
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT GROUP_ID FROM UP_GROUP"
                                        + " WHERE GROUP_NAME = 'Acme Administrators'")) {
            assertTrue(rows.next());
            tenantGroup = rows.getString(1);
        }
        assertEquals(
                Collections.singletonList(
                        "Tenant Administrators all "
                                + new TreeSet<>(Arrays.asList("amy", "bob", tenantGroup))),
                groups("tenant administrators"));

        final Throwable refused =
                assertThrows(
                        RuntimeException.class,
                        () ->
                                importData(
                                        tenantFile(file)
                                                .replace("Tenant Administrators", "No group")));
        assertEquals(
                "Unable to find group with name No group",
                NestedExceptionUtils.getMostSpecificCause(refused).getMessage());
    }

    /** uPortal 2.6 wrote a file for each permission. */
    @Test
    public void aPermissionFileAddsOrChangesOnePermission() throws Exception {
        importData(group("Old Permission", "old", ""));
        final String file =
                "<permission script=\"classpath://org/jasig/portal/io/import-permission_v2-6.crn\">"
                        + "<owner>UP_OLD_26</owner>"
                        + "<principal-type>org.jasig.portal.groups.IEntityGroup</principal-type>"
                        + "<principal><group>Old Permission</group></principal>"
                        + "<activity>VIEW</activity><target><literal>a &amp; 'b'</literal></target>"
                        + "<permission-type>GRANT</permission-type></permission>";
        importData(file);
        assertEquals(
                Collections.singletonList("VIEW a & 'b' GRANT Old Permission"), permissionsOf26());

        importData(file.replace("GRANT", "DENY"));
        assertEquals(
                Collections.singletonList("VIEW a & 'b' DENY Old Permission"), permissionsOf26());
    }

    private static List<String> permissionsOf26() throws SQLException {
        final List<String> permissions = new ArrayList<>();
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT ACTIVITY, TARGET, PERMISSION_TYPE, PRINCIPAL_KEY, GROUP_ID,"
                                        + " GROUP_NAME FROM UP_PERMISSION, UP_GROUP"
                                        + " WHERE OWNER = 'UP_OLD_26'"
                                        + " AND GROUP_NAME = 'Old Permission'"
                                        + " AND PRINCIPAL_TYPE = 3")) {
            while (rows.next()) {
                assertEquals("local." + rows.getString(5), rows.getString(4));
                permissions.add(
                        rows.getString(1)
                                + " "
                                + rows.getString(2)
                                + " "
                                + rows.getString(3)
                                + " "
                                + rows.getString(6));
            }
        }
        return permissions;
    }

    /** The texts of the file can have any characters. */
    @Test
    public void aPagsFileIsImported() throws Exception {
        importData(
                tenantFile("pags-group/Members.pags-group.xml")
                        .replace("Acme Members", "Child $1 \"q\""));
        importData(
                tenantFile("pags-group/Members.pags-group.xml")
                        .replace("<test-value>", "<test-value>a \\ \"b\" $c &lt;d&gt; ")
                        .replace(
                                "</pags-group>",
                                "<members><member-name>Child $1 \"q\"</member-name></members>"
                                        + "</pags-group>"));
        try (Statement statement = database.createStatement()) {
            try (ResultSet tests =
                    statement.executeQuery(
                            "SELECT T.ATTRIBUTE_NAME, T.TESTER_CLASS, T.TEST_VALUE"
                                    + " FROM UP_PAGS_TEST T"
                                    + " JOIN UP_PAGS_TEST_GROUP TG"
                                    + " ON T.PAGS_TEST_GROUP_ID = TG.PAGS_TEST_GROUP_ID"
                                    + " JOIN UP_PAGS_GROUP G ON TG.PAGS_GROUP_ID = G.PAGS_GROUP_ID"
                                    + " WHERE G.NAME = 'Acme Members'")) {
                assertTrue(tests.next());
                assertEquals("tenantOrg", tests.getString(1));
                assertEquals(
                        "org.apereo.portal.groups.pags.testers.StringEqualsIgnoreCaseTester",
                        tests.getString(2));
                assertEquals("a \\ \"b\" $c <d> Acme", tests.getString(3));
                assertFalse(tests.next());
            }
            try (ResultSet members =
                    statement.executeQuery(
                            "SELECT C.NAME FROM UP_PAGS_GROUP G"
                                    + " JOIN UP_PAGS_GROUP_MEMBERS M"
                                    + " ON M.PAGS_GROUP_ID = G.PAGS_GROUP_ID"
                                    + " JOIN UP_PAGS_GROUP C"
                                    + " ON M.PAGS_GROUP_MEMBER_ID = C.PAGS_GROUP_ID"
                                    + " WHERE G.NAME = 'Acme Members'")) {
                assertTrue(members.next());
                assertEquals("Child $1 \"q\"", members.getString(1));
                assertFalse(members.next());
            }
        }
    }

    /** A file that the portal imports for each new tenant */
    private static String tenantFile(String name) throws IOException {
        try (InputStream file =
                RootContextImportExportTest.class.getResourceAsStream(
                        "/org/apereo/portal/tenants/sampledata/" + name)) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("${tenant.name}", "Acme")
                    .replace("${tenant.attributesMap['tenantOrg']}", "Acme");
        }
    }

    private static int count(String table) throws SQLException {
        try (Statement statement = database.createStatement();
                ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }

    @Test
    public void aDeletedUserIsGone() throws Exception {
        createUser("leaver");
        final IPortalDataHandlerService data = context.getBean(IPortalDataHandlerService.class);
        final ILocalAccountDao accounts = context.getBean(ILocalAccountDao.class);
        final IUserIdentityStore users = context.getBean(IUserIdentityStore.class);
        assertNotNull(accounts.getPerson("leaver"));
        assertNotNull(users.getPortalUserId("leaver"));

        assertTrue(data.deleteData("user", "leaver"));

        assertNull(accounts.getPerson("leaver"));
        assertNull(users.getPortalUserId("leaver"));
        assertFalse(data.deleteData("user", "leaver"));
    }

    /** Whether a name in another case is the same user depends on the database. */
    @Test
    public void theNameOfAUserHasTheCaseRulesOfTheDatabase() throws Exception {
        createUser("leaver-case");
        final IPortalDataHandlerService data = context.getBean(IPortalDataHandlerService.class);
        final IUserIdentityStore users = context.getBean(IUserIdentityStore.class);
        final boolean sameUser = users.getPortalUserId("LEAVER-CASE") != null;

        assertEquals(sameUser, data.deleteData("user", "LEAVER-CASE"));

        assertEquals(sameUser, users.getPortalUserId("leaver-case") == null);
        assertEquals(
                sameUser, context.getBean(ILocalAccountDao.class).getPerson("leaver-case") == null);
        assertEquals(!sameUser, data.deleteData("user", "leaver-case"));
    }

    @Test
    public void theUsersThatThePortalNeedsCannotBeDeleted() throws Exception {
        final IPortalDataHandlerService data = context.getBean(IPortalDataHandlerService.class);
        final IUserIdentityStore users = context.getBean(IUserIdentityStore.class);
        for (final String name : List.of("guest", "system")) {
            createUser(name);
            assertThrows(InvalidInputException.class, () -> data.deleteData("user", name));
            if (users.getPortalUserId(name.toUpperCase(Locale.ROOT)) != null) {
                assertThrows(
                        InvalidInputException.class,
                        () -> data.deleteData("user", name.toUpperCase(Locale.ROOT)));
            }
            assertNotNull(users.getPortalUserId(name));
        }
    }

    @Test
    public void aPermissionOwnerCannotBeDeleted() {
        final IPortalDataHandlerService data = context.getBean(IPortalDataHandlerService.class);
        assertThrows(
                InvalidInputException.class, () -> data.deleteData("permission-owner", "UP_USERS"));
    }

    /**
     * The portal can't delete a fragment, so the owner stays when the tenant is removed. The report
     * says so. The contact is a person, and stays too.
     */
    @Test
    public void removingATenantKeepsTheOwnerOfItsFragmentAndItsContact() throws Exception {
        createUser("rt-tenant-lo");
        createUser("rt-contact");
        importData(
                "<fragment-definition"
                        + " script=\"classpath://org/jasig/portal/io/import-fragment-definition_v3-1.crn\"><dlm:fragment"
                        + " xmlns:dlm=\"http://org.jasig.portal.layout.dlm.config\" name=\"rt-tenant\""
                        + " ownerID=\"rt-tenant-lo\" precedence=\"80\"/></fragment-definition>");
        final IPortalDataHandlerService data = context.getBean(IPortalDataHandlerService.class);
        final InvalidInputException refused =
                assertThrows(
                        InvalidInputException.class, () -> data.deleteData("user", "rt-tenant-lo"));
        assertEquals("The user rt-tenant-lo owns the fragment rt-tenant", refused.getMessage());
        final ITenant tenant = mock(ITenant.class);
        when(tenant.getName()).thenReturn("RT Tenant");
        when(tenant.getFname()).thenReturn("rt-tenant");
        when(tenant.getAttributesMap()).thenReturn(Map.of("adminContactUsername", "rt-contact"));

        startRequest("admin", false);
        final TenantOperationResponse report;
        try {
            report = tenantListener(TemplateDataTenantOperationsListener.class).onDelete(tenant);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }

        assertEquals(TenantOperationResponse.Result.FAIL, report.getResult());
        assertEquals(1, report.getMessages().size());
        assertTrue(
                report.getMessages().get(0).contains("rt-tenant-lo"), report.getMessages().get(0));
        final IUserIdentityStore users = context.getBean(IUserIdentityStore.class);
        assertNotNull(users.getPortalUserId("rt-tenant-lo"));
        assertNotNull(users.getPortalUserId("rt-contact"));
    }

    private static <T> T tenantListener(Class<T> type) {
        return ((List<?>) context.getBean("tenantOperationsListeners"))
                .stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    /**
     * A portlet type goes in and is exported, a second import changes its URI, and the first file
     * imported again puts the first URI back. The URI is a value a real type carries.
     */
    @Test
    public void aPortletTypeExportedFileReimports() throws Exception {
        importData(portletType("RoundTripType", "https://example.org/round-trip-a"));
        exportedFileReimports(
                "portlet-type",
                portletTypeId("RoundTripType"),
                portletType("RoundTripType", "https://example.org/round-trip-b"),
                "https://example.org/round-trip-a",
                "https://example.org/round-trip-b");
    }

    /** A portlet type is exported by its numeric id, which the import generates. */
    private static String portletTypeId(String name) {
        return Integer.toString(
                context.getBean(IPortletTypeRegistry.class).getPortletType(name).getId());
    }

    /**
     * The entity type import adds a type that is not registered yet, and leaves an already
     * registered one alone: it adds missing types only. So the first import writes the description,
     * and a second import of the same class with another description does not change it.
     */
    @Test
    public void anEntityTypeImportAddsAMissingTypeAndLeavesAnExistingOne() throws Exception {
        final String className = "org.apereo.portal.security.provider.PersonImpl";
        importData(entityType(className, "FirstEntityDescription"));
        final String afterFirst = exportToFile("entity-type", className);
        assertTrue(afterFirst.contains("FirstEntityDescription"), afterFirst);

        importData(entityType(className, "SecondEntityDescription"));
        final String afterSecond = exportToFile("entity-type", className);
        assertTrue(afterSecond.contains("FirstEntityDescription"), afterSecond);
        assertFalse(afterSecond.contains("SecondEntityDescription"), afterSecond);
    }

    private static String entityType(String className, String descName) {
        return "<entity-type"
                + " script=\"classpath://org/jasig/portal/io/import-entity-type_v3-2.crn\"><name>"
                + className
                + "</name><desc-name>"
                + descName
                + "</desc-name></entity-type>";
    }

    /**
     * A permission for one target goes in as a grant and is exported, a second import flips that
     * target to deny, and the first file imported again puts the grant back. The import adds
     * targets rather than replacing the set, but it does replace a target's grant or deny, which is
     * what this checks.
     */
    @Test
    public void aPermissionSetExportedFileReimports() throws Exception {
        importData(permissionSet("admin", "ROUND_TRIP_ACTIVITY", "round-trip-target", "GRANT"));
        final String id =
                "UP_SYSTEM|org.apereo.portal.security.IPerson|admin|ROUND_TRIP_ACTIVITY|2";
        exportedFileReimports(
                "permission-set",
                id,
                permissionSet("admin", "ROUND_TRIP_ACTIVITY", "round-trip-target", "DENY"),
                "GRANT",
                "DENY");
    }

    /**
     * A portlet definition goes in with a category, two subscribe groups, two parameters and two
     * preferences, and is exported. A second import moves it to another category and drops one
     * group and one preference; the export follows. The first file imported again restores the
     * category, the dropped group and the dropped preference, and the export matches the first
     * file.
     */
    @Test
    public void aPortletDefinitionExportedFileReimports() throws Exception {
        importData(portletType("RoundTripPortletType", "https://example.org/rt-portlet-type"));
        createCategory("RT Category One");
        createCategory("RT Category Two");
        importData(group("RT Group A", "a", "<literal>amy</literal>"));
        importData(group("RT Group B", "b", "<literal>bob</literal>"));

        importData(
                portletDefinition(
                        "round-trip-portlet",
                        "RT Category One",
                        Arrays.asList("RT Group A", "RT Group B"),
                        Arrays.asList("keep-preference", "drop-preference")));
        final String first = exportToFile("portlet-definition", "round-trip-portlet");
        assertTrue(first.contains("RT Category One"), first);
        assertTrue(first.contains("RT Group A"), first);
        assertTrue(first.contains("RT Group B"), first);
        assertTrue(first.contains("keep-preference"), first);
        assertTrue(first.contains("drop-preference"), first);
        assertTrue(first.contains("showTitle"), first);
        assertTrue(first.contains("editable"), first);

        // A second import moves the portlet to the other category and drops one group and one
        // preference.
        importData(
                portletDefinition(
                        "round-trip-portlet",
                        "RT Category Two",
                        Arrays.asList("RT Group A"),
                        Arrays.asList("keep-preference")));
        final String afterB = exportToFile("portlet-definition", "round-trip-portlet");
        assertNotEquals(first, afterB);
        assertTrue(afterB.contains("RT Category Two"), afterB);
        assertFalse(afterB.contains("RT Category One"), afterB);
        assertFalse(afterB.contains("RT Group B"), afterB);
        assertFalse(afterB.contains("drop-preference"), afterB);

        // The first file imported again restores the category, the group and the preference.
        importData(first);
        assertEquals(first, exportToFile("portlet-definition", "round-trip-portlet"));
    }

    /** A category is a group of portlet definitions; the import looks it up by name. */
    private static void createCategory(String name) {
        new TransactionTemplate(
                        context.getBean("transactionManager", PlatformTransactionManager.class))
                .executeWithoutResult(
                        status -> {
                            final IEntityGroup category =
                                    GroupService.newGroup(IPortletDefinition.class);
                            category.setCreatorID("system");
                            category.setName(name);
                            category.update();
                        });
    }

    private static String portletDefinition(
            String fname, String category, List<String> groups, List<String> preferences) {
        final StringBuilder xml =
                new StringBuilder(
                        "<portlet-definition"
                                + " xmlns=\"https://source.jasig.org/schemas/uportal/io/portlet-definition\""
                                + " xmlns:up=\"https://source.jasig.org/schemas/uportal\""
                                + " version=\"5.0\"><title>Round Trip Portlet</title><name>Portlet "
                                + fname
                                + "</name><fname>"
                                + fname
                                + "</fname><type>RoundTripPortletType</type><timeout>5000</timeout>"
                                + "<portlet-descriptor><up:webAppName>/round-trip</up:webAppName>"
                                + "<up:portletName>RoundTripPortlet</up:portletName></portlet-descriptor>");
        xml.append("<category>").append(category).append("</category>");
        for (String g : groups) {
            xml.append("<group>").append(g).append("</group>");
        }
        xml.append("<parameter><name>showTitle</name><value>true</value></parameter>");
        xml.append("<parameter><name>editable</name><value>false</value></parameter>");
        for (String preference : preferences) {
            xml.append("<portlet-preference><name>")
                    .append(preference)
                    .append(
                            "</name><readOnly>false</readOnly><value>a"
                                    + " value</value></portlet-preference>");
        }
        return xml.append("</portlet-definition>").toString();
    }

    /**
     * Without a lifecycle a portlet is published now, and with an empty one it is only created.
     * Dates in the future stay, and the portlet has the state of the last date that has passed.
     */
    @Test
    public void aPortletHasTheLifecycleOfItsFile() throws Exception {
        importData(portletType("RTLayoutPortletType", "https://example.org/rt-layout-type"));
        final Date before = Date.from(Instant.now().minusSeconds(2));
        assertEquals(List.of("PUBLISHED system"), lifecycle("lc-none", null, before));
        assertEquals(List.of("CREATED system"), lifecycle("lc-empty", "", before));
        assertEquals(
                List.of("APPROVED system 2020-01-02T03:04:05Z"),
                lifecycle("lc-approved", lifecycleEntry("approved", 2020), before));
        assertEquals(
                List.of(
                        "APPROVED system 2020-01-02T03:04:05Z",
                        "PUBLISHED system 2021-01-02T03:04:05Z",
                        "EXPIRED system 2999-01-02T03:04:05Z"),
                lifecycle(
                        "lc-all",
                        lifecycleEntry("EXPIRED", 2999)
                                + lifecycleEntry("published", 2021)
                                + lifecycleEntry("APPROVED", 2020),
                        before));
        assertEquals(
                List.of(
                        "APPROVED system 2998-01-02T03:04:05Z",
                        "PUBLISHED system 2999-01-02T03:04:05Z"),
                lifecycle(
                        "lc-future",
                        lifecycleEntry("APPROVED", 2998) + lifecycleEntry("PUBLISHED", 2999),
                        before));
        // Being published doesn't add an approval, also for a portlet that has one
        assertEquals(
                List.of("PUBLISHED system 2021-01-02T03:04:05Z"),
                lifecycle("lc-all", lifecycleEntry("PUBLISHED", 2021), before));
        assertEquals(PortletLifecycleState.CREATED, stateOf("lc-empty"));
        assertEquals(PortletLifecycleState.APPROVED, stateOf("lc-approved"));
        assertEquals(PortletLifecycleState.PUBLISHED, stateOf("lc-all"));

        // An update without a lifecycle publishes the portlet
        assertEquals(List.of("PUBLISHED system"), lifecycle("lc-approved", null, before));
    }

    private static String lifecycleEntry(String name, int year) {
        return "<entry name=\"" + name + "\">" + year + "-01-02T03:04:05.000Z</entry>";
    }

    private static PortletLifecycleState stateOf(String fname) {
        return context.getBean(IPortletDefinitionDao.class)
                .getPortletDefinitionByFname(fname)
                .getLifecycleState();
    }

    /** Imports a portlet and returns its states, without the date if it is after {@code start}. */
    private static List<String> lifecycle(String fname, String entries, Date start) {
        final String portlet = layoutPortlet(fname);
        importData(
                entries == null
                        ? portlet
                        : portlet.replace(
                                "</portlet-descriptor>",
                                "</portlet-descriptor><lifecycle>" + entries + "</lifecycle>"));
        final List<String> states = new ArrayList<>();
        for (final IPortletLifecycleEntry entry :
                context.getBean(IPortletDefinitionDao.class)
                        .getPortletDefinitionByFname(fname)
                        .getLifecycle()) {
            final boolean now = entry.getDate().after(start) && !entry.getDate().after(new Date());
            states.add(
                    entry.getLifecycleState()
                            + (entry.getUserId() == 0 ? " system" : " " + entry.getUserId())
                            + (now ? "" : " " + entry.getDate().toInstant()));
        }
        return states;
    }

    /** The import replaces the groups that may browse and the ones that may subscribe. */
    @Test
    public void aPortletHasThePermissionsOfItsFile() throws Exception {
        importData(portletType("RTLayoutPortletType", "https://example.org/rt-layout-type"));
        for (final String name : List.of("PP Admins", "PP Teachers", "PP Students")) {
            importData(group(name, "pp", ""));
        }
        final String portlet = layoutPortlet("pp-portlet");
        importData(
                withPermissions(
                        portlet,
                        List.of("PP Admins", "PP Teachers"),
                        "BROWSE",
                        List.of("PP Admins", "PP Teachers", "PP Students")));
        assertEquals(
                List.of(
                        "BROWSE PP Admins",
                        "BROWSE PP Students",
                        "BROWSE PP Teachers",
                        "SUBSCRIBE PP Admins",
                        "SUBSCRIBE PP Teachers"),
                permissionsOf("pp-portlet"));

        importData(
                withPermissions(portlet, List.of("PP Students"), "BROWSE", List.of("PP Admins")));
        assertEquals(
                List.of("BROWSE PP Admins", "SUBSCRIBE PP Students"), permissionsOf("pp-portlet"));

        for (final String wrong :
                List.of(
                        withPermissions(portlet, List.of("PP Nobody"), "BROWSE", List.of()),
                        withPermissions(portlet, List.of(), "JUGGLE", List.of()),
                        portlet.replace(
                                "</portlet-descriptor>",
                                "</portlet-descriptor><category>PP Nowhere</category>"))) {
            final Throwable refused = assertThrows(RuntimeException.class, () -> importData(wrong));
            final Throwable cause = NestedExceptionUtils.getMostSpecificCause(refused);
            assertTrue(cause instanceof IllegalArgumentException, cause.toString());
        }
        assertEquals(
                List.of("BROWSE PP Admins", "SUBSCRIBE PP Students"), permissionsOf("pp-portlet"));
    }

    private static String withPermissions(
            String portlet, List<String> subscribers, String activity, List<String> members) {
        final StringBuilder xml = new StringBuilder("</portlet-descriptor>");
        subscribers.forEach(group -> xml.append("<group>").append(group).append("</group>"));
        xml.append("<permissions><permission system=\"UP_PORTLET_SUBSCRIBE\" activity=\"")
                .append(activity)
                .append("\">");
        members.forEach(group -> xml.append("<group>").append(group).append("</group>"));
        xml.append("</permission></permissions>");
        return portlet.replace("</portlet-descriptor>", xml.toString());
    }

    private static List<String> permissionsOf(String fname) throws SQLException {
        final String id =
                context.getBean(IPortletDefinitionDao.class)
                        .getPortletDefinitionByFname(fname)
                        .getPortletDefinitionId()
                        .getStringId();
        final List<String> permissions = new ArrayList<>();
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT ACTIVITY, PRINCIPAL_KEY FROM UP_PERMISSION WHERE TARGET ="
                                        + " 'PORTLET_ID."
                                        + id
                                        + "' AND PERMISSION_TYPE = 'GRANT'")) {
            while (rows.next()) {
                permissions.add(
                        rows.getString(1)
                                + " "
                                + GroupService.findGroup(rows.getString(2)).getName());
            }
        }
        Collections.sort(permissions);
        return permissions;
    }

    /** A channel of uPortal 3 that is no portlet doesn't stop the import. */
    @Test
    public void aChannelThatIsNoPortletIsLeftOut() throws Exception {
        importData(portletType("RTLayoutPortletType", "https://example.org/rt-layout-type"));
        importData(
                layoutPortlet("old-channel")
                        .replace(
                                "<up:webAppName>/rt-layout</up:webAppName><up:portletName>old-channel",
                                "<up:isFramework>true</up:isFramework>"
                                        + "<up:portletName>UPGRADED_CHANNEL_IS_NOT_A_PORTLET"));
        assertNull(
                context.getBean(IPortletDefinitionDao.class)
                        .getPortletDefinitionByFname("old-channel"));
    }

    /**
     * A profile goes in for a user naming one theme and is exported, a second import names another
     * theme, and the first file imported again puts the first theme back. The user and the three
     * stylesheets are created first.
     */
    @Test
    public void aProfileExportedFileReimports() throws Exception {
        execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8800, 'rtprofileuser')");
        importData(stylesheetDescriptor("RTProfileStructure", "classpath:/layout/structure.xsl"));
        importData(stylesheetDescriptor("RTProfileThemeA", "classpath:/layout/theme-a.xsl"));
        importData(stylesheetDescriptor("RTProfileThemeB", "classpath:/layout/theme-b.xsl"));
        importData(profile("rtprofileuser", "roundtrip", "RTProfileStructure", "RTProfileThemeA"));

        exportedFileReimports(
                "profile",
                "rtprofileuser|roundtrip",
                profile("rtprofileuser", "roundtrip", "RTProfileStructure", "RTProfileThemeB"),
                "RTProfileThemeA",
                "RTProfileThemeB");
    }

    private static String stylesheetDescriptor(String name, String uri) {
        return "<stylesheet-descriptor"
                + " xmlns=\"https://source.jasig.org/schemas/uportal/io/stylesheet-descriptor\""
                + " version=\"4.0\"><name>"
                + name
                + "</name><description>a stylesheet for the round-trip test</description><uri>"
                + uri
                + "</uri></stylesheet-descriptor>";
    }

    private static String profile(String username, String fname, String structure, String theme) {
        return "<profile script=\"classpath://org/jasig/portal/io/import-profile_v3-2.crn\""
                + " username=\""
                + username
                + "\"><name>Round Trip</name><fname>"
                + fname
                + "</fname><description>a profile for the round-trip test</description>"
                + "<structure name=\""
                + structure
                + "\"/><theme name=\""
                + theme
                + "\"/></profile>";
    }

    @Test
    public void aMissingDescriptionIsNotExportedAsAWord() throws Exception {
        importData(group("Undescribed", "x", "<literal>amy</literal>"));
        execute("UPDATE UP_GROUP SET DESCRIPTION = NULL WHERE GROUP_NAME = 'Undescribed'");
        final String group = exported("Undescribed");
        assertTrue(group.contains("<description/>"), group);

        execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8899, 'undescribed')");
        importData(stylesheetDescriptor("RTUndescribed", "classpath:/layout/structure.xsl"));
        importData(profile("undescribed", "plain", "RTUndescribed", "RTUndescribed"));
        execute("UPDATE UP_USER_PROFILE SET DESCRIPTION = NULL WHERE USER_ID = 8899");
        final String profile = exportToFile("profile", "undescribed|plain");
        assertTrue(profile.contains("<description/>"), profile);

        // The second is what an older export wrote
        for (final String description :
                List.of("<description/>", "<description>null</description>")) {
            importData(group.replace("<description/>", description));
            importData(profile.replace("<description/>", description));
            assertEquals(group, exported("Undescribed"));
            assertEquals(profile, exportToFile("profile", "undescribed|plain"));
        }
    }

    /**
     * A user's layout of one tab with two columns and a portlet in each is exported, a second
     * import swaps the two portlets between the columns, and the first file imported again puts the
     * first order back. The columns are read as XML, so the check is which portlet is in which
     * column, not only the order of two names in the text. The user, that user's default profile,
     * the portlet type and the two portlets are created first.
     */
    @Test
    public void aLayoutExportedFileReimports() throws Exception {
        execute("INSERT INTO UP_USER (USER_ID, USER_NAME) VALUES (8801, 'rtlayoutuser')");
        importData(stylesheetDescriptor("RTLayoutStructure", "classpath:/layout/structure.xsl"));
        importData(stylesheetDescriptor("RTLayoutTheme", "classpath:/layout/theme.xsl"));
        importData(profile("rtlayoutuser", "default", "RTLayoutStructure", "RTLayoutTheme"));
        importData(portletType("RTLayoutPortletType", "https://example.org/rt-layout-type"));
        importData(layoutPortlet("rt-layout-one"));
        importData(layoutPortlet("rt-layout-two"));

        importData(layout("rtlayoutuser", "rt-layout-one", "rt-layout-two"));
        final String first = exportToFile("layout", "rtlayoutuser");
        assertTrue(first.contains("RT Tab"), first);
        assertEquals(
                Arrays.asList(
                        Collections.singletonList("rt-layout-one"),
                        Collections.singletonList("rt-layout-two")),
                columns(first));

        // A second import swaps the two portlets between the columns.
        importData(layout("rtlayoutuser", "rt-layout-two", "rt-layout-one"));
        final String swapped = exportToFile("layout", "rtlayoutuser");
        assertNotEquals(first, swapped);
        assertEquals(
                Arrays.asList(
                        Collections.singletonList("rt-layout-two"),
                        Collections.singletonList("rt-layout-one")),
                columns(swapped));

        // The first file imported again puts the first order back.
        importData(first);
        assertEquals(first, exportToFile("layout", "rtlayoutuser"));
    }

    private static String layoutPortlet(String fname) {
        return "<portlet-definition"
                + " xmlns=\"https://source.jasig.org/schemas/uportal/io/portlet-definition\""
                + " xmlns:up=\"https://source.jasig.org/schemas/uportal\" version=\"5.0\"><title>"
                + fname
                + "</title><name>"
                + fname
                + "</name><fname>"
                + fname
                + "</fname><type>RTLayoutPortletType</type><timeout>5000</timeout>"
                + "<portlet-descriptor><up:webAppName>/rt-layout</up:webAppName>"
                + "<up:portletName>"
                + fname
                + "</up:portletName></portlet-descriptor></portlet-definition>";
    }

    private static String layout(
            String username, String firstColumnPortlet, String secondColumnPortlet) {
        return "<layout xmlns:dlm=\"http://www.uportal.org/layout/dlm\""
                + " script=\"classpath://org/jasig/portal/io/import-layout_v3-2.crn\" username=\""
                + username
                + "\"><folder hidden=\"false\" immutable=\"false\" name=\"Root folder\""
                + " type=\"root\" unremovable=\"true\"><folder hidden=\"false\" immutable=\"false\""
                + " name=\"RT Tab\" type=\"regular\" unremovable=\"false\"><folder hidden=\"false\""
                + " immutable=\"false\" name=\"Column\" type=\"regular\""
                + " unremovable=\"false\"><channel fname=\""
                + firstColumnPortlet
                + "\" unremovable=\"false\" hidden=\"false\" immutable=\"false\"/></folder><folder"
                + " hidden=\"false\" immutable=\"false\" name=\"Column\" type=\"regular\""
                + " unremovable=\"false\"><channel fname=\""
                + secondColumnPortlet
                + "\" unremovable=\"false\" hidden=\"false\""
                + " immutable=\"false\"/></folder></folder></folder></layout>";
    }

    private static String permissionSet(
            String principal, String activity, String target, String permissionType) {
        return "<permission-set"
                + " script=\"classpath://org/apereo/portal/io/import-permission_set_v5-0.crn\">"
                + "<owner>UP_SYSTEM</owner>"
                + "<principal-type>org.apereo.portal.security.IPerson</principal-type>"
                + "<principal><literal>"
                + principal
                + "</literal></principal><activity>"
                + activity
                + "</activity><target permission-type=\""
                + permissionType
                + "\"><literal>"
                + target
                + "</literal></target></permission-set>";
    }

    private static String portletType(String name, String uri) {
        return "<portlet-type xmlns=\"https://source.jasig.org/schemas/uportal/io/portlet-type\""
                + " version=\"4.0\"><name>"
                + name
                + "</name><description>a type for the round-trip test</description><uri>"
                + uri
                + "</uri></portlet-type>";
    }

    private static String exportToFile(String typeId, String dataId) throws Exception {
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        context.getBean(IPortalDataHandlerService.class).exportData(typeId, dataId, directory);
        try (Stream<Path> files = Files.walk(directory.toPath())) {
            final Path only = files.filter(Files::isRegularFile).findFirst().get();
            return new String(Files.readAllBytes(only), StandardCharsets.UTF_8);
        }
    }

    /**
     * Checks that the exported file imports, not only that two exports match: the caller has
     * imported A, this exports it (first), imports a different file B, exports again and checks the
     * export changed to B and no longer has A, then imports first and checks the export is first
     * again. An import that did nothing would leave B in place and fail the last check.
     */
    private void exportedFileReimports(
            String typeId, String dataId, String fileB, String valueA, String valueB)
            throws Exception {
        final String first = exportToFile(typeId, dataId);
        assertTrue(first.contains(valueA), first);
        importData(fileB);
        final String afterB = exportToFile(typeId, dataId);
        assertNotEquals(first, afterB);
        assertTrue(afterB.contains(valueB), afterB);
        assertFalse(afterB.contains(valueA), afterB);
        importData(first);
        assertEquals(first, exportToFile(typeId, dataId));
    }

    /** The fname lists of the regular column folders under the tabs, in document order. */
    private static List<List<String>> columns(String layoutXml) throws Exception {
        final Document document =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(
                                new ByteArrayInputStream(
                                        layoutXml.getBytes(StandardCharsets.UTF_8)));
        final List<List<String>> result = new ArrayList<>();
        for (Element root : childFolders(document.getDocumentElement(), "root")) {
            for (Element tab : childFolders(root, "regular")) {
                for (Element column : childFolders(tab, "regular")) {
                    result.add(channelFnames(column));
                }
            }
        }
        return result;
    }

    private static List<Element> childFolders(Element parent, String type) {
        final List<Element> folders = new ArrayList<>();
        final NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            final Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE
                    && node.getNodeName().equals("folder")
                    && type.equals(((Element) node).getAttribute("type"))) {
                folders.add((Element) node);
            }
        }
        return folders;
    }

    private static List<String> channelFnames(Element column) {
        final List<String> fnames = new ArrayList<>();
        final NodeList children = column.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            final Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE && node.getNodeName().equals("channel")) {
                fnames.add(((Element) node).getAttribute("fname"));
            }
        }
        return fnames;
    }

    private static final String GROUPS_DN = "ou=groups,dc=example,dc=edu";

    /** A directory with these groups, each given by its DN, as the service "smartldap" */
    private static InMemoryDirectoryServer startSmartLdap(String... dns) throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addAdditionalBindCredentials("cn=portal", "portal");
        final InMemoryDirectoryServer directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: " + GROUPS_DN, "objectClass: organizationalUnit", "ou: groups");
        directory.add("dn: ou=old," + GROUPS_DN, "objectClass: organizationalUnit", "ou: old");
        for (String dn : dns) {
            directory.add("dn: " + dn, "objectClass: groupOfNames");
        }
        directory.startListening();
        final LdapContextSource source = new LdapContextSource();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.setBase("dc=example,dc=edu");
        source.setUserDn("cn=portal");
        source.setPassword("portal");
        source.afterPropertiesSet();

        final SmartLdapGroupStore store = context.getBean(SmartLdapGroupStore.class);
        store.setLdapContext(source);
        store.setBaseGroupDn("ou=groups");
        store.setFilter("(objectClass=groupOfNames)");
        store.setGroupsTreeFailurePauseSeconds(0);
        ReflectionTestUtils.setField(store, "groupsTree", null);
        ReflectionTestUtils.setField(store, "treeAttempted", false);

        // As the service in compositeGroupServices.xml that a site uncomments
        final ComponentGroupServiceDescriptor descriptor = new ComponentGroupServiceDescriptor();
        descriptor.setName("smartldap");
        descriptor.setEntityStoreFactoryName(SmartLdapEntityStore.Factory.class.getName());
        descriptor.setGroupStoreFactoryName(SmartLdapGroupStore.Factory.class.getName());
        descriptor.setEntitySearcherFactoryName(SmartLdapEntitySearcher.Factory.class.getName());
        final IComponentGroupService service =
                new ReferenceIndividualGroupServiceFactory().newGroupService(descriptor);
        final Name name = GroupService.parseServiceName("smartldap");
        service.setServiceName(name);
        componentServices().put(name, service);
        return directory;
    }

    private static void stopSmartLdap(InMemoryDirectoryServer directory) throws Exception {
        componentServices().remove(GroupService.parseServiceName("smartldap"));
        directory.shutDown(true);
    }

    @SuppressWarnings("unchecked")
    private static Map<Name, Object> componentServices() {
        return ReflectionTestUtils.invokeMethod(
                AopTestUtils.<Object>getUltimateTargetObject(
                        GroupService.getCompositeGroupService()),
                "getComponentServices");
    }

    private static String denied(String group, String activity) {
        return "<permission-set"
                + " script=\"classpath://org/apereo/portal/io/import-permission_set_v5-0.crn\">"
                + "<owner>UP_SYSTEM</owner>"
                + "<principal-type>org.apereo.portal.groups.IEntityGroup</principal-type>"
                + "<principal><group>"
                + group
                + "</group></principal><activity>"
                + activity
                + "</activity><target permission-type=\"DENY\"><group>"
                + group
                + "</group></target></permission-set>";
    }

    /** The principals and targets with this activity */
    private static Set<String> principalsAndTargets(String activity) throws SQLException {
        final Set<String> keys = new TreeSet<>();
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT PRINCIPAL_KEY, TARGET FROM UP_PERMISSION WHERE ACTIVITY = '"
                                        + activity
                                        + "'")) {
            while (rows.next()) {
                keys.add(rows.getString(1));
                keys.add(rows.getString(2));
            }
        }
        return keys;
    }

    @Test
    public void aSmartLdapGroupComesBackFromItsExport() throws Exception {
        final String dn = "cn=staff\\, old,ou=old," + GROUPS_DN;
        final InMemoryDirectoryServer directory =
                startSmartLdap(dn, "cn=other," + GROUPS_DN, "cn=staff\\, new," + GROUPS_DN);
        try {
            importData(denied(dn, "ROUND_TRIP"));
            importData(group("HoldsLdap", "holds", "<group>" + dn + "</group>"));
            final Set<String> key = Collections.singleton("smartldap." + dn);
            assertEquals(key, principalsAndTargets("ROUND_TRIP"));
            assertEquals(
                    Collections.singletonList("HoldsLdap holds [" + dn + "]"), groups("holdsldap"));

            final String permission =
                    exportToFile(
                            "permission-set",
                            "UP_SYSTEM|" + GROUP + "|smartldap." + dn + "|ROUND_TRIP|3");
            final String membership = exported("HoldsLdap");
            assertTrue(permission.contains("<group>" + dn + "</group>"), permission);
            assertTrue(membership.contains("<group>" + dn + "</group>"), membership);
            execute("DELETE FROM UP_PERMISSION WHERE ACTIVITY = 'ROUND_TRIP'");

            importData(permission);
            importData(membership.replace("HoldsLdap", "HoldsAgain"));

            assertEquals(key, principalsAndTargets("ROUND_TRIP"));
            assertEquals(
                    Collections.singletonList("HoldsAgain holds [" + dn + "]"),
                    groups("holdsagain"));
        } finally {
            stopSmartLdap(directory);
        }
    }

    /** As files that people wrote for 5.17 */
    @Test
    public void aFileCanHaveTheCnOfASmartLdapGroup() throws Exception {
        final String dn = "cn=chemists," + GROUPS_DN;
        final InMemoryDirectoryServer directory = startSmartLdap(dn, "cn=other," + GROUPS_DN);
        try {
            importData(denied("chemists", "BY_CN"));
            importData(group("HoldsCn", "holds", "<group>chemists</group>"));

            assertEquals(Collections.singleton("smartldap." + dn), principalsAndTargets("BY_CN"));
            assertEquals(
                    Collections.singletonList("HoldsCn holds [" + dn + "]"), groups("holdscn"));

            // A group with exactly this name comes first
            importData(group("chemists", "local", ""));
            importData(denied("chemists", "BY_NAME"));
            final Set<String> local = principalsAndTargets("BY_NAME");
            assertEquals(1, local.size());
            assertTrue(local.iterator().next().startsWith("local."), local.toString());
        } finally {
            stopSmartLdap(directory);
        }
    }

    @Test
    public void aCnOfTwoSmartLdapGroupsStopsTheImport() throws Exception {
        final String one = "cn=staff," + GROUPS_DN;
        final String two = "cn=staff,ou=old," + GROUPS_DN;
        createCategory("staff"); // Has no say in it
        final InMemoryDirectoryServer directory = startSmartLdap(one, two);
        try {
            for (String file :
                    Arrays.asList(
                            denied("staff", "TWO"),
                            group("HoldsTwo", "holds", "<group>staff</group>"))) {
                final String message =
                        NestedExceptionUtils.getMostSpecificCause(
                                        assertThrows(
                                                RuntimeException.class, () -> importData(file)))
                                .getMessage();
                assertTrue(message.contains("smartldap." + one), message);
                assertTrue(message.contains("smartldap." + two), message);
                assertTrue(message.contains("write its whole DN"), message);
            }
            assertTrue(principalsAndTargets("TWO").isEmpty());

            importData(denied(two, "TWO"));
            assertEquals(Collections.singleton("smartldap." + two), principalsAndTargets("TWO"));
        } finally {
            stopSmartLdap(directory);
        }
    }

    /**
     * A source that knows its groups by another name than the one the portal shows, as Grouper does
     * with "test:lab" and the display name "Test:The Lab". Here it has this one group.
     */
    private static void startSourceWithDisplayNames() throws Exception {
        final IIndividualGroupService service = mock(IIndividualGroupService.class);
        final Name name = GroupService.parseServiceName("other");
        when(service.getServiceName()).thenReturn(name);
        final EntityGroupImpl lab = new EntityGroupImpl("test:lab", IPerson.class);
        lab.setName("Test:The Lab");
        lab.setLocalGroupService(service);
        when(service.searchForGroups(any(), any(), any())).thenReturn(new EntityIdentifier[0]);
        when(service.searchForGroups("test:lab", SearchMethod.DISCRETE, IPerson.class))
                .thenReturn(
                        new EntityIdentifier[] {
                            new EntityIdentifier("test:lab", IEntityGroup.class)
                        });
        when(service.findGroup(any(CompositeEntityIdentifier.class)))
                .thenAnswer(
                        invocation ->
                                invocation
                                                .getArgument(0, CompositeEntityIdentifier.class)
                                                .getLocalKey()
                                                .equals("test:lab")
                                        ? lab
                                        : null);
        when(service.findParentGroups(any())).thenAnswer(invocation -> Collections.emptyIterator());
        when(service.findMembers(any())).thenAnswer(invocation -> Collections.emptyIterator());
        componentServices().put(name, service);
    }

    /** The groups that may subscribe to the portlet */
    private static Set<String> subscribers(String fname) throws SQLException {
        final String target =
                "PORTLET_ID."
                        + context.getBean(IPortletDefinitionDao.class)
                                .getPortletDefinitionByFname(fname)
                                .getPortletDefinitionId()
                                .getStringId();
        final Set<String> keys = new TreeSet<>();
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT PRINCIPAL_KEY FROM UP_PERMISSION WHERE ACTIVITY ="
                                        + " 'SUBSCRIBE' AND TARGET = '"
                                        + target
                                        + "'")) {
            while (rows.next()) {
                keys.add(rows.getString(1));
            }
        }
        return keys;
    }

    @Test
    public void aGroupThatIsNotFoundByItsNameComesBackFromItsExport() throws Exception {
        importData(portletType("RoundTripPortletType", "https://example.org/rt-portlet-type"));
        createCategory("Lab Category");
        startSourceWithDisplayNames();
        try {
            final Set<String> key = Collections.singleton("other.test:lab");
            importData(
                    portletDefinition(
                            "lab-portlet",
                            "Lab Category",
                            Arrays.asList("test:lab"),
                            Arrays.asList("p")));
            importData(denied("test:lab", "LAB"));
            importData(group("HoldsLab", "holds", "<group>test:lab</group>"));
            assertEquals(key, subscribers("lab-portlet"));
            assertEquals(key, principalsAndTargets("LAB"));
            assertEquals(
                    Collections.singletonList("HoldsLab holds [test:lab]"), groups("holdslab"));

            final String portlet = exportToFile("portlet-definition", "lab-portlet");
            final String permission =
                    exportToFile("permission-set", "UP_SYSTEM|" + GROUP + "|other.test:lab|LAB|3");
            final String membership = exported("HoldsLab");
            for (String file : Arrays.asList(portlet, permission, membership)) {
                assertTrue(file.contains("<group>other.test:lab</group>"), file);
            }
            execute("DELETE FROM UP_PERMISSION WHERE ACTIVITY = 'LAB'");

            importData(portlet.replace("lab-portlet", "lab-portlet-again"));
            importData(permission);
            importData(membership.replace("HoldsLab", "HoldsLabAgain"));

            assertEquals(key, subscribers("lab-portlet-again"));
            assertEquals(key, principalsAndTargets("LAB"));
            assertEquals(
                    Collections.singletonList("HoldsLabAgain holds [test:lab]"),
                    groups("holdslabagain"));
        } finally {
            componentServices().remove(GroupService.parseServiceName("other"));
        }
    }

    /** The number is another group's in another database. */
    @Test
    public void theNumberOfALocalGroupIsNoNameForIt() throws Exception {
        importData(group("Numbered", "n", "<literal>amy</literal>"));
        final String key;
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT GROUP_ID FROM UP_GROUP WHERE GROUP_NAME = 'Numbered'")) {
            assertTrue(rows.next());
            key = "local." + rows.getString(1);
        }
        for (String file :
                Arrays.asList(
                        denied(key, "NUMBER"),
                        group("HoldsNumber", "h", "<group>" + key + "</group>"))) {
            final String message =
                    NestedExceptionUtils.getMostSpecificCause(
                                    assertThrows(RuntimeException.class, () -> importData(file)))
                            .getMessage();
            assertTrue(
                    message.endsWith("was found:  " + key)
                            || message.endsWith("was not found:  " + key),
                    message);
        }
        assertTrue(principalsAndTargets("NUMBER").isEmpty());
        assertEquals(Collections.singletonList("HoldsNumber h []"), groups("holdsnumber"));
    }

    @Test
    public void aCategoryHoldsACategoryAndNotAGroupOfPeople() throws Exception {
        importData(group("Inner", "people", "<literal>amy</literal>"));
        createCategory("Inner");
        importData(
                group("HoldsInner", "category", "<group>Inner</group>")
                        .replace(IPerson.class.getName(), IPortletDefinition.class.getName()));

        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT INNER_GROUP.ENTITY_TYPE_ID FROM UP_GROUP OUTER_GROUP JOIN"
                                        + " UP_GROUP_MEMBERSHIP M ON M.GROUP_ID ="
                                        + " OUTER_GROUP.GROUP_ID JOIN UP_GROUP INNER_GROUP ON"
                                        + " INNER_GROUP.GROUP_ID = M.MEMBER_KEY WHERE"
                                        + " OUTER_GROUP.GROUP_NAME = 'HoldsInner'")) {
            assertTrue(rows.next());
            assertEquals(4, rows.getInt(1), "the type of categories");
            assertFalse(rows.next());
        }
    }

    private static String group(String name, String description, String members) {
        return "<group"
                + " script=\"classpath://org/apereo/portal/io/import-group_membership_v5-0.crn\">"
                + "<name>"
                + name
                + "</name><entity-type>org.apereo.portal.security.IPerson</entity-type>"
                + "<creator>system</creator><description>"
                + description
                + "</description><children>"
                + members
                + "</children></group>";
    }

    /** The groups with this name in any case, each with its description and its members */
    private static List<String> groups(String name) throws SQLException {
        final List<String> groups = new ArrayList<>();
        try (Statement statement = database.createStatement();
                Statement inner = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT GROUP_ID, GROUP_NAME, DESCRIPTION, CREATOR_ID"
                                        + " FROM UP_GROUP"
                                        + " WHERE LOWER(GROUP_NAME) = '"
                                        + name
                                        + "'")) {
            while (rows.next()) {
                assertEquals("system", rows.getString("CREATOR_ID"));
                final Set<String> members = new TreeSet<>();
                try (ResultSet member =
                        inner.executeQuery(
                                "SELECT MEMBER_KEY FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = '"
                                        + rows.getString("GROUP_ID")
                                        + "'")) {
                    while (member.next()) {
                        members.add(member.getString("MEMBER_KEY"));
                    }
                }
                groups.add(
                        rows.getString("GROUP_NAME")
                                + " "
                                + rows.getString("DESCRIPTION")
                                + " "
                                + members);
            }
        }
        Collections.sort(groups);
        return groups;
    }

    private static String exported(String name) throws Exception {
        final File directory = Files.createTempDirectory(PORTAL_HOME.toPath(), "junit").toFile();
        context.getBean(IPortalDataHandlerService.class)
                .exportData("group-membership", name, directory);
        try (Stream<Path> files = Files.walk(directory.toPath())) {
            final Path only = files.filter(Files::isRegularFile).findFirst().get();
            return new String(Files.readAllBytes(only), StandardCharsets.UTF_8);
        }
    }

    private static void ignoreCase(boolean ignore) throws SQLException {
        execute(
                "ALTER TABLE UP_GROUP ALTER COLUMN GROUP_NAME SET DATA TYPE "
                        + (ignore ? "VARCHAR_IGNORECASE(255)" : "VARCHAR(255)"));
    }

    /** Whether the database treats names that differ only in case as equal, asked directly. */
    private static boolean databaseIgnoresCase() throws SQLException {
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT COUNT(*) FROM UP_ENTITY_TYPE WHERE 'a' = 'A'")) {
            rows.next();
            return rows.getInt(1) > 0;
        }
    }

    /** Makes GROUP_NAME ignore case where the database can (HSQLDB); false and no change if not. */
    private static boolean tryIgnoreCase(boolean ignore) {
        try {
            ignoreCase(ignore);
            return true;
        } catch (SQLException unsupported) {
            return false;
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.execute(sql);
        }
    }

    private static void importData(String xml) {
        context.getBean(IPortalDataHandlerService.class)
                .importData(new StreamSource(new StringReader(xml), "test.xml"));
    }

    /** Binds a request of the user, or of an administrator who impersonates the user. */
    private static MockHttpServletRequest startRequest(String username, boolean impersonated) {
        final IPerson user = PersonFactory.createPerson();
        user.setUserName(username);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(IPersonManager.PERSON_SESSION_KEY, user);
        if (impersonated) {
            request.getSession()
                    .setAttribute(
                            IdentitySwapperManagerImpl.class.getName() + ".SWAP_ORIGINAL_UID",
                            "admin");
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private static Object impersonating(String username) {
        return context.getBean("personAttributeDao", PersonAttributeSource.class)
                .getPerson(username)
                .getAttributeValue("impersonating");
    }

    private static void createUser(String name) {
        importData(
                "<user xmlns=\"https://source.jasig.org/schemas/uportal/io/user\" version=\"4.0\""
                        + " username=\""
                        + name
                        + "\"><attribute><name>givenName</name><value>"
                        + name
                        + "</value></attribute></user>");
    }

    /** The other attributes are cached for each user, whoever asks. This one can't be. */
    @Test
    public void theImpersonationStatusIsTheOneOfTheRequest() {
        createUser("ira");
        try {
            assertNull(impersonating("ira"), "no request");
            startRequest("ira", true);
            assertEquals("true", impersonating("ira"));
            startRequest("jill", false);
            assertNull(impersonating("ira"), "another user's request");
            startRequest("ira", false);
            assertEquals("false", impersonating("ira"));
            startRequest("ira", true);
            assertEquals("true", impersonating("ira"));
            RequestContextHolder.resetRequestAttributes();
            assertNull(impersonating("ira"), "no request");
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    public void aPersonReadOutsideARequestIsCached() {
        createUser("kay");
        final CacheManager caches = context.getBean(CacheManager.class);
        final String name = "org.apereo.services.persondir.USER_INFO.merged";
        caches.getCache(name).clear();
        caches.getCache(name + ".incomplete").clear();

        assertNull(impersonating("kay"));

        assertEquals(1, entries(caches.getCache(name)));
        assertEquals(0, entries(caches.getCache(name + ".incomplete")));
    }

    private static int entries(Cache cache) {
        return ((com.github.benmanes.caffeine.cache.Cache<?, ?>) cache.getNativeCache())
                .asMap()
                .size();
    }

    /** The definitions are the ones of uPortal-start. */
    @Test
    public void aDeviceIsEitherADesktopOrMobile() throws Exception {
        createUser("mia");
        importData(deviceGroup("Desktop Device Access", "PropertyInvertedRegexTester"));
        importData(deviceGroup("Mobile Device Access", "PropertyRegexTester"));

        assertEquals(
                "[Desktop Device Access]",
                deviceGroupsOf("mia", "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Firefox/140.0"));
        assertEquals(
                "[Mobile Device Access]",
                deviceGroupsOf("mia", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X)"));
        assertEquals(
                "[Mobile Device Access]",
                deviceGroupsOf(
                        "mia", "Mozilla/5.0 (Linux; Android 15; Pixel 9) Mobile Safari/537.36"));
        assertEquals(
                "[Desktop Device Access]",
                deviceGroupsOf(
                        "mia", "Mozilla/5.0 (iPad; CPU OS 12_5 like Mac OS X) Mobile/15E148"),
                "an iPad");
        assertEquals("[Desktop Device Access]", deviceGroupsOf("mia", null), "no header");
    }

    private static String deviceGroup(String name, String tester) {
        return "<pags-group"
                + " script=\"classpath://org/jasig/portal/io/import-pags-group_v4-1.crn\"><name>"
                + name
                + "</name><description>"
                + name
                + "</description><selection-test><test-group><test>"
                + "<attribute-name>agentDevice</attribute-name>"
                + "<tester-class>org.apereo.portal.groups.pags.testers."
                + tester
                + "</tester-class><test-value>"
                + "org.apereo.portal.http.header.userAgent.mobile.regex.pattern"
                + "</test-value></test></test-group></selection-test></pags-group>";
    }

    /** What the person is in during a request with that User-Agent header. */
    private static String deviceGroupsOf(String username, String userAgent) throws Exception {
        final CacheManager caches = context.getBean(CacheManager.class);
        caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
        final MockHttpServletRequest request = startRequest(username, false);
        request.setRemoteUser(username);
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        final Set<String> groups = new TreeSet<>();
        try {
            context.getBean("requestAttributeSourceFilter", Filter.class)
                    .doFilter(
                            request,
                            new MockHttpServletResponse(),
                            (req, res) -> {
                                for (IEntityGroup group :
                                        GroupService.getEntity(username, IPerson.class)
                                                .getParentGroups()) {
                                    if (group.getName().endsWith(" Device Access")) {
                                        groups.add(group.getName());
                                    }
                                }
                            });
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
        return groups.toString();
    }

    @Test
    public void aPagsGroupCanTestTheImpersonationStatus() {
        createUser("lou");
        importData(
                "<pags-group script=\"classpath://org/jasig/portal/io/import-pags-group_v4-1.crn\">"
                        + "<name>Impersonated</name><description>d</description><selection-test>"
                        + "<test-group><test><attribute-name>impersonating</attribute-name>"
                        + "<tester-class>org.apereo.portal.groups.pags.testers.StringEqualsTester"
                        + "</tester-class><test-value>true</test-value></test></test-group>"
                        + "</selection-test></pags-group>");
        context.getBean(CacheManager.class)
                .getCacheNames()
                .forEach(name -> context.getBean(CacheManager.class).getCache(name).clear());
        try {
            for (boolean impersonated : new boolean[] {true, false, true}) {
                startRequest("lou", impersonated);
                final IPerson lou = PersonFactory.createPerson();
                lou.setUserName("lou");
                context.getBeansOfType(IAuthenticationListener.class)
                        .values()
                        .forEach(listener -> listener.userAuthenticated(lou));
                assertEquals(
                        impersonated,
                        GroupService.getEntity("lou", IPerson.class).getParentGroups().stream()
                                .anyMatch(group -> group.getName().equals("Impersonated")));
            }
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
