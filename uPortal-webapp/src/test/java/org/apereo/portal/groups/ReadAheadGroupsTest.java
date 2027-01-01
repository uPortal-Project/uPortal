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
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.naming.CompositeName;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Groups and the groups they belong to, read together and one by one. Each query of the store takes
 * a connection or the data source once, so the test counts those.
 */
public class ReadAheadGroupsTest {

    private static final int PORTLET_TYPE = 1;
    private static final int PERSON_TYPE = 2;
    private static final int MANY = 600;

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private Connection database;
    private CacheManager caches;
    private RDBMEntityGroupStore store;
    private ReferenceIndividualGroupService service;
    private ICompositeGroupService composite;
    private int queries;

    @BeforeEach
    public void setUp() throws Exception {
        database = DriverManager.getConnection("jdbc:hsqldb:mem:ReadAheadGroupsTest", "sa", "");
        run("DROP SCHEMA PUBLIC CASCADE");
        run(
                "CREATE TABLE UP_GROUP (GROUP_ID VARCHAR(50), CREATOR_ID VARCHAR(50),"
                        + " ENTITY_TYPE_ID INT, GROUP_NAME VARCHAR(50), DESCRIPTION VARCHAR(50))");
        run(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID VARCHAR(50), MEMBER_SERVICE"
                        + " VARCHAR(50), MEMBER_KEY VARCHAR(50), MEMBER_IS_GROUP CHAR(1))");
        group("campus", PERSON_TYPE);
        group("staff", PERSON_TYPE);
        group("library", PERSON_TYPE);
        group("Mixed", PERSON_TYPE);
        group("alone", PERSON_TYPE);
        group("tools", PORTLET_TYPE);
        group("news", PORTLET_TYPE);
        member("campus", "local", "staff", "T");
        member("campus", "local", "library", "T");
        member("staff", "local", "library", "T");
        // The same key in another group service, and as something that isn't a group
        member("alone", "other", "staff", "T");
        member("alone", "local", "staff", "F");
        member("tools", "local", "news", "T");
        member("tools", "local", "82", "F");
        member("news", "local", "82", "F");

        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(3);
        when(types.getEntityIDFromType(IPortletDefinition.class)).thenReturn(PORTLET_TYPE);
        when(types.getEntityIDFromType(IPerson.class)).thenReturn(PERSON_TYPE);
        doAnswer(
                        call ->
                                call.getArgument(0).equals(PORTLET_TYPE)
                                        ? IPortletDefinition.class
                                        : IPerson.class)
                .when(types)
                .getEntityTypeFromID(anyInt());
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenAnswer(call -> caches);
        statically(EntityTypesLocator.class)
                .when(EntityTypesLocator::getEntityTypes)
                .thenReturn(types);
        statically(ApplicationContextLocator.class)
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);
        final MockedStatic<RDBMServices> rdbm = statically(RDBMServices.class);
        rdbm.when(RDBMServices::getConnection)
                .thenAnswer(
                        call -> {
                            queries++;
                            return database;
                        });
        rdbm.when(RDBMServices::getDataSource)
                .thenAnswer(
                        call -> {
                            queries++;
                            return new SingleConnectionDataSource(database, true);
                        });
        service =
                mock(
                        ReferenceIndividualGroupService.class,
                        withSettings().defaultAnswer(CALLS_REAL_METHODS));
        doNothing().when(service).throwExceptionIfNotInternallyManaged();
        doReturn(false).when(service).cacheInUse();
        doReturn(new CompositeName("local")).when(service).getServiceName();
        composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(call -> service.findParentGroups((IGroupMember) call.getArgument(0)));
        statically(GroupService.class)
                .when(GroupService::getCompositeGroupService)
                .thenReturn(composite);
        restart();
    }

    @AfterEach
    public void tearDown() throws SQLException {
        statics.forEach(MockedStatic::close);
        database.close();
    }

    /** Empty caches. */
    private void restart() {
        caches = new ConcurrentMapCacheManager();
        store = new RDBMEntityGroupStore();
        service.groupFactory = store;
        queries = 0;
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

    private void group(String key, int type) throws SQLException {
        run(
                String.format(
                        "INSERT INTO UP_GROUP VALUES ('%s', 'x', %d, 'Name of %s', 'About %s')",
                        key, type, key, key));
    }

    private void member(String group, String memberService, String key, String isGroup)
            throws SQLException {
        run(
                String.format(
                        "INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('%s', '%s', '%s', '%s')",
                        group, memberService, key, isGroup));
    }

    /** What a check of a permission and its name read of each target. */
    private Map<String, String> read(List<String> keys, boolean ahead) {
        return read(keys, ahead, IPortletDefinition.class);
    }

    private Map<String, String> read(List<String> keys, boolean ahead, Class<?> memberType) {
        restart();
        final Map<String, String> result = new LinkedHashMap<>();
        final ReadAhead readAhead = ahead ? ReadAhead.of(keys) : null;
        try {
            for (String key : keys) {
                final IEntityGroup group = service.primFindGroup(key);
                result.put(key, group == null ? null : describe(group) + ancestors(group));
                result.put(key + " as a member", ancestors(new EntityImpl(key, memberType)));
            }
        } finally {
            if (readAhead != null) {
                readAhead.close();
            }
        }
        return result;
    }

    private static String describe(IEntityGroup group) {
        return String.join(
                "|",
                group.getKey(),
                group.getName(),
                group.getDescription(),
                group.getCreatorID(),
                group.getLeafType().getSimpleName());
    }

    private static String ancestors(IGroupMember member) {
        return member.getAncestorGroups().stream()
                .map(ReadAheadGroupsTest::describe)
                .sorted()
                .collect(Collectors.joining(", ", " in [", "]"));
    }

    @Test
    public void eachGroupIsTheSameAloneAndAhead() {
        final List<String> keys =
                Arrays.asList(
                        "library", "staff", "nothing", "mixed", "Mixed", "alone", "news", "82",
                        "campus", "tools");

        final Map<String, String> alone = read(keys, false);
        final Map<String, String> ahead = read(keys, true);

        assertEquals(alone, ahead);
        assertTrue(alone.get("library").contains("Name of staff"));
        assertTrue(alone.get("library").contains("Name of campus"));
        assertTrue(alone.get("82 as a member").contains("Name of news"));
        assertNull(alone.get("nothing"));
    }

    @Test
    public void readsManyGroupsWithFewQueries() throws SQLException {
        for (int i = 0; i < MANY; i++) {
            group("g" + i, PERSON_TYPE);
            member("campus", "local", "g" + i, "T");
        }
        final List<String> keys =
                IntStream.range(0, MANY).mapToObj(i -> "g" + i).collect(Collectors.toList());

        final Map<String, String> alone = read(keys, false);
        assertTrue(queries >= 3 * MANY);

        assertEquals(alone, read(keys, true));
        // Two lists of up to 500 for each of the three questions, and the parents of campus
        assertEquals(7, queries);
    }

    /**
     * As on MariaDB, MySQL and SQL Server. A person who is stored in two spellings is a member of
     * the groups of both.
     */
    @Test
    public void aMemberInTwoSpellingsHasTheGroupsOfBoth() throws SQLException {
        for (String column :
                List.of(
                        "UP_GROUP_MEMBERSHIP ALTER COLUMN MEMBER_KEY",
                        "UP_GROUP ALTER COLUMN GROUP_ID")) {
            run("ALTER TABLE " + column + " VARCHAR_IGNORECASE(50)");
        }
        member("campus", "local", "Sam", "F");
        member("staff", "local", "sam", "F");
        member("alone", "local", "SAM", "F");
        member("campus", "local", "STAFF", "T");
        final List<String> keys = List.of("sam", "Sam", "SAM", "staff", "library", "Library");

        final Map<String, String> alone = read(keys, false, IPerson.class);
        final Map<String, String> ahead = read(keys, true, IPerson.class);

        assertEquals(alone, ahead);
        for (String group : List.of("campus", "staff", "alone")) {
            assertTrue(ahead.get("sam as a member").contains("Name of " + group));
        }
    }

    /** With the cache of groups on, which another server also evicts from. */
    @Test
    public void whatWasReadAheadIsNotCachedAsAGroup() {
        final List<String> cached = new ArrayList<>();
        doReturn(true).when(service).cacheInUse();
        doReturn(null).when(service).getGroupFromCache(anyString());
        doAnswer(call -> cached.add(((IEntityGroup) call.getArgument(0)).getLocalKey()))
                .when(service)
                .cacheAdd(any());
        try (ReadAhead ahead = ReadAhead.of(List.of("library", "staff"))) {
            final IEntityGroup library = service.findGroup("local.library");
            assertEquals("Name of library", library.getName());
            // Its groups are staff and campus
            service.findParentGroups(library);
            assertEquals(List.of(), cached);

            service.findParentGroups(service.findGroup("local.news"));
            assertEquals(List.of("news", "tools"), cached);
        }
    }

    /** Each group service is asked, and Grouper has no cache of its own. */
    @Test
    public void asksOnceForTheGroupsOfAMemberThatComesAgain() {
        for (boolean ahead : List.of(false, true)) {
            restart();
            clearInvocations(composite);
            final ReadAhead readAhead = ahead ? ReadAhead.of(List.of("82")) : null;
            try {
                for (int i = 0; i < 3; i++) {
                    final IGroupMember portlet = new EntityImpl("82", IPortletDefinition.class);
                    assertEquals(2, portlet.getParentGroups().size());
                }
            } finally {
                if (readAhead != null) {
                    readAhead.close();
                }
            }
            verify(composite, times(1)).findParentGroups(any());
        }
    }

    /** The answer lacks the groups of that source, so nothing may be cached or deleted for it. */
    @Test
    public void eachAnswerSaysWhichSourceWasAway() {
        doAnswer(
                        call -> {
                            SourceFailures.add("grouper", new IllegalStateException());
                            return Collections.emptyIterator();
                        })
                .when(composite)
                .findParentGroups(any());
        try (ReadAhead ahead = ReadAhead.of(List.of("82"))) {
            for (int i = 0; i < 2; i++) {
                try (SourceFailures.Recorder failures = SourceFailures.record()) {
                    new EntityImpl("82", IPortletDefinition.class).getParentGroups();
                    assertEquals(Set.of("grouper"), failures.getSources());
                }
            }
        }
        verify(composite, times(1)).findParentGroups(any());
    }

    @Test
    public void aChangeDropsTheGroupsOfAMember() throws SQLException {
        final IGroupMember portlet = new EntityImpl("82", IPortletDefinition.class);
        try (ReadAhead ahead = ReadAhead.of(List.of("82"))) {
            assertEquals(2, portlet.getParentGroups().size());

            run("DELETE FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = '82'");
            ReadAhead.changed();

            assertEquals(Set.of(), portlet.getParentGroups());
        }
    }

    /** A change on another server evicts from the caches, but not what this thread has read. */
    @Test
    public void whatWasReadAheadIsNotKept() throws SQLException {
        read(List.of("staff", "library"), true);

        run("DELETE FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = 'library'");

        assertEquals(" in []", ancestors(service.primFindGroup("library")));
    }

    @Test
    public void aChangeDropsWhatWasReadAhead() throws SQLException {
        try (ReadAhead ahead = ReadAhead.of(List.of("staff", "library"))) {
            assertTrue(ancestors(service.primFindGroup("staff")).contains("campus"));

            run("DELETE FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = 'library'");
            run("UPDATE UP_GROUP SET GROUP_NAME = 'Books' WHERE GROUP_ID = 'library'");
            RDBMEntityGroupStore.forgetSearches();

            final IEntityGroup library = service.primFindGroup("library");
            assertEquals("Books", library.getName());
            assertEquals(" in []", ancestors(library));
        }
    }
}
