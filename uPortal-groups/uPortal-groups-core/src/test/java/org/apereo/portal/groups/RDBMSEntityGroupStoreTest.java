package org.apereo.portal.groups;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import javax.naming.Name;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.cache.SourceAwareCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;

@ExtendWith(MockitoExtension.class)
public class RDBMSEntityGroupStoreTest {
    private static final String SEARCH_CACHE_NAME =
            "org.apereo.portal.groups.RDBMEntityGroupStore.search";
    private static final String PARENT_GROUP_BY_ENTITY_CACHE_NAME =
            "org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntity";
    private static final String PARENT_GROUP_BY_ENTITY_GROUP_CACHE_NAME =
            "org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntityGroup";

    @Mock ApplicationContext context;
    @Mock Connection conn;
    @Mock PreparedStatement ps;
    @Mock EntityTypes entityTypes;
    @Mock ResultSet rs;
    @Mock IEntity entity;
    @Mock IEntityGroup entityGroup;
    @Mock Name name;

    Cache groupSearchCache;
    Cache parentGroupEntityCache;
    Cache parentGroupEntityGroupCache;
    SimpleCacheManager cacheManager;
    RDBMEntityGroupStore store;

    private static final String entityKey = "entity-key";
    private static final String entityLocalKey = "entity-local-key";
    private static final String serviceName = "service-name";

    @BeforeEach
    public void setUp() throws Exception {
        setUpCaching();
        setUpRdbms();
        lenient().when(entity.getKey()).thenReturn(entityKey);
        lenient().when(entityGroup.getLocalKey()).thenReturn(entityLocalKey);
        lenient().when(entityGroup.getServiceName()).thenReturn(name);
        lenient().when(name.toString()).thenReturn(serviceName);
        lenient().when(entityTypes.getEntityTypeFromID(anyInt())).thenReturn(null);
    }

    @AfterEach
    public void tearDown() throws Exception {
        cacheManager = null;
    }

    // These tests reflect the complexity of the RDBMEntityGroupStore class
    // The RDBMEntityGroupStore class should really be two separate classes:
    //   a repository for reading from the database
    //   a service for processing the results.
    //
    // In addition, RDBMEntityGroupStore should be migrated to Spring annotations
    // and bean management, which would eliminate the need for CacheManager
    // and ApplicationContext

    @Test
    public void testFindParentGroupsByIEntityForCacheMiss() throws Exception {
        String cacheKey = entityKey + ":0";
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entity);
            verify(parentGroupEntityCache, times(1)).get(cacheKey);
            verify(parentGroupEntityCache, times(1)).put(eq(cacheKey), any());
            verify(ps).executeQuery();
        }
    }

    @Test
    public void testFindParentGroupsByIEntityForCacheHit() throws Exception {
        String cacheKey = entityKey + ":0";
        List<IEntityGroup> expectedGroups = Collections.singletonList(entityGroup);
        try (MockStaticUtil util = new MockStaticUtil()) {
            parentGroupEntityCache.put(cacheKey, expectedGroups);
            verify(parentGroupEntityCache, times(1)).put(any(), any());
            store = new RDBMEntityGroupStore();
            Iterator<IEntityGroup> iterator = store.findParentGroups(entity);
            verify(parentGroupEntityCache, times(1)).get(cacheKey);
            // check this again to make sure it wasn't called again
            verify(parentGroupEntityCache, times(1)).put(any(), any());
            verify(ps, never()).executeQuery();
            verifyResults(iterator, expectedGroups);
        }
    }

    @Test
    public void testFindParentGroupsByIEntityCalledMultipleTimes() throws Exception {
        // This test confirms that calling findParentGroups(IEntity) with the same key  multiple
        // times will check the
        // cache each time but will only write to the cache one time.
        String cacheKey = entityKey + ":0";
        try (MockStaticUtil util = new MockStaticUtil()) {
            // for the purposes of this test, we don't care what is actually returned
            // from the database; we're just confirming that the cache is being
            // accessed the correct number of times
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entity);
            store.findParentGroups(entity);
            store.findParentGroups(entity);
            store.findParentGroups(entity);
            verify(parentGroupEntityCache, times(4)).get(cacheKey);
            verify(parentGroupEntityCache, times(1)).put(eq(cacheKey), any());
        }
    }

    @Test
    public void aSignInRemovesTheGroupsOfThePerson() throws Exception {
        String cacheKey = entityKey + ":0";
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entity);
            assertNotNull(parentGroupEntityCache.get(cacheKey));

            signIn(entityKey);

            assertNull(parentGroupEntityCache.get(cacheKey));
        }
    }

    @Test
    public void aReadFromBeforeASignInIsNotStored() throws Exception {
        String cacheKey = entityKey + ":0";
        when(ps.executeQuery())
                .thenAnswer(
                        invocation -> {
                            signIn("another person");
                            return rs;
                        })
                .thenAnswer(
                        invocation -> {
                            signIn(entityKey);
                            return rs;
                        });
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entity);
            assertNotNull(parentGroupEntityCache.get(cacheKey));

            parentGroupEntityCache.clear();
            store.findParentGroups(entity);
            assertNull(parentGroupEntityCache.get(cacheKey));
        }
    }

    private void signIn(String username) {
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier())
                .thenReturn(new EntityIdentifier(username, IPerson.class));
        final LocalGroupsCacheAuthenticationListener listener =
                new LocalGroupsCacheAuthenticationListener();
        listener.setParentGroupsCache(
                new SourceAwareCache(groupSearchCache, groupSearchCache)); // Any other caches
        listener.setStoredGroupsCache(parentGroupEntityCache);
        listener.userAuthenticated(person);
    }

    @Test
    public void
            testFindParentGroupsByIEntityForCacheHitReturnsIteratorThatDoesNotSupportRemoveMethod()
                    throws Exception {
        String cacheKey = entityKey + ":0";
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            parentGroupEntityCache.put(cacheKey, Collections.singletonList(entityGroup));
            Iterator<IEntityGroup> iterator = store.findParentGroups(entity);
            assertNotNull(iterator);
            assertNotNull(iterator.next());
            assertIteratorDoesNotSupportRemove(iterator);
        }
    }

    @Test
    public void
            testFindParentGroupsByIEntityForCacheMissReturnsIteratorThatDoesNotSupportRemoveMethod()
                    throws Exception {
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            Iterator<IEntityGroup> iterator = store.findParentGroups(entity);
            assertNotNull(iterator);
            assertNotNull(iterator.next());
            assertIteratorDoesNotSupportRemove(iterator);
        }
    }

    @Test
    public void testFindParentGroupsByIEntityGroupForCacheMiss() throws Exception {
        String cacheKey = entityLocalKey + ":0:" + serviceName;
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entityGroup);
            verify(parentGroupEntityGroupCache, times(1)).get(cacheKey);
            verify(parentGroupEntityGroupCache, times(1)).put(eq(cacheKey), any());
            verify(ps).executeQuery();
        }
    }

    @Test
    public void testFindParentGroupsByIEntityGroupForCacheHit() throws Exception {
        String cacheKey = entityLocalKey + ":0:" + serviceName;
        List<IEntityGroup> expectedGroups = Collections.singletonList(entityGroup);
        try (MockStaticUtil util = new MockStaticUtil()) {
            parentGroupEntityGroupCache.put(cacheKey, expectedGroups);
            verify(parentGroupEntityGroupCache, times(1)).put(eq(cacheKey), any());
            store = new RDBMEntityGroupStore();
            Iterator<IEntityGroup> iterator = store.findParentGroups(entityGroup);
            verify(parentGroupEntityGroupCache, times(1)).get(cacheKey);
            // check this again to make sure it wasn't called again
            verify(parentGroupEntityGroupCache, times(1)).put(eq(cacheKey), any());
            verify(ps, never()).executeQuery();
            verifyResults(iterator, expectedGroups);
        }
    }

    @Test
    public void testFindParentGroupsByIEntityGroupCalledMultipleTimes() throws Exception {
        // This test confirms that calling findParentGroups(IEntityGroup) with the same key
        // multiple times will check the cache each time but will only write
        // to the cache one time.
        String cacheKey = entityLocalKey + ":0:" + serviceName;
        try (MockStaticUtil util = new MockStaticUtil()) {
            // for the purposes of this test, we don't care what is actually returned
            // from the database; we're just confirming that the cache is being
            // accessed the correct number of times
            store = new RDBMEntityGroupStore();
            store.findParentGroups(entityGroup);
            store.findParentGroups(entityGroup);
            store.findParentGroups(entityGroup);
            store.findParentGroups(entityGroup);
            verify(parentGroupEntityGroupCache, times(4)).get(cacheKey);
            verify(parentGroupEntityGroupCache, times(1)).put(eq(cacheKey), any());
        }
    }

    @Test
    public void testChangedMembersLoseTheirCachedParentGroups() throws Exception {
        final String entityCacheKey = entityKey + ":0";
        final String groupCacheKey = entityLocalKey + ":0:" + serviceName;
        when(entityGroup.isGroup()).thenReturn(true);
        final EntityGroupImpl parent = mock(EntityGroupImpl.class);
        when(parent.isDirty()).thenReturn(true);
        when(ps.executeUpdate()).thenReturn(1);
        when(parent.getRemovedMembers())
                .thenReturn(new HashMap<>(Collections.singletonMap("entity", entity)));
        when(parent.getAddedMembers())
                .thenReturn(new HashMap<>(Collections.singletonMap("group", entityGroup)));
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            for (boolean membersOnly : new boolean[] {true, false}) {
                parentGroupEntityCache.put(entityCacheKey, Collections.emptyList());
                parentGroupEntityCache.put("other:0", Collections.emptyList());
                parentGroupEntityGroupCache.put(groupCacheKey, Collections.emptyList());
                if (membersOnly) {
                    store.updateMembers(parent);
                } else {
                    store.update(parent);
                }
                assertNull(parentGroupEntityCache.get(entityCacheKey));
                assertNull(parentGroupEntityGroupCache.get(groupCacheKey));
                assertNotNull(parentGroupEntityCache.get("other:0"));
            }
        }
    }

    /** An entity has two identifiers, and its parent groups are cached under the underlying one. */
    @Test
    public void testMembersForgetTheirParentGroups() throws Exception {
        final Cache parentGroups =
                cacheManager.getCache("org.apereo.portal.groups.GroupMemberImpl.parentGroups");
        try (MockStaticUtil util = new MockStaticUtil()) {
            final EntityImpl member = new EntityImpl("12", IPortletDefinition.class);
            parentGroups.put(member.getUnderlyingEntityIdentifier(), Collections.emptySet());
            member.invalidateInParentGroupsCache(Collections.singleton(member));
            assertNull(parentGroups.get(member.getUnderlyingEntityIdentifier()));
        }
    }

    @Test
    public void testMissingCacheFails() throws Exception {
        final SimpleCacheManager without = new SimpleCacheManager();
        without.setCaches(
                Collections.singletonList(
                        new ConcurrentMapCache(PARENT_GROUP_BY_ENTITY_CACHE_NAME)));
        without.afterPropertiesSet();
        when(context.getBean(CacheManager.class)).thenReturn(without);
        try (MockStaticUtil util = new MockStaticUtil()) {
            final IllegalStateException e =
                    assertThrows(IllegalStateException.class, RDBMEntityGroupStore::new);
            assertTrue(
                    e.getMessage().contains(PARENT_GROUP_BY_ENTITY_GROUP_CACHE_NAME)
                            || e.getMessage().contains(SEARCH_CACHE_NAME),
                    e.getMessage());
        }
    }

    private void verifyResults(Iterator<IEntityGroup> iterator, List<IEntityGroup> expectedGroups) {
        assertNotNull(iterator);
        for (IEntityGroup expectedGroup : expectedGroups) {
            assertTrue(iterator.hasNext());
            IEntityGroup group = iterator.next();
            assertNotNull(group);
            assertEquals(expectedGroup, group);
        }
        assertFalse(iterator.hasNext());
    }

    private void assertIteratorDoesNotSupportRemove(Iterator<IEntityGroup> iterator) {
        try {
            iterator.remove();
            fail();
        } catch (UnsupportedOperationException expected) {
        }
    }

    private void setUpCaching() {
        groupSearchCache = spy(createNewCache(SEARCH_CACHE_NAME));
        parentGroupEntityCache = spy(createNewCache(PARENT_GROUP_BY_ENTITY_CACHE_NAME));
        parentGroupEntityGroupCache = spy(createNewCache(PARENT_GROUP_BY_ENTITY_GROUP_CACHE_NAME));
        cacheManager = new SimpleCacheManager();
        // The groups the store builds look up their own caches
        cacheManager.setCaches(
                Arrays.asList(
                        groupSearchCache,
                        parentGroupEntityCache,
                        parentGroupEntityGroupCache,
                        createNewCache("org.apereo.portal.groups.GroupMemberImpl.parentGroups"),
                        createNewCache(
                                "org.apereo.portal.groups.GroupMemberImpl.parentGroups.incomplete"),
                        createNewCache("org.apereo.portal.groups.EntityGroupImpl.children"),
                        createNewCache(
                                "org.apereo.portal.groups.EntityGroupImpl.children.incomplete")));
        cacheManager.afterPropertiesSet();
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
    }

    private Cache createNewCache(String cacheName) {
        return new ConcurrentMapCache(cacheName);
    }

    private void setUpRdbms() throws Exception {
        lenient().when(conn.prepareStatement(anyString())).thenReturn(ps);
        lenient().when(ps.executeQuery()).thenReturn(rs);
        lenient().when(rs.next()).thenReturn(true, false);
        // set to null in order to avoid more mocks in
        // RDBMEntityGroupStore.instanceFromResultSet since we don't care about the results here
        lenient().when(rs.getString(1)).thenReturn("key1");
        lenient().when(rs.getString(2)).thenReturn("ignore-me");
        // value is ignored  by entityTypes.getEntityTypeFromID() (above)
        lenient().when(rs.getInt(3)).thenReturn(1);
        lenient().when(rs.getString(4)).thenReturn("ignore-me");
        lenient().when(rs.getString(5)).thenReturn("ignore-me");
    }

    @Test
    public void testFailedConnectionIsReportedWithItsCauseAttached() {
        try (MockStaticUtil util = new MockStaticUtil()) {
            store = new RDBMEntityGroupStore();
            final Exception cause =
                    new DataAccessResourceFailureException(
                            "no connection", new SQLException("pool is empty"));
            util.rdbmServices.when(RDBMServices::getConnection).thenThrow(cause);

            assertGroupsException(
                    "Problem retrieving containing groups",
                    cause,
                    () -> store.findParentGroups(entity));
            assertGroupsException(
                    "Problem retrieving containing groups",
                    cause,
                    () -> store.findParentGroups(entityGroup));
            assertGroupsException(
                    "Problem retrieving member group keys",
                    cause,
                    () -> store.findMemberGroupKeys(entityGroup));
            assertGroupsException(
                    "Problem retrieving member groups",
                    cause,
                    () -> store.findMemberGroups(entityGroup));
        }
    }

    private static void assertGroupsException(String message, Exception cause, Executable call) {
        final GroupsException e = assertThrows(GroupsException.class, call);
        assertEquals(message, e.getMessage());
        assertSame(cause, e.getCause());
    }

    class MockStaticUtil implements AutoCloseable {
        MockedStatic<ApplicationContextLocator> applicationContextLocator =
                mockStatic(ApplicationContextLocator.class);
        MockedStatic<RDBMServices> rdbmServices = mockStatic(RDBMServices.class);
        MockedStatic<EntityTypesLocator> entityTypesLocator = mockStatic(EntityTypesLocator.class);

        public MockStaticUtil() {
            applicationContextLocator
                    .when(ApplicationContextLocator::getApplicationContext)
                    .thenReturn(context);
            entityTypesLocator.when(EntityTypesLocator::getEntityTypes).thenReturn(entityTypes);
            rdbmServices.when(RDBMServices::getConnection).thenReturn(conn);
        }

        @Override
        public void close() {
            applicationContextLocator.close();
            rdbmServices.close();
            entityTypesLocator.close();
        }
    }
}
