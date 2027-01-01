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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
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
import java.util.List;
import javax.naming.CompositeName;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionPolicy;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.AuthorizationImpl;
import org.apereo.portal.security.provider.GroupMembersChangedListener;
import org.apereo.portal.security.provider.PermissionImpl;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationListener;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A change of a group's members, or a deleted group, refreshes the cached answers about
 * permissions. Two nodes share the group tables in HSQLDB. Each has the real group store, group
 * service, {@link AuthorizationImpl} and listener, and its own caches from
 * cache-regions.properties. Node A makes the change. Its messages to node B wait in their order
 * until the test delivers them.
 */
public class GroupChangesRefreshDecisionsTest {

    private static final String URL = "jdbc:hsqldb:mem:GroupChangesRefreshDecisionsTest";
    private static final String OWNER = "UP_SYSTEM";
    private static final String PORTLET = "12";
    private static final String PORTLET_TARGET = IPermission.PORTLET_PREFIX + PORTLET;
    private static final String OTHER_TARGET = "target";

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private final List<GroupMembersChangedEvent> events = new ArrayList<>();
    private final TwoLinkedServers servers = new TwoLinkedServers();
    private Connection database;
    private Node a;
    private Node b;
    private Node current;

    /** Runs once, after a commit of the store and before the group service goes on. */
    private Runnable afterTheCommit;

    /** Runs once, after a query and before its result goes into a cache. */
    private Runnable whenAConnectionIsReleased;

    @BeforeEach
    public void setUp() throws Exception {
        database = DriverManager.getConnection(URL, "sa", "");
        run("DROP SCHEMA PUBLIC CASCADE");
        run(
                "CREATE TABLE UP_GROUP (GROUP_ID VARCHAR(50), CREATOR_ID VARCHAR(50),"
                        + " ENTITY_TYPE_ID INT, GROUP_NAME VARCHAR(50), DESCRIPTION VARCHAR(50))");
        run(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID VARCHAR(50), MEMBER_SERVICE"
                        + " VARCHAR(50), MEMBER_KEY VARCHAR(20), MEMBER_IS_GROUP CHAR(1))");
        run("INSERT INTO UP_GROUP VALUES ('Library', 'x', 1, 'Library', '')");
        run("INSERT INTO UP_GROUP VALUES ('Staff', 'x', 2, 'Staff', '')");
        run("INSERT INTO UP_GROUP VALUES ('Teachers', 'x', 2, 'Teachers', '')");

        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any()))
                .thenAnswer(call -> call.getArgument(0) == IPerson.class ? 2 : 1);
        when(types.getEntityTypeFromID(anyInt()))
                .thenAnswer(
                        call ->
                                call.getArgument(0).equals(2)
                                        ? IPerson.class
                                        : IPortletDefinition.class);
        statically(EntityTypesLocator.class)
                .when(EntityTypesLocator::getEntityTypes)
                .thenReturn(types);
        statically(ApplicationContextLocator.class)
                .when(ApplicationContextLocator::getApplicationContext)
                .thenAnswer(call -> current.context);

        final MockedStatic<RDBMServices> rdbm = statically(RDBMServices.class);
        rdbm.when(RDBMServices::getConnection).thenReturn(database);
        rdbm.when(() -> RDBMServices.releaseConnection(any()))
                .thenAnswer(
                        call -> {
                            final Runnable next = whenAConnectionIsReleased;
                            whenAConnectionIsReleased = null;
                            if (next != null) {
                                next.run();
                            }
                            return null;
                        });
        rdbm.when(() -> RDBMServices.setAutoCommit(any(), anyBoolean()))
                .thenAnswer(
                        call -> {
                            database.setAutoCommit(call.getArgument(1));
                            return null;
                        });
        rdbm.when(() -> RDBMServices.rollback(any()))
                .thenAnswer(
                        call -> {
                            database.rollback();
                            return null;
                        });
        rdbm.when(() -> RDBMServices.commit(any()))
                .thenAnswer(
                        call -> {
                            database.commit();
                            final Runnable next = afterTheCommit;
                            afterTheCommit = null;
                            if (next != null) {
                                next.run();
                            }
                            return null;
                        });

        final MockedStatic<GroupService> groups = statically(GroupService.class);
        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(call -> current.service.findParentGroups(call.getArgument(0)));
        groups.when(GroupService::getCompositeGroupService).thenReturn(composite);
        groups.when(() -> GroupService.getEntity(anyString(), any()))
                .thenAnswer(call -> new EntityImpl(call.getArgument(0), call.getArgument(1)));
        groups.when(() -> GroupService.getGroupMember(anyString(), any()))
                .thenAnswer(call -> new EntityImpl(call.getArgument(0), call.getArgument(1)));
        groups.when(() -> GroupService.findGroup(anyString()))
                .thenAnswer(call -> group(call.getArgument(0)));

        a = new Node(servers.a(), events);
        b = new Node(servers.b(), new ArrayList<>());
        current = a;
    }

    @AfterEach
    public void tearDown() throws SQLException {
        a.context.close();
        b.context.close();
        servers.close();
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

    private int memberships() throws SQLException {
        try (Statement statement = database.createStatement();
                ResultSet rows =
                        statement.executeQuery("SELECT COUNT(*) FROM UP_GROUP_MEMBERSHIP")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private IEntityGroup group(String key) {
        final IEntityGroup group = current.store.find(key);
        if (group != null) {
            group.setLocalGroupService(current.service);
        }
        return group;
    }

    private static IEntity person(String key) {
        return new EntityImpl(key, IPerson.class);
    }

    private void add(String group, IGroupMember... members) {
        final IEntityGroup changed = group(group);
        for (IGroupMember member : members) {
            changed.addChild(member);
        }
        changed.updateMembers();
    }

    private void remove(String group, IGroupMember... members) {
        final IEntityGroup changed = group(group);
        for (IGroupMember member : members) {
            changed.removeChild(member);
        }
        changed.updateMembers();
    }

    /** One portal node: its caches, its groups and its authorization service. */
    private final class Node {
        private final CacheManager caches;
        private final GenericApplicationContext context = new GenericApplicationContext();
        private final RDBMEntityGroupStore store;
        private final ReferenceIndividualGroupService service;
        private final AuthorizationImpl authorization = new AuthorizationImpl();

        Node(CacheManager caches, List<GroupMembersChangedEvent> events) throws Exception {
            this.caches = caches;
            context.getBeanFactory().registerSingleton("cacheManager", caches);
            context.addApplicationListener(new GroupMembersChangedListener(authorization));
            context.addApplicationListener(new Recorder(events));
            context.refresh();
            current = this;
            store = new RDBMEntityGroupStore();
            service =
                    mock(
                            ReferenceIndividualGroupService.class,
                            withSettings().defaultAnswer(CALLS_REAL_METHODS));
            service.groupFactory = store;
            doNothing().when(service).throwExceptionIfNotInternallyManaged();
            doReturn(false).when(service).cacheInUse();
            doReturn(new CompositeName("local")).when(service).getServiceName();
            configure(authorization);
        }

        private void configure(AuthorizationImpl authorization) {
            authorization.setCacheManager(caches);
            // The cache of permission sets needs the entity caching service
            authorization.setCachePermissions(false);
            final IPermission onCategory = new PermissionImpl(OWNER);
            onCategory.setActivity("VIEW");
            onCategory.setTarget(group("Library").getKey());
            onCategory.setType(IPermission.PERMISSION_TYPE_GRANT);
            final IPermissionStore permissions = mock(IPermissionStore.class);
            when(permissions.select(any(), any(), any(), any(), any()))
                    .thenReturn(new IPermission[] {onCategory});
            authorization.setPermissionStore(permissions);

            final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
            final IPermissionActivity activity = mock(IPermissionActivity.class);
            when(activity.getTargetProviderKey()).thenReturn("targets");
            when(owners.getPermissionOwner(anyString())).thenReturn(mock(IPermissionOwner.class));
            when(owners.getPermissionActivity(anyString(), anyString())).thenReturn(activity);
            final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
            when(provider.getTarget(anyString()))
                    .thenAnswer(
                            call -> {
                                final IPermissionTarget target = mock(IPermissionTarget.class);
                                when(target.getKey()).thenReturn(call.getArgument(0));
                                return target;
                            });
            final IPermissionTargetProviderRegistry registry =
                    mock(IPermissionTargetProviderRegistry.class);
            when(registry.getTargetProvider("targets")).thenReturn(provider);
            authorization.setPermissionOwner(owners);
            ReflectionTestUtils.setField(authorization, "permissionOwnerDao", owners);
            ReflectionTestUtils.setField(authorization, "targetProviderRegistry", registry);

            // A person may see the target as a member of Staff, and the portlet by its category
            final IPermissionPolicy policy = mock(IPermissionPolicy.class);
            when(policy.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                    .thenAnswer(
                            call -> {
                                final IAuthorizationService service = call.getArgument(0);
                                final IAuthorizationPrincipal principal = call.getArgument(1);
                                return PORTLET_TARGET.equals(
                                                ((IPermissionTarget) call.getArgument(4)).getKey())
                                        ? service.getPermissionsForPrincipal(
                                                                principal,
                                                                OWNER,
                                                                "VIEW",
                                                                PORTLET_TARGET)
                                                        .length
                                                > 0
                                        : person(principal.getKey()).getAncestorGroups().stream()
                                                .anyMatch(group -> "Staff".equals(group.getName()));
                            });
            authorization.setDefaultPermissionPolicy(policy);
        }

        /** What a request on this node gets. */
        boolean check(String person, String target) {
            final Node before = current;
            current = this;
            try {
                final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
                when(principal.getKey()).thenReturn(person);
                when(principal.getType()).thenReturn((Class) IPerson.class);
                when(principal.getPrincipalString()).thenReturn("2." + person);
                return authorization.doesPrincipalHavePermission(principal, OWNER, "VIEW", target);
            } finally {
                current = before;
            }
        }

        boolean check(String person) {
            return check(person, OTHER_TARGET);
        }
    }

    private static final class Recorder implements ApplicationListener<GroupMembersChangedEvent> {
        private final List<GroupMembersChangedEvent> events;

        Recorder(List<GroupMembersChangedEvent> events) {
            this.events = events;
        }

        @Override
        public void onApplicationEvent(GroupMembersChangedEvent event) {
            events.add(event);
        }
    }

    @Test
    public void aRemovedMemberIsSeenByTheNextRequest() {
        add("Staff", person("student"));
        assertTrue(a.check("student"));
        events.clear();

        remove("Staff", person("student"));

        assertFalse(a.check("student"));
        assertEquals(1, events.size());
        assertEquals(group("Staff").getKey(), events.get(0).getGroupKey());
    }

    @Test
    public void anAddedMemberIsSeenByTheNextRequest() {
        assertFalse(a.check("student"));

        add("Staff", person("student"));

        assertTrue(a.check("student"));
    }

    @Test
    public void aChangeOfAGroupInAGroupIsSeenByTheNextRequest() {
        add("Teachers", person("student"));
        assertFalse(a.check("student"));

        add("Staff", group("Teachers"));
        assertTrue(a.check("student"));

        remove("Staff", group("Teachers"));
        assertFalse(a.check("student"));
    }

    @Test
    public void aDeletedGroupIsSeenByTheNextRequest() {
        add("Staff", person("student"));
        assertTrue(a.check("student"));
        events.clear();

        group("Staff").delete();

        assertFalse(a.check("student"));
        assertEquals(1, events.size());
    }

    /** The groups of a target, as the categories of a portlet, are cached apart. */
    @Test
    public void aChangedCategoryIsSeenByTheNextRequest() {
        final IEntity portlet = new EntityImpl(PORTLET, IPortletDefinition.class);
        assertFalse(a.check("student", PORTLET_TARGET));

        add("Library", portlet);
        assertTrue(a.check("student", PORTLET_TARGET));

        remove("Library", portlet);
        assertFalse(a.check("student", PORTLET_TARGET));
    }

    @Test
    public void severalMembersAreOneEvent() {
        add("Staff", person("one"), person("two"), person("three"));

        assertEquals(1, events.size());
        assertTrue(a.check("one") && a.check("two") && a.check("three"));
    }

    @Test
    public void aGroupSavedWithoutNewMembersSendsNoEvent() {
        final IEntityGroup staff = group("Staff");
        staff.setDescription("changed");
        staff.update();

        assertEquals(0, events.size());
    }

    @Test
    public void aChangeThatIsRolledBackSendsNoEvent() throws SQLException {
        final String tooLong = "a name that doesn't fit into the column";

        assertThrows(GroupsException.class, () -> add("Staff", person("student"), person(tooLong)));

        assertEquals(0, memberships(), "the first member was rolled back");
        assertEquals(0, events.size());
        assertFalse(a.check("student"));
    }

    /**
     * The group store commits on its own connection, so a caller's transaction neither delays the
     * event nor takes the change back. The answers are refreshed again after that transaction.
     */
    @Test
    public void aCallersTransactionGetsOneEvent() throws SQLException {
        assertFalse(a.check("student"));

        new TransactionTemplate(
                        new JdbcTransactionManager(new DriverManagerDataSource(URL, "sa", "")))
                .executeWithoutResult(
                        status -> {
                            add("Staff", person("student"));
                            assertEquals(1, events.size());
                            assertTrue(a.check("student"));
                            status.setRollbackOnly();
                        });

        assertEquals(1, events.size());
        assertEquals(1, memberships(), "the store's own commit stays");
        assertTrue(a.check("student"));
    }

    @Test
    public void anAnswerFromBetweenTheCommitAndTheEventIsNotKept() {
        add("Staff", person("student"));
        assertTrue(a.check("student"));
        afterTheCommit =
                () -> {
                    assertTrue(a.check("student"), "answered from the caches");
                    // A person whose answer isn't cached yet, in the same moment
                    a.check("other");
                };

        remove("Staff", person("student"));

        assertFalse(a.check("student"));
        assertFalse(a.check("other"));
    }

    @Test
    public void aRemovedMemberIsSeenOnTheOtherNode() {
        add("Staff", person("student"));
        assertTrue(b.check("student"));
        servers.drain();

        remove("Staff", person("student"));
        // Requests on B go on while the removals arrive one after the other
        for (TwoLinkedServers.Message message : servers.drain()) {
            message.deliver();
            b.check("student");
        }

        assertFalse(b.check("student"));
        assertFalse(a.check("student"));
    }

    @Test
    public void aChangedCategoryIsSeenOnTheOtherNode() {
        final IEntity portlet = new EntityImpl(PORTLET, IPortletDefinition.class);
        add("Library", portlet);
        assertTrue(b.check("student", PORTLET_TARGET));
        servers.drain();

        remove("Library", portlet);
        for (TwoLinkedServers.Message message : servers.drain()) {
            message.deliver();
            b.check("student", PORTLET_TARGET);
        }

        assertFalse(b.check("student", PORTLET_TARGET));
    }

    private static List<String> search(Node node, String name) {
        final List<String> keys = new ArrayList<>();
        for (EntityIdentifier found :
                node.store.searchForGroups(
                        name, IGroupConstants.SearchMethod.DISCRETE, IPerson.class)) {
            keys.add(found.getKey());
        }
        return keys;
    }

    private void save(String key, String name) {
        final IEntityGroup group = new EntityGroupImpl(key, IPerson.class);
        group.setLocalGroupService(current.service);
        group.setCreatorID("x");
        group.setName(name);
        group.setDescription("");
        group.update();
    }

    /** With the old key the search in the REST API and the group manager gets no group. */
    @Test
    public void aSearchFindsTheNewGroupOfTheSameName() {
        assertEquals(Arrays.asList("Staff"), search(a, "Staff"));
        assertEquals(Arrays.asList("Staff"), search(b, "Staff"));
        servers.drain();

        group("Staff").delete();
        assertEquals(Arrays.asList(), search(a, "Staff"));

        save("Staff2", "Staff");
        assertEquals(Arrays.asList("Staff2"), search(a, "Staff"));

        servers.deliver();
        assertEquals(Arrays.asList("Staff2"), search(b, "Staff"));
    }

    @Test
    public void aSearchThatADeletionOvertakesIsNotKept() {
        whenAConnectionIsReleased = () -> group("Staff").delete();
        assertEquals(Arrays.asList("Staff"), search(a, "Staff"));

        assertEquals(Arrays.asList(), search(a, "Staff"));
    }
}
