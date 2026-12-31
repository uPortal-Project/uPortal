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
package org.apereo.portal.groups;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.naming.CompositeName;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.io.xml.portlet.PortletDefinitionImporterExporter;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.PortletCategoryRegistryImpl;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The groups that a portlet belongs to (its categories), read through the group store, the group
 * service and their caches, after each kind of change. The tables are in HSQLDB.
 */
public class ParentGroupsCacheTest {

    private static final String PORTLET = "12";

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private final CacheManager cacheManager = new ConcurrentMapCacheManager();
    private Connection database;
    private RDBMEntityGroupStore store;
    private ReferenceIndividualGroupService service;
    private PortletDefinitionImporterExporter publishing;
    private IPortletDefinition portlet;

    /** Runs once, when a query is done and before its result is stored in a cache. */
    private Runnable afterNextQuery;

    @BeforeEach
    public void setUp() throws Exception {
        database = DriverManager.getConnection("jdbc:hsqldb:mem:ParentGroupsCacheTest", "sa", "");
        run("DROP SCHEMA PUBLIC CASCADE");
        run(
                "CREATE TABLE UP_GROUP (GROUP_ID VARCHAR(50), CREATOR_ID VARCHAR(50),"
                        + " ENTITY_TYPE_ID INT, GROUP_NAME VARCHAR(50), DESCRIPTION VARCHAR(50))");
        run(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID VARCHAR(50), MEMBER_SERVICE"
                        + " VARCHAR(50), MEMBER_KEY VARCHAR(50), MEMBER_IS_GROUP CHAR(1))");
        for (String category : Arrays.asList("Development", "Library", "News")) {
            run("INSERT INTO UP_GROUP VALUES ('" + category + "', 'x', 1, '" + category + "', '')");
        }

        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        doReturn(IPortletDefinition.class).when(types).getEntityTypeFromID(anyInt());
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
        statically(EntityTypesLocator.class)
                .when(EntityTypesLocator::getEntityTypes)
                .thenReturn(types);
        statically(ApplicationContextLocator.class)
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);
        final MockedStatic<RDBMServices> rdbm = statically(RDBMServices.class);
        rdbm.when(RDBMServices::getConnection).thenReturn(database);
        rdbm.when(() -> RDBMServices.releaseConnection(any()))
                .thenAnswer(
                        invocation -> {
                            final Runnable next = afterNextQuery;
                            afterNextQuery = null;
                            if (next != null) {
                                next.run();
                            }
                            return null;
                        });

        store = new RDBMEntityGroupStore();
        service =
                mock(
                        ReferenceIndividualGroupService.class,
                        withSettings().defaultAnswer(CALLS_REAL_METHODS));
        service.groupFactory = store;
        doNothing().when(service).throwExceptionIfNotInternallyManaged();
        doReturn(false).when(service).cacheInUse();
        doReturn(new CompositeName("local")).when(service).getServiceName();

        final MockedStatic<GroupService> groups = statically(GroupService.class);
        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(invocation -> service.findParentGroups(invocation.getArgument(0)));
        groups.when(GroupService::getCompositeGroupService).thenReturn(composite);
        groups.when(() -> GroupService.getEntity(anyString(), any()))
                .thenAnswer(invocation -> portletMember());
        groups.when(() -> GroupService.getGroupMember(anyString(), any()))
                .thenAnswer(invocation -> portletMember());
        groups.when(() -> GroupService.findGroup(anyString()))
                .thenAnswer(invocation -> group(invocation.getArgument(0)));

        final AuthorizationServiceFacade authorization =
                mock(AuthorizationServiceFacade.class, RETURNS_DEEP_STUBS);
        statically(AuthorizationServiceFacade.class)
                .when(AuthorizationServiceFacade::instance)
                .thenReturn(authorization);

        portlet = mock(IPortletDefinition.class, RETURNS_DEEP_STUBS);
        when(portlet.getFName()).thenReturn("portlet");
        when(portlet.getPortletDefinitionId().getStringId()).thenReturn(PORTLET);
        final IPortletDefinitionDao definitions = mock(IPortletDefinitionDao.class);
        when(definitions.savePortletDefinition(portlet)).thenReturn(portlet);
        when(definitions.getPortletDefinitionByFname("portlet")).thenReturn(portlet);
        publishing = new PortletDefinitionImporterExporter();
        publishing.setPortletDefinitionRegistry(definitions);
    }

    @AfterEach
    public void tearDown() throws SQLException {
        statics.forEach(MockedStatic::close);
        database.close();
    }

    private <T> MockedStatic<T> statically(Class<T> type) {
        final MockedStatic<T> mocked = mockStatic(type);
        statics.add(mocked);
        return mocked;
    }

    private void run(String sql) throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.execute(sql);
        }
    }

    private IEntity portletMember() {
        return new EntityImpl(PORTLET, IPortletDefinition.class);
    }

    private IEntityGroup group(String key) {
        final IEntityGroup group = store.find(key);
        group.setLocalGroupService(service);
        return group;
    }

    private void publishIn(String category) {
        publishing.savePortletDefinition(
                portlet,
                null,
                Collections.singletonList(new PortletCategory(category)),
                Collections.emptyList());
    }

    private Set<String> shown() {
        return portletMember().getParentGroups().stream()
                .map(IEntityGroup::getName)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private Set<String> stored() throws SQLException {
        final Set<String> groups = new TreeSet<>();
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery(
                                "SELECT GROUP_ID FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = '"
                                        + PORTLET
                                        + "'")) {
            while (rows.next()) {
                groups.add(rows.getString(1));
            }
        }
        return groups;
    }

    /** A save removes the categories that the caches give, so old ones would leave a second row. */
    @Test
    public void eachSaveReplacesTheCategory() throws SQLException {
        for (String category : Arrays.asList("Development", "Library", "News")) {
            publishIn(category);
            assertEquals(Collections.singleton(category), shown());
            assertEquals(Collections.singleton(category), stored());
        }
    }

    @Test
    public void aDeletedGroupIsGone() throws SQLException {
        publishIn("Development");
        assertEquals(Collections.singleton("Development"), shown());
        final IEntityGroup development = group("Development");
        // Another request reads the portlet's groups while the group is being deleted
        development.getChildren();
        afterNextQuery = this::shown;
        development.delete();
        assertEquals(Collections.emptySet(), stored());
        assertEquals(Collections.emptySet(), shown());
    }

    /** The reader has the old rows when the change is committed, and stores them afterwards. */
    @Test
    public void aReaderDoesntStoreWhatItReadBeforeAChange() throws SQLException {
        publishIn("Development");
        afterNextQuery =
                () -> {
                    final IEntityGroup library = group("Library");
                    library.addChild(portletMember());
                    library.updateMembers();
                };
        assertEquals(Collections.singleton("Development"), shown());
        assertEquals(new TreeSet<>(Arrays.asList("Development", "Library")), stored());
        assertEquals(new TreeSet<>(Arrays.asList("Development", "Library")), shown());
    }

    /** The groups of the person change just before the sign-in, for example in the database. */
    @Test
    public void aReaderDoesntStoreWhatItReadBeforeASignIn() throws SQLException {
        run("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('Library', 'local', 'jdoe', 'F')");
        final IPerson person = PersonFactory.createPerson();
        person.setAttribute(IPerson.USERNAME, "jdoe");
        final LocalGroupsCacheAuthenticationListener signIn =
                new LocalGroupsCacheAuthenticationListener();
        signIn.setCacheManager(cacheManager);
        afterNextQuery =
                () -> {
                    try {
                        run("UPDATE UP_GROUP_MEMBERSHIP SET GROUP_ID = 'News'");
                    } catch (SQLException e) {
                        throw new IllegalStateException(e);
                    }
                    signIn.userAuthenticated(person);
                };

        assertEquals(Collections.singleton("Library"), groupsOf("jdoe"));
        assertEquals(Collections.singleton("News"), groupsOf("jdoe"));
    }

    private static Set<String> groupsOf(String userName) {
        return new EntityImpl(userName, IPerson.class)
                .getParentGroups().stream().map(IEntityGroup::getName).collect(Collectors.toSet());
    }

    /** An import commits the category before the portlet, so a reader can miss the portlet. */
    @Test
    public void aReaderDoesntRemoveTheCategoryOfAPortletThatItCantFind() throws SQLException {
        publishIn("Development");
        final IPortletDefinitionRegistry definitions = mock(IPortletDefinitionRegistry.class);
        final PortletCategoryRegistryImpl categories = new PortletCategoryRegistryImpl();
        ReflectionTestUtils.setField(categories, "portletDefinitionRegistry", definitions);

        assertEquals(
                Collections.emptySet(),
                categories.getChildPortlets(new PortletCategory("Development")));

        assertEquals(Collections.singleton("Development"), stored());
    }

    @Test
    public void aPortletDeletedThroughTheApiLeavesItsCategory() throws SQLException {
        publishIn("Development");
        when(AuthorizationServiceFacade.instance()
                        .newPermissionManager(anyString())
                        .getAuthorizedPrincipals(anyString(), anyString()))
                .thenReturn(new IAuthorizationPrincipal[0]);
        ReflectionTestUtils.setField(
                publishing, "marketplaceRatingDao", mock(IMarketplaceRatingDao.class));

        publishing.deleteData("portlet");

        assertEquals(Collections.emptySet(), stored());
    }

    @Test
    public void aDeletedGroupIsGoneAndTheOthersStay() throws Exception {
        publishIn("Library");
        run("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('News', 'local', '12', 'F')");

        store.delete(store.find("Library"));

        assertNull(store.find("Library"));
        assertNotNull(store.find("News"));
        assertEquals(Collections.singleton("News"), stored());
    }

    @Test
    public void theKeyOfADeletedGroupMayHaveAnApostrophe() throws Exception {
        run("INSERT INTO UP_GROUP VALUES ('O''Brien', 'x', 1, 'Brien', '')");
        run("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('O''Brien', 'local', '12', 'F')");

        store.delete(store.find("O'Brien"));

        assertNull(store.find("O'Brien"));
        assertEquals(Collections.emptySet(), stored());
    }
}
