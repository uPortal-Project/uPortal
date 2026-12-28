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
package org.apereo.portal.groups.grouper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;

/**
 * Drives GrouperEntityGroupStore against a local HTTP server that replays Grouper web services
 * answers, so the test does not need a running Grouper. It checks that the store maps the web
 * service answers to uPortal groups and people, and that when the Grouper server is away or slow
 * the store notes the failure through {@link SourceFailures} (MOD-I685), so a user's layout is not
 * treated as if the user had lost those groups.
 *
 * <p>grouperClient reads its server address from grouper.client.properties on the class path; the
 * test resource points it at this fixed local port. The replay bodies follow the Grouper web
 * services REST shapes documented at
 * https://spaces.at.internet2.edu/display/Grouper/Grouper+Web+Services : findGroups, getMembers
 * (people, and groups when the g:gsa source is asked for), getGroups for a subject's parent groups,
 * and hasMember. The headers X-Grouper-success and X-Grouper-resultCode are set because the client
 * reads them to judge the call, not the HTTP status alone.
 *
 * <p>A fixed port is used because grouperClient resolves the address from configuration once and
 * its override maps do not affect grouperClient.webService.url (checked), so a test cannot hand it
 * a chosen free port. Linux sets SO_REUSEADDR, so rebinding the port across tests works.
 */
public class GrouperEntityGroupStoreReplayTest {

    /** Matches the port in src/test/resources/grouper.client.properties. */
    private static final int PORT = 53619;

    private static final String FIND_GROUPS =
            "{\"WsFindGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"groupResults\":["
                    + "{\"name\":\"test:staff\",\"displayName\":\"Staff\",\"description\":\"the staff\",\"uuid\":\"g1\"},"
                    + "{\"name\":\"test:faculty\",\"displayName\":\"Faculty\",\"description\":\"the faculty\",\"uuid\":\"g2\"}"
                    + "]}}";

    private static final String FIND_GROUP_SUB =
            "{\"WsFindGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"groupResults\":[{\"name\":\"test:sub\",\"displayName\":\"Sub\",\"uuid\":\"g3\"}]"
                    + "}}";

    private static final String GET_MEMBERS_PEOPLE =
            "{\"WsGetMembersResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"wsGroup\":{\"name\":\"test:staff\",\"displayName\":\"Staff\",\"uuid\":\"g1\"},"
                    + "\"wsSubjects\":["
                    + "{\"id\":\"jstudent\",\"name\":\"jstudent\",\"sourceId\":\"jdbc\",\"resultCode\":\"SUCCESS\"},"
                    + "{\"id\":\"jfaculty\",\"name\":\"jfaculty\",\"sourceId\":\"jdbc\",\"resultCode\":\"SUCCESS\"}"
                    + "]}]}}";

    private static final String GET_MEMBERS_GROUPS =
            "{\"WsGetMembersResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"wsGroup\":{\"name\":\"test:staff\",\"displayName\":\"Staff\",\"uuid\":\"g1\"},"
                    + "\"wsSubjects\":["
                    + "{\"id\":\"g3\",\"name\":\"test:sub\",\"sourceId\":\"g:gsa\",\"resultCode\":\"SUCCESS\"}"
                    + "]}]}}";

    private static final String GET_GROUPS =
            "{\"WsGetGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"wsGroups\":["
                    + "{\"name\":\"test:staff\",\"displayName\":\"Staff\",\"uuid\":\"g1\"},"
                    + "{\"name\":\"test:faculty\",\"displayName\":\"Faculty\",\"uuid\":\"g2\"}"
                    + "]}]}}";

    // getGroups answer for a subject Grouper does not know: not a transport failure, so the store
    // must treat it as no groups and note nothing.
    private static final String GET_GROUPS_NOT_FOUND =
            "{\"WsGetGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"F\",\"resultCode\":\"SUBJECT_NOT_FOUND\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"F\",\"resultCode\":\"SUBJECT_NOT_FOUND\"}"
                    + "}]}}";

    private static final String HAS_MEMBER =
            "{\"WsHasMemberResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"results\":[{\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"IS_MEMBER\"}}]"
                    + "}}";

    private final GenericApplicationContext context = new GenericApplicationContext();
    private MockedStatic<EntityTypesLocator> entityTypes;
    private MockedStatic<ApplicationContextLocator> appContext;

    private HttpServer server;
    private CountDownLatch release;
    private GrouperEntityGroupStore store;

    @Before
    public void setUp() {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);

        context.getBeanFactory().registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        context.refresh();
        appContext = mockStatic(ApplicationContextLocator.class);
        appContext.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);

        store = new GrouperEntityGroupStore();
    }

    @After
    public void tearDown() {
        if (release != null) {
            release.countDown();
        }
        if (server != null) {
            server.stop(0);
        }
        appContext.close();
        entityTypes.close();
    }

    private void startServer(HttpHandler handler) throws IOException {
        server =
                HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.createContext("/", handler);
        server.start();
    }

    /** The happy-path server, which answers each call by the kind of request it receives. */
    private void startReplayServer() throws IOException {
        startServer(
                (HttpExchange ex) -> {
                    final String request =
                            new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    respond(ex, bodyFor(request), true);
                });
    }

    private static String bodyFor(String request) {
        if (request.contains("WsRestGetMembersRequest")) {
            return request.contains("g:gsa") ? GET_MEMBERS_GROUPS : GET_MEMBERS_PEOPLE;
        }
        if (request.contains("WsRestGetGroupsRequest")) {
            return GET_GROUPS;
        }
        if (request.contains("WsRestHasMemberRequest")) {
            return HAS_MEMBER;
        }
        return request.contains("test:sub") ? FIND_GROUP_SUB : FIND_GROUPS;
    }

    private static void respond(HttpExchange ex, String body, boolean success) throws IOException {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.getResponseHeaders().add("X-Grouper-success", success ? "T" : "F");
        ex.getResponseHeaders()
                .add("X-Grouper-resultCode", success ? "SUCCESS" : "SUBJECT_NOT_FOUND");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private interface Call {
        void run() throws Exception;
    }

    /** Runs a call inside a recorder and returns the sources it noted as failed. */
    private static Set<String> failedSourcesOf(Call call) throws Exception {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            call.run();
            return failures.getSources();
        }
    }

    private static Set<String> keysOfGroups(Iterator<?> it) {
        final Set<String> keys = new HashSet<>();
        while (it.hasNext()) {
            keys.add(((IEntityGroup) it.next()).getLocalKey());
        }
        return keys;
    }

    private static Set<String> keysOfMembers(Iterator<?> it) {
        final Set<String> keys = new HashSet<>();
        while (it.hasNext()) {
            keys.add(((IGroupMember) it.next()).getKey());
        }
        return keys;
    }

    private static IEntityGroup groupNamed(String key) {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getLocalKey()).thenReturn(key);
        when(group.getKey()).thenReturn(key);
        return group;
    }

    // A group found through Grouper carries its full name as the key and its display name as the
    // name.
    @Test
    public void findsAGroupFromGrouper() throws Exception {
        startReplayServer();
        final IEntityGroup group = store.find("test:staff");
        assertNotNull(group);
        assertEquals("test:staff", group.getLocalKey());
        assertEquals("Staff", group.getName());
    }

    // The group picker search maps each returned group to an identifier keyed by its name.
    @Test
    public void searchMapsEachGroupToAnIdentifier() throws Exception {
        startReplayServer();
        final EntityIdentifier[] ids =
                store.searchForGroups("staff", SearchMethod.CONTAINS_CI, IPerson.class);
        final Set<String> keys = new HashSet<>();
        for (EntityIdentifier id : ids) {
            keys.add(id.getKey());
        }
        assertEquals(new HashSet<>(Arrays.asList("test:staff", "test:faculty")), keys);
    }

    // The members of a group map to people keyed by their subject name.
    @Test
    public void listsThePeopleInAGroup() throws Exception {
        startReplayServer();
        assertEquals(
                new HashSet<>(Arrays.asList("jstudent", "jfaculty")),
                keysOfMembers(store.findEntitiesForGroup(groupNamed("test:staff"))));
    }

    // The group members of a group map to their groups, resolved by a follow-up lookup.
    @Test
    public void listsTheMemberGroupsOfAGroup() throws Exception {
        startReplayServer();
        assertEquals(
                new HashSet<>(Arrays.asList("test:sub")),
                keysOfGroups(store.findMemberGroups(groupNamed("test:staff"))));
    }

    // The parent groups of a person come from the getGroups call that decides a user's tabs at
    // sign-in.
    @Test
    public void findsTheParentGroupsOfAPerson() throws Exception {
        startReplayServer();
        final IEntity person = new EntityImpl("jstudent", IPerson.class);
        assertEquals(
                new HashSet<>(Arrays.asList("test:staff", "test:faculty")),
                keysOfGroups(store.findParentGroups(person)));
    }

    // Membership answers IS_MEMBER as true.
    @Test
    public void reportsMembershipFromGrouper() throws Exception {
        startReplayServer();
        assertTrue(store.contains(groupNamed("test:staff"), groupNamed("jstudent")));
    }

    // Grouper refusing the connection: every read method returns nothing and notes the failure as
    // the "Grouper" source, so a caller can tell an outage from a user with no groups. No server is
    // listening on the port here.
    @Test
    public void whenGrouperRefusesTheConnectionTheFailureIsNoted() throws Exception {
        final IEntityGroup group = groupNamed("test:staff");
        final IEntity person = new EntityImpl("jstudent", IPerson.class);
        final Set<String> grouper = new HashSet<>(Arrays.asList("Grouper"));

        assertEquals(grouper, failedSourcesOf(() -> assertNull(store.find("test:staff"))));
        assertEquals(
                grouper,
                failedSourcesOf(
                        () ->
                                assertEquals(
                                        0,
                                        store.searchForGroups(
                                                        "staff",
                                                        SearchMethod.CONTAINS_CI,
                                                        IPerson.class)
                                                .length)));
        assertEquals(
                grouper,
                failedSourcesOf(() -> assertFalse(store.findEntitiesForGroup(group).hasNext())));
        assertEquals(
                grouper,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(person).hasNext())));
        assertEquals(
                grouper,
                failedSourcesOf(() -> assertFalse(store.findMemberGroups(group).hasNext())));
    }

    // A subject Grouper does not know is not a failure: findParentGroups gives no groups and notes
    // nothing, so a user who is simply in no Grouper group does not freeze their layout.
    @Test
    public void whenGrouperDoesNotKnowThePersonNothingIsNoted() throws Exception {
        startServer((HttpExchange ex) -> respond(ex, GET_GROUPS_NOT_FOUND, false));
        final IEntity person = new EntityImpl("ghost", IPerson.class);

        final Set<String> noted =
                failedSourcesOf(() -> assertFalse(store.findParentGroups(person).hasNext()));
        assertTrue("an unknown subject must not be noted as a failure", noted.isEmpty());
    }

    // Grouper accepting the connection but never answering within the read timeout: the store
    // returns nothing and notes the failure. The handler waits on a latch that tearDown releases,
    // so no thread sleeps and the call ends near the two second read timeout, not the ninety second
    // default.
    @Test
    public void whenGrouperIsSlowPastTheTimeoutTheFailureIsNoted() throws Exception {
        release = new CountDownLatch(1);
        startServer(
                (HttpExchange ex) -> {
                    try {
                        release.await(30, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    respond(ex, FIND_GROUPS, true);
                });
        final IEntity person = new EntityImpl("jstudent", IPerson.class);
        final Set<String> grouper = new HashSet<>(Arrays.asList("Grouper"));

        final long findStart = System.currentTimeMillis();
        assertEquals(grouper, failedSourcesOf(() -> assertNull(store.find("test:staff"))));
        assertTrue(
                "find should give up near the 2s read timeout, not the 90s default",
                System.currentTimeMillis() - findStart < 10000);

        final long parentStart = System.currentTimeMillis();
        assertEquals(
                grouper,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(person).hasNext())));
        assertTrue(
                "findParentGroups should give up near the 2s read timeout, not the 90s default",
                System.currentTimeMillis() - parentStart < 10000);
    }

    // contains() has no catch, unlike the other read methods, so when Grouper is away the exception
    // reaches the caller and nothing is noted. No portal code calls this two-argument store method
    // today (membership goes through the in-memory children and findParentGroups), so this pins a
    // latent inconsistency, not a live fault. No server is listening on the port here.
    @Test
    public void containsThrowsWhenGrouperIsAwayAndNotesNothing() throws Exception {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertThrows(
                    Exception.class,
                    () -> store.contains(groupNamed("test:staff"), groupNamed("jstudent")));
            assertTrue(failures.getSources().isEmpty());
        }
    }
}
