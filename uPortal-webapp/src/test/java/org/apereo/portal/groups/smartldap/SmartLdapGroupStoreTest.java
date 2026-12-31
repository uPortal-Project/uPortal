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
package org.apereo.portal.groups.smartldap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import com.unboundid.ldap.listener.interceptor.InMemoryInterceptedSearchEntry;
import com.unboundid.ldap.listener.interceptor.InMemoryInterceptedSearchRequest;
import com.unboundid.ldap.listener.interceptor.InMemoryOperationInterceptor;
import com.unboundid.ldap.sdk.Attribute;
import com.unboundid.ldap.sdk.Control;
import com.unboundid.ldap.sdk.Entry;
import com.unboundid.ldap.sdk.LDAPException;
import com.unboundid.ldap.sdk.Modification;
import com.unboundid.ldap.sdk.ModificationType;
import com.unboundid.ldap.sdk.ResultCode;
import com.unboundid.ldap.sdk.SearchRequest;
import com.unboundid.ldap.sdk.SearchResultEntry;
import com.unboundid.ldap.sdk.controls.SimplePagedResultsControl;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import javax.naming.CommunicationException;
import javax.naming.InterruptedNamingException;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.ldap.LdapContext;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.EntityTestingGroupImpl;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockedStatic;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.ContextMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.DirContextOperations;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.ldap.pool2.factory.PoolConfig;
import org.springframework.ldap.pool2.factory.PooledContextSource;
import org.springframework.ldap.pool2.validation.DefaultDirContextValidator;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * SmartLdap reads a tree of groups from an LDAP directory and lets the portal use them. The test
 * builds the tree from an in-memory directory with the real search and attributes mapper.
 *
 * <p>A group's key is the value of its {@code groupKey} attribute, and a group names its children
 * by their keys in the {@code member} attribute. A person's groups come from a {@code memberOf}
 * attribute, which the person-directory provides.
 *
 * <p>Building a group needs the portal's application context for a cache and the entity types, so
 * the test stands in for both.
 */
// No test may hang the build if a directory never answers. The limit interrupts the thread of the
// test, because the static mocks belong to that thread.
@Timeout(30)
public class SmartLdapGroupStoreTest {

    private static final String BASE = "ou=groups,dc=example,dc=edu";

    private InMemoryDirectoryServer directory;
    private LdapContextSource source;
    private volatile int entriesPerAnswer;
    private volatile int membersPerAnswer;
    private volatile boolean restIsMissing;
    private volatile boolean pagesAreUnknown;
    private volatile int entriesUntilDisconnect;
    private volatile int searches;
    private GenericApplicationContext context;
    private MockedStatic<ApplicationContextLocator> applicationContext;
    private MockedStatic<EntityTypesLocator> entityTypes;
    private PersonAttributeSource personAttributeDao;

    @BeforeEach
    public void setUp() {
        context = new GenericApplicationContext();
        context.getBeanFactory().registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        context.refresh();
        applicationContext = mockStatic(ApplicationContextLocator.class);
        applicationContext
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);

        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(IPerson.class)).thenReturn(Integer.valueOf(1));
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);

        personAttributeDao = mock(PersonAttributeSource.class);
    }

    @AfterEach
    public void tearDown() {
        if (entityTypes != null) {
            entityTypes.close();
        }
        if (applicationContext != null) {
            applicationContext.close();
        }
        if (context != null) {
            context.close();
        }
        if (directory != null) {
            directory.shutDown(true);
        }
    }

    @Test
    public void aGroupListsItsMemberGroups() throws Exception {
        final SmartLdapGroupStore store =
                store(
                        group("everyone", key("staff"), key("teachers")),
                        group("staff"),
                        group("teachers"));

        assertEquals(
                new HashSet<>(Arrays.asList(key("staff"), key("teachers"))),
                memberKeys(store, "everyone"));
        assertTrue(memberKeys(store, "staff").isEmpty());
    }

    @Test
    public void aGroupInAGroupReachesTheTopThroughItsParents() throws Exception {
        final SmartLdapGroupStore store =
                store(
                        group("everyone", key("teachers")),
                        group("teachers", key("math")),
                        group("math"));

        final Set<String> parents = parentKeys(store, store.find(key("math")));
        assertTrue(parents.contains(key("teachers")));
        assertTrue(parents.contains(key("everyone")));
    }

    @Test
    public void aCircularReferenceDoesNotLoop() throws Exception {
        final SmartLdapGroupStore store =
                store(group("loopA", key("loopB")), group("loopB", key("loopA")));

        assertNotNull(store.find(key("loopA")));
        assertNotNull(store.find(key("loopB")));
        // Walking the parents of either one ends rather than looping forever
        parentKeys(store, store.find(key("loopA")));
        parentKeys(store, store.find(key("loopB")));
    }

    @Test
    public void aMemberThatIsNotInTheDirectoryIsLeftOut() throws Exception {
        final SmartLdapGroupStore store =
                store(group("team", key("ghost"), key("real")), group("real"));

        assertEquals(Collections.singleton(key("real")), memberKeys(store, "team"));
    }

    @Test
    public void aKeyWithACommaOrBackslashIsKept() throws Exception {
        final String odd = "cn=Smith\\, John \\\\ Co," + BASE;
        final SmartLdapGroupStore store = store(group("parent", odd), oddGroup(odd));

        assertNotNull(store.find(odd));
        assertEquals(Collections.singleton(odd), memberKeys(store, "parent"));
    }

    @Test
    public void aPersonsGroupsComeFromTheMemberOfAttribute() throws Exception {
        memberOf("alice", key("staff"));
        final SmartLdapGroupStore store = store(group("everyone", key("staff")), group("staff"));

        final Set<String> groups = parentKeys(store, new EntityImpl("alice", IPerson.class));
        assertTrue(groups.contains(key("staff")));
        assertTrue(groups.contains(key("everyone")));
    }

    @Test
    public void aGroupOfThePersonThatIsNotInTheTreeIsLeftOut() throws Exception {
        memberOf("alice", key("not-loaded"), key("staff"));
        final SmartLdapGroupStore store = store(group("staff"));

        final Set<Object> groups = new HashSet<>();
        store.findParentGroups(new EntityImpl("alice", IPerson.class))
                .forEachRemaining(groups::add);

        assertEquals(
                new HashSet<>(
                        Arrays.asList(
                                store.find(key("staff")),
                                store.find(SmartLdapGroupStore.ROOT_KEY))),
                groups);
    }

    @Test
    public void aPersonsGroupIsFoundByAnotherSpellingOfItsDn() throws Exception {
        final SmartLdapGroupStore store = store(group("staff"));

        for (final String spelling :
                Arrays.asList(
                        "CN=Staff,OU=Groups,DC=example,DC=edu",
                        "cn=staff, ou=groups, dc=example, dc=edu")) {
            memberOf("alice", spelling);
            assertTrue(
                    parentKeys(store, new EntityImpl("alice", IPerson.class))
                            .contains(key("staff")),
                    spelling);
        }
    }

    @Test
    public void aMemberGroupIsFoundByAnotherSpellingOfItsDn() throws Exception {
        final SmartLdapGroupStore store =
                store(group("everyone", "CN=Staff, OU=Groups, DC=example, DC=edu"), group("staff"));

        assertEquals(Collections.singleton(key("staff")), memberKeys(store, "everyone"));
        assertTrue(parentKeys(store, store.find(key("staff"))).contains(key("everyone")));
    }

    @Test
    public void resolvingMemberGroupsReturnsItsConnectionsToThePool() throws Exception {
        final String[] members = new String[10];
        for (int i = 0; i < members.length; i++) {
            members[i] = "uid=person" + i + ",ou=people,dc=example,dc=edu";
        }
        final SmartLdapGroupStore store = store(group("staff", members));
        final PoolConfig poolConfig = new PoolConfig();
        poolConfig.setMaxTotal(2);
        poolConfig.setMaxWaitMillis(100);
        final PooledContextSource pool = new PooledContextSource(poolConfig);
        pool.setContextSource(source);
        store.setLdapContext(pool);
        store.setResolveMemberGroups(true);
        store.setResolveDn("dc=example,dc=edu");

        ReflectionTestUtils.invokeMethod(store, "buildGroupsTree");

        assertEquals(0, pool.getNumActive());
        pool.destroy();
    }

    @Test
    public void theDnOfTheEntryIsTheKeyWithoutAnAttributeForIt() throws Exception {
        final SmartLdapGroupStore store = store(group("everyone", key("staff")), group("staff"));
        store.setAttributesMapper(mapper("distinguishedName"));

        build(store);

        assertEquals(Collections.singleton(key("staff")), memberKeys(store, "everyone"));
    }

    @Test
    public void membersAreNotUsedUnlessTheSettingSaysSo() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", "alice"));

        assertTrue(groupsOf(store, "alice").isEmpty());
    }

    @Test
    public void aPersonIsInTheGroupsThatListTheUserName() throws Exception {
        final SmartLdapGroupStore store =
                store(
                        group("everyone", key("staff")),
                        group("staff", "alice"),
                        group("other", "bob"));
        useMembers(store);

        assertEquals(inGroups("staff", "everyone"), groupsOf(store, "alice"));
        assertTrue(groupsOf(store, "ALICE").isEmpty());
    }

    @Test
    public void aPersonIsInTheGroupsThatListTheDnOfTheAttribute() throws Exception {
        attribute("alice", "distinguishedName", "UID=Alice, OU=People, DC=example, DC=edu");
        final SmartLdapGroupStore store =
                store(
                        group("staff", personDn("alice")),
                        group("other", "uid=alice,ou=former,dc=example,dc=edu"));
        useMembers(store);

        assertEquals(inGroups("staff"), groupsOf(store, "alice"));
    }

    @Test
    public void aPersonIsInTheGroupsThatListTheDnFoundInTheDirectory() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", personDn("alice")));
        person("alice");
        person("bob");
        useMembers(store);
        store.setPersonFilter("(uid={0})");

        assertEquals(inGroups("staff"), groupsOf(store, "alice"));
        assertTrue(groupsOf(store, "bob").isEmpty());
        assertTrue(groupsOf(store, "nobody").isEmpty());
    }

    @Test
    public void aUserNameIsNoPartOfTheFilter() throws Exception {
        final String odd = "a*(b)\\c";
        final SmartLdapGroupStore store =
                store(group("staff", personDn("alice")), group("odd", personDn("odd")));
        person("alice");
        directory.add(
                new Entry(
                        personDn("odd"),
                        new Attribute("objectClass", "person"),
                        new Attribute("uid", odd)));
        useMembers(store);
        store.setPersonFilter("(uid={0})");

        assertEquals(inGroups("odd"), groupsOf(store, odd));
        for (final String name : Arrays.asList("*", "a*", "alice)(uid=*", "alice\\", "(", ")")) {
            assertTrue(groupsOf(store, name).isEmpty(), name);
        }
    }

    @Test
    public void aUserNameThatLooksLikeADnGivesNoGroups() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", personDn("alice")));
        useMembers(store);

        assertTrue(groupsOf(store, personDn("alice")).isEmpty());
    }

    @Test
    public void aFilterThatFindsTwoPeopleGivesNoGroups() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", personDn("alice")));
        person("alice");
        directory.add(
                "dn: uid=alice,dc=example,dc=edu", "objectClass: person", "uid: alice", "sn: Two");
        useMembers(store);
        store.setPersonFilter("(uid={0})");

        assertTrue(groupsOf(store, "alice").isEmpty());

        store.setPersonBaseDn("ou=people,dc=example,dc=edu");
        assertEquals(inGroups("staff"), groupsOf(store, "alice"));
    }

    @Test
    public void aSearchForThePersonThatFailsIsAFailureOfTheSource() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", personDn("alice")));
        person("alice");
        useMembers(store);
        store.setPersonFilter("(uid={0})");
        store.setPersonFailurePauseSeconds(0);

        directory.shutDown(false);
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertTrue(groupsOf(store, "alice").isEmpty());
            assertEquals(Collections.singleton("SmartLdap"), failures.getSources());
        }

        // and nothing remembers it
        directory.startListening();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.afterPropertiesSet();
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals(inGroups("staff"), groupsOf(store, "alice"));
            assertTrue(failures.isEmpty());
        }
    }

    @Test
    public void aDirectoryThatIsAwayIsNotAskedForEachKnownPerson() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final AtomicLong seconds = new AtomicLong();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, seconds);
        assertEquals(2, connections.connectionRequests());

        connections.setDelegate(null);
        for (String name : Arrays.asList("alice", "bob", "alice")) {
            assertKeepsGroups(name, store);
        }
        assertEquals(3, connections.connectionRequests());

        seconds.set(9);
        assertKeepsGroups("bob", store);
        assertEquals(3, connections.connectionRequests(), "still the pause");

        seconds.set(10);
        assertKeepsGroups("bob", store);
        assertEquals(4, connections.connectionRequests(), "one try after the pause");

        connections.setDelegate(source);
        seconds.set(20);
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals(inGroups("staff"), groupsOf(store, "alice"));
            assertTrue(failures.isEmpty());
        }

        // Two people at once again
        final CountDownLatch release = new CountDownLatch(1);
        connections.blockOn(release);
        final Thread alice =
                new Thread(() -> ReflectionTestUtils.invokeMethod(store, "findPersonDn", "alice"));
        alice.start();
        while (connections.connectionRequests() < 6 && alice.isAlive()) {
            Thread.sleep(10);
        }
        connections.blockOn(null);
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals(inGroups("other"), groupsOf(store, "bob"));
            assertTrue(failures.isEmpty());
        }
        assertTrue(alice.isAlive(), "alice is still waiting");
        release.countDown();
        alice.join();
    }

    @Test
    public void aPersonWhoIsNotKnownIsSearchedDuringThePause() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());
        directory.modify(
                key("staff"), new Modification(ModificationType.ADD, "member", personDn("carol")));
        person("carol");
        build(store);

        connections.setDelegate(null);
        assertKeepsGroups("alice", store);
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertTrue(groupsOf(store, "carol").isEmpty());
            assertEquals(Collections.singleton("SmartLdap"), failures.getSources());
        }

        connections.setDelegate(source);
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals(inGroups("staff"), groupsOf(store, "carol"));
            assertTrue(failures.isEmpty());
        }
    }

    @Test
    public void aPersonWhoIsGoneIsNotKnownAnyMore() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());
        directory.delete(personDn("bob"));
        assertTrue(groupsOf(store, "bob").isEmpty());

        connections.setDelegate(null);

        assertTrue(groupsOf(store, "bob").isEmpty());
    }

    /** A login can get a new owner. */
    @Test
    public void aPersonIsKnownForADay() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final AtomicLong seconds = new AtomicLong();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, seconds);
        connections.setDelegate(null);

        // A search that fails doesn't make it longer
        seconds.set(TimeUnit.DAYS.toSeconds(1) - 1);
        assertKeepsGroups("alice", store);
        seconds.set(TimeUnit.DAYS.toSeconds(1));
        assertNoGroups("alice", store);
        assertNoGroups("bob", store);

        connections.setDelegate(source);
        assertEquals(inGroups("staff"), groupsOf(store, "alice"));
        connections.setDelegate(null);
        seconds.addAndGet(TimeUnit.DAYS.toSeconds(1) - 1);
        assertKeepsGroups("alice", store);
    }

    /** The day is over while the search waits. */
    @Test
    public void aPersonIsKnownForADayWhenTheSearchFails() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final AtomicLong seconds = new AtomicLong();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, seconds);
        seconds.set(TimeUnit.DAYS.toSeconds(1) - 1);
        connections.setDelegate(
                failing(
                        () -> {
                            seconds.set(TimeUnit.DAYS.toSeconds(1));
                            return new IllegalStateException(
                                    new CommunicationException("read timed out"));
                        }));

        assertNoGroups("alice", store);
    }

    @Test
    public void aSlowOldAnswerBringsNobodyBack() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final AtomicLong seconds = new AtomicLong();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, seconds);
        final DirContext slow = mock(DirContext.class);
        when(slow.search(anyString(), anyString(), any(SearchControls.class)))
                .thenAnswer(
                        call -> {
                            final Object found =
                                    source.getReadOnlyContext()
                                            .search(
                                                    call.<String>getArgument(0),
                                                    call.<String>getArgument(1),
                                                    call.<SearchControls>getArgument(2));
                            seconds.set(2);
                            directory.delete(personDn("alice"));
                            connections.setDelegate(source);
                            assertTrue(groupsOf(store, "alice").isEmpty());
                            seconds.set(3);
                            return found;
                        });
        final ContextSource old = mock(ContextSource.class);
        when(old.getReadOnlyContext()).thenReturn(slow);
        connections.setDelegate(old);
        seconds.set(1);

        assertEquals(inGroups("staff"), groupsOf(store, "alice"), "the old answer");

        connections.setDelegate(null);
        assertNoGroups("alice", store);
    }

    /** The directory isn't away, but this search has no answer. */
    @Test
    public void aSearchWithoutAnAnswerKeepsTheGroupsToo() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());

        connections.setDelegate(
                failing(
                        () ->
                                new IllegalStateException(
                                        new NoSuchElementException("Timeout waiting"))));
        assertKeepsGroups("alice", store);
        connections.setDelegate(
                failing(() -> new IllegalStateException(new InterruptedNamingException())));
        assertKeepsGroups("alice", store);
        connections.setDelegate(
                failing(
                        () -> {
                            connections.setDelegate(source);
                            assertEquals(inGroups("other"), groupsOf(store, "bob"));
                            return new IllegalStateException(
                                    new CommunicationException("read timed out"));
                        }));
        assertKeepsGroups("alice", store);

        assertEquals(inGroups("staff"), groupsOf(store, "alice"), "no pause");
        assertEquals(7, connections.connectionRequests());

        store.setPersonFailurePauseSeconds(0);
        connections.setDelegate(null);
        assertNoGroups("alice", store);
    }

    private static ContextSource failing(Supplier<RuntimeException> failure) {
        final ContextSource failing = mock(ContextSource.class);
        when(failing.getReadOnlyContext())
                .thenAnswer(
                        call -> {
                            throw failure.get();
                        });
        return failing;
    }

    @Test
    public void aLoginInAnotherCaseIsForgottenToo() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());
        assertEquals(inGroups("other"), groupsOf(store, "BOB"));

        connections.setDelegate(null);
        assertNoGroups("bob", store); // It could be somebody else

        connections.setDelegate(source);
        directory.delete(personDn("bob"));
        assertTrue(groupsOf(store, "bob").isEmpty());
        connections.setDelegate(null);
        assertNoGroups("BOB", store);
    }

    @Test
    public void anErrorOfTheDirectoryIsNoOutage() throws Exception {
        final SmartLdapGroupStore store =
                storeOfKnownPeople(new ControllableContextSource(), new AtomicLong());

        store.setPersonBaseDn("ou=nowhere,dc=example,dc=edu");

        assertNoGroups("alice", store);
        assertNoGroups("bob", store);
    }

    @Test
    public void aPersonWhoIsMovedIsKnownByTheNewDn() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());
        directory.delete(personDn("alice"));
        directory.add(
                new Entry(
                        "cn=moved,ou=people,dc=example,dc=edu",
                        new Attribute("objectClass", "person"),
                        new Attribute("uid", "alice")));
        assertTrue(groupsOf(store, "alice").isEmpty());

        connections.setDelegate(null);

        assertNoGroups("alice", store);
    }

    @Test
    public void thePauseCanBeSet() throws Exception {
        final ControllableContextSource connections = new ControllableContextSource();
        final AtomicLong seconds = new AtomicLong();
        final SmartLdapGroupStore store = storeOfKnownPeople(connections, seconds);
        store.setPersonFailurePauseSeconds(3);
        connections.setDelegate(null);

        assertKeepsGroups("alice", store);
        seconds.set(2);
        assertKeepsGroups("alice", store);
        assertEquals(3, connections.connectionRequests());
        seconds.set(3);
        assertKeepsGroups("alice", store);
        assertEquals(4, connections.connectionRequests());
    }

    @Test
    public void onlySomePeopleAreRemembered() throws Exception {
        final SmartLdapGroupStore store =
                storeOfKnownPeople(new ControllableContextSource(), new AtomicLong());
        @SuppressWarnings("unchecked")
        final Map<String, Object> known =
                (Map<String, Object>) ReflectionTestUtils.getField(store, "knownDns");
        final Object someone = known.get("alice");
        for (int i = 0; i < 10_010; i++) {
            known.put("person" + i, someone);
        }
        assertEquals(10_000, known.size());
    }

    @Test
    public void aDirectoryThatNeverAnswersIsAway() throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            final LdapContextSource timed = new LdapContextSource();
            timed.setUrl("ldap://localhost:" + silent.getLocalPort());
            timed.setUserDn("cn=portal");
            timed.setPassword("portal");
            timed.setBaseEnvironmentProperties(
                    Map.of(
                            "com.sun.jndi.ldap.connect.timeout", "200",
                            "com.sun.jndi.ldap.read.timeout", "200"));
            timed.afterPropertiesSet();
            final ControllableContextSource connections = new ControllableContextSource();
            final SmartLdapGroupStore store = storeOfKnownPeople(connections, new AtomicLong());
            connections.setDelegate(timed);

            assertKeepsGroups("alice", store);
            assertKeepsGroups("bob", store);

            assertEquals(3, connections.connectionRequests());
        }
    }

    /** Alice is in "staff" and bob in "other". Only the search for their DNs uses the source. */
    private SmartLdapGroupStore storeOfKnownPeople(
            ControllableContextSource people, AtomicLong seconds) throws Exception {
        final SmartLdapGroupStore store =
                store(group("staff", personDn("alice")), group("other", personDn("bob")));
        person("alice");
        person("bob");
        useMembers(store);
        store.setPersonFilter("(uid={0})");
        store.setNanoTime(() -> TimeUnit.SECONDS.toNanos(seconds.get()));
        people.setDelegate(source);
        store.setLdapContext(people);
        assertEquals(inGroups("staff"), groupsOf(store, "alice"));
        assertEquals(inGroups("other"), groupsOf(store, "bob"));
        return store;
    }

    private void assertNoGroups(String name, SmartLdapGroupStore store) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertTrue(groupsOf(store, name).isEmpty(), name);
            assertEquals(Collections.singleton("SmartLdap"), failures.getSources(), name);
        }
    }

    private void assertKeepsGroups(String name, SmartLdapGroupStore store) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals(inGroups(name.equals("alice") ? "staff" : "other"), groupsOf(store, name));
            assertEquals(Collections.singleton("SmartLdap"), failures.getSources(), name);
        }
    }

    @Test
    public void aPersonWithoutADnIsLoggedOnce() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", personDn("alice")));
        useMembers(store);
        final Logger logger = (Logger) LoggerFactory.getLogger(SmartLdapGroupStore.class);
        final ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try {
            groupsOf(store, "alice");
            groupsOf(store, "bob");
        } finally {
            logger.detachAppender(log);
        }

        final List<ILoggingEvent> warnings = new ArrayList<>(log.list);
        warnings.removeIf(event -> !event.getLevel().equals(Level.WARN));
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).getFormattedMessage().contains("ldap.smartLdap.personFilter"));
    }

    @Test
    public void membersWorkWithShortKeysAndWithTheListOfPeople() throws Exception {
        attribute("alice", "distinguishedName", personDn("alice"));
        final SmartLdapGroupStore store =
                store(group("everyone", key("staff")), group("staff", personDn("alice")));
        store.setAttributesMapper(mapper("cn"));
        store.setChildGroupKeyRegex("cn=(.*)," + BASE);
        useMembers(store);
        assertEquals(new HashSet<>(Arrays.asList("staff", "everyone")), groupsOf(store, "alice"));

        store.setAttributesMapper(mapper("groupKey"));
        store.setChildGroupKeyRegex(null);
        store.setDisplayPersonMembers(true);
        build(store);
        assertEquals(inGroups("staff", "everyone"), groupsOf(store, "alice"));
        assertTrue(store.findEntitiesForGroup(store.find(key("staff"))).hasNext());
    }

    @Test
    public void aBaseThatDoesNotExistIsNamed() throws Exception {
        final SmartLdapGroupStore store = store(group("staff"));
        source.setBase("dc=example,dc=edu");
        source.afterPropertiesSet();

        // the DN twice, as in ou=groups,dc=example,dc=edu,dc=example,dc=edu
        final Throwable failure =
                assertThrows(
                        Throwable.class,
                        () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
        assertTrue(
                ExceptionUtils.getStackTrace(failure).contains("no entry '" + BASE + "'"),
                failure.toString());

        store.setBaseGroupDn("ou=groups");
        build(store);
        assertNotNull(store.find(key("staff")));
    }

    @Test
    public void aWrongSettingIsRefused() {
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        assertThrows(IllegalArgumentException.class, () -> store.setPersonGroupsFrom("member"));
        assertThrows(IllegalArgumentException.class, () -> store.setPersonFilter("(uid=alice)"));
    }

    @Test
    public void moreGroupsThanOnePageAreAllRead() throws Exception {
        final Entry[] groups = new Entry[25];
        for (int i = 0; i < groups.length; i++) {
            groups[i] = group("group" + i);
        }
        final SmartLdapGroupStore store = store(groups);
        onlyPagesOf(10);

        store.setPageSize(10);
        build(store);

        for (int i = 0; i < groups.length; i++) {
            assertNotNull(store.find(key("group" + i)));
        }
    }

    @Test
    public void moreGroupsThanTheDirectoryGivesAreAnError() throws Exception {
        final Entry[] groups = new Entry[25];
        for (int i = 0; i < groups.length; i++) {
            groups[i] = group("group" + i);
        }
        final SmartLdapGroupStore store = store(groups);
        onlyPagesOf(10);

        store.setPageSize(0);
        final Throwable failure =
                assertThrows(
                        Throwable.class,
                        () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));

        assertTrue(
                ExceptionUtils.getStackTrace(failure)
                        .contains("stopped at its size limit after 10 groups"),
                failure.toString());
    }

    @Test
    public void aRefreshAtTheSizeLimitKeepsTheGroupsFromBefore() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        store.setPageSize(0);
        onlyPagesOf(1);

        ReflectionTestUtils.setField(store, "lastTreeRefreshTime", Long.valueOf(0L));
        store.find(key("a"));
        for (final Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().equals("SmartLdap Refresh Worker")) {
                thread.join();
            }
        }

        assertNotNull(store.find(key("a")));
        assertNotNull(store.find(key("b")));
        assertNotNull(store.find(key("c")));
    }

    @Test
    public void memberGroupsOfAGroupWithSpecialCharactersAreRead() throws Exception {
        final String odd = "cn=Smith\\, John * (Co," + BASE;
        final String other = "cn=other,ou=other,dc=example,dc=edu";
        final Entry parent = oddGroup(odd);
        parent.addAttribute("member", other);
        final SmartLdapGroupStore store = store(parent);
        directory.add("dn: ou=other,dc=example,dc=edu", "objectClass: organizationalUnit");
        final Entry child = group("other");
        child.setDN(other);
        child.setAttribute("groupKey", other);
        child.addAttribute("memberOf", odd);
        directory.add(child);
        store.setResolveMemberGroups(true);
        store.setResolveDn("ou=other,dc=example,dc=edu");

        build(store);

        assertEquals(
                Collections.singletonList(other),
                Arrays.asList(store.findMemberGroupKeys(store.find(odd))));
    }

    @Test
    public void aLimitForTheMemberGroupsOfAGroupIsAnError() throws Exception {
        final SmartLdapGroupStore store =
                store(group("everyone", "cn=elsewhere,ou=other,dc=example,dc=edu"));
        directory.add("dn: ou=other,dc=example,dc=edu", "objectClass: organizationalUnit");
        for (int i = 0; i < 5; i++) {
            final Entry entry = group("other" + i);
            entry.setDN("cn=other" + i + ",ou=other,dc=example,dc=edu");
            entry.addAttribute("memberOf", key("everyone"));
            directory.add(entry);
        }
        store.setResolveMemberGroups(true);
        store.setResolveDn("ou=other,dc=example,dc=edu");
        store.setPageSize(0);
        onlyPagesOf(3);

        final Throwable failure =
                assertThrows(
                        Throwable.class,
                        () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));

        assertTrue(
                ExceptionUtils.getStackTrace(failure)
                        .contains("stopped at its size limit after 3 groups"),
                failure.toString());
    }

    @Test
    public void aDirectoryWithoutPagesAnswersAllAtOnce() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        pagesAreUnknown = true;
        store.setPageSize(1);

        build(store);

        assertNotNull(store.find(key("a")));
        assertNotNull(store.find(key("b")));
        assertNotNull(store.find(key("c")));
    }

    @Test
    public void aContextMapperCanReadTheGroups() throws Exception {
        final SmartLdapGroupStore store = store(group("everyone", key("staff")), group("staff"));
        store.setAttributesMapper(null);
        store.setContextMapper(
                (ContextMapper<LdapRecord>)
                        entry -> {
                            final DirContextOperations context = (DirContextOperations) entry;
                            final IEntityGroup group =
                                    new EntityTestingGroupImpl(
                                            context.getNameInNamespace(), IPerson.class);
                            group.setCreatorID("System");
                            group.setName(context.getStringAttribute("cn"));
                            final String[] members = context.getStringAttributes("member");
                            return new LdapRecord(
                                    group,
                                    members == null
                                            ? Collections.emptyList()
                                            : Arrays.asList(members));
                        });

        build(store);

        assertEquals(Collections.singleton(key("staff")), memberKeys(store, "everyone"));
    }

    @Test
    public void membersInRangesAreAllRead() throws Exception {
        final String[] members = new String[35];
        for (int i = 0; i < members.length; i++) {
            members[i] = "uid=person" + i + ",ou=people,dc=example,dc=edu";
        }
        members[0] = key("first");
        members[34] = key("last");
        final SmartLdapGroupStore store =
                store(group("big", members), group("first"), group("last"));
        rangesOf(10);

        store.setDisplayPersonMembers(true);
        build(store);

        assertEquals(
                new HashSet<>(Arrays.asList(key("first"), key("last"))), memberKeys(store, "big"));
        final Set<Object> people = new HashSet<>();
        store.findEntitiesForGroup(store.find(key("big"))).forEachRemaining(people::add);
        assertEquals(33, people.size());
    }

    @Test
    public void theGroupsAfterALargeGroupAreRead() throws Exception {
        final SmartLdapGroupStore store =
                store(group("a", key("x"), key("y"), key("z")), group("x"), group("y"), group("z"));
        onlyPagesOf(2);
        rangesOf(1);
        store.setPageSize(1);

        build(store);

        assertEquals(
                new HashSet<>(Arrays.asList(key("x"), key("y"), key("z"))), memberKeys(store, "a"));
    }

    @Test
    public void aRangeWithoutItsRestIsAnError() throws Exception {
        final SmartLdapGroupStore store =
                store(group("big", key("a"), key("b"), key("c")), group("c"));
        rangesOf(2);
        restIsMissing = true;

        assertThrows(
                Throwable.class, () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
    }

    @Test
    public void aPooledConnectionAsksForNoPagesAfterwards() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        final PoolConfig poolConfig = new PoolConfig();
        poolConfig.setMaxTotal(1);
        final PooledContextSource pool = new PooledContextSource(poolConfig);
        pool.setContextSource(source);
        store.setLdapContext(pool);
        store.setPageSize(1);

        build(store);

        assertNotNull(store.find(key("c")));
        assertEquals(0, pool.getNumActive());
        final LdapContext context = (LdapContext) pool.getReadOnlyContext();
        final LdapContext fresh = (LdapContext) source.getReadOnlyContext();
        assertArrayEquals(fresh.getRequestControls(), context.getRequestControls());
        fresh.close();
        context.close();
        pool.destroy();
    }

    /** The pool in the ldapContext.xml of uPortal 5, whose connections can't ask for pages. */
    @Test
    public void theOldPoolReadsAllGroupsAtOnce() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        final Object pool =
                BeanUtils.instantiateClass(
                        Class.forName(
                                "org.springframework.ldap.pool.factory.PoolingContextSource"));
        ReflectionTestUtils.invokeSetterMethod(pool, "contextSource", source, ContextSource.class);
        store.setLdapContext((ContextSource) pool);
        store.setPageSize(1);

        build(store);

        assertNotNull(store.find(key("a")));
        assertNotNull(store.find(key("c")));
        ((DisposableBean) pool).destroy();
    }

    @Test
    public void aRestartOfTheDirectoryLeavesNoDeadConnectionInThePool() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        store.setPageSize(1);
        final PooledContextSource pool = pool(true);
        store.setLdapContext(pool);
        build(store);

        directory.closeAllConnections(false);

        build(store);
        assertNotNull(store.find(key("c")));
        directory.closeAllConnections(false);
        assertTrue(canRead(pool));
        pool.destroy();
    }

    @Test
    public void aConnectionThatBreaksIsNotUsedAgain() throws Exception {
        final SmartLdapGroupStore store = store(group("a"), group("b"), group("c"));
        store.setPageSize(1);
        final PooledContextSource pool = pool(false); // nothing else checks the connections
        store.setLdapContext(pool);
        build(store);

        // before the search
        directory.closeAllConnections(false);
        assertThrows(
                Throwable.class, () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
        assertTrue(canRead(pool));

        // in the middle of an answer
        store.setPageSize(10);
        entriesUntilDisconnect = 2;
        assertThrows(
                Throwable.class, () -> ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
        assertTrue(canRead(pool));
        build(store);
        assertEquals(0, pool.getNumActive());
        pool.destroy();
    }

    @Test
    public void theErrorOfTheSearchIsTheOneReported() throws Exception {
        final LdapContext context = mock(LdapContext.class);
        when(context.search(anyString(), anyString(), any(SearchControls.class)))
                .thenThrow(new CommunicationException("the search"));
        doNothing()
                .doThrow(new CommunicationException("the controls"))
                .when(context)
                .setRequestControls(any());
        final ContextSource broken = mock(ContextSource.class);
        when(broken.getReadOnlyContext()).thenReturn(context);

        final Throwable failure =
                assertThrows(
                        org.springframework.ldap.CommunicationException.class,
                        () -> new SmartLdapSearch(broken, 10).search(BASE, "(cn=a)", null));

        assertEquals("the search", ExceptionUtils.getRootCause(failure).getMessage());
        verify(context).close();
    }

    @Test
    public void theNameOfAGroupIsItsKey() throws Exception {
        final Entry staff = group("staff");
        staff.setAttribute("description", "Everybody who works here");
        final SmartLdapGroupStore store = store(staff, group("other"));

        assertEquals(key("staff"), store.find(key("staff")).getName());
        assertEquals("Everybody who works here", store.find(key("staff")).getDescription());
        assertEquals("other (from the directory)", store.find(key("other")).getDescription());
    }

    @Test
    public void aSearchFindsAGroupByItsDnAndByItsName() throws Exception {
        final SmartLdapGroupStore store = store(group("staff"), group("other"));

        for (final IGroupConstants.SearchMethod method : IGroupConstants.SearchMethod.values()) {
            for (final String query :
                    Arrays.asList(
                            "staff", key("staff"), "CN=Staff, OU=Groups, DC=example, DC=edu")) {
                assertEquals(
                        Collections.singletonList(key("staff")),
                        search(store, query, method),
                        method + " " + query);
            }
        }
        // a part of the DN would find every group
        assertTrue(search(store, "ou=groups", IGroupConstants.SearchMethod.CONTAINS_CI).isEmpty());
    }

    @Test
    public void theDnSaysWhichOfTwoGroupsWithOneNameIsMeant() throws Exception {
        final Entry second = group("second");
        second.setAttribute("cn", "staff");
        // and a third whose name is the DN of the first
        final Entry third = group("third");
        third.setAttribute("cn", key("staff"));
        final SmartLdapGroupStore store = store(group("staff"), second, third);

        assertEquals(2, search(store, "staff", IGroupConstants.SearchMethod.DISCRETE).size());
        assertEquals(
                Collections.singletonList(key("staff")),
                search(store, key("staff"), IGroupConstants.SearchMethod.DISCRETE));
    }

    @Test
    public void groupsInFoldersKeepTheirPlace() throws Exception {
        final Entry math = group("app:science:math");
        math.setAttribute("groupKey", "app:science:math");
        final Entry physics = group("app:science:physics");
        physics.setAttribute("groupKey", "app:science:physics");
        final SmartLdapGroupStore store = store(math, physics);

        for (final String name : Arrays.asList("app:science:math", "app:science:physics")) {
            assertEquals(name, store.find(name).getName());
            assertEquals(
                    new HashSet<>(
                            Arrays.asList("app:science", "app", SmartLdapGroupStore.ROOT_KEY)),
                    parentKeys(store, store.find(name)));
        }
        assertEquals(
                new HashSet<>(Arrays.asList("app:science:math", "app:science:physics")),
                new HashSet<>(Arrays.asList(store.findMemberGroupKeys(store.find("app:science")))));
        assertEquals(
                Collections.singletonList("app:science"),
                Arrays.asList(store.findMemberGroupKeys(store.find("app"))));
    }

    /** Each search makes its own folders, and the first one with a name counts. */
    @Test
    public void aFolderIsTheOneOfTheInnermostSearch() throws Exception {
        final String other = "ou=other,dc=example,dc=edu";
        final String math = "cn=app:math," + other;
        final SmartLdapGroupStore store = store();
        directory.add(group("app:staff", math));
        directory.add(group("app:faculty"));
        directory.add("dn: " + other, "objectClass: organizationalUnit");
        final Entry child = group("app:math");
        child.setDN(math);
        child.setAttribute("groupKey", math);
        child.addAttribute("memberOf", key("app:staff"));
        directory.add(child);
        store.setResolveMemberGroups(true);
        store.setResolveDn(other);

        build(store);

        assertEquals(
                Collections.singletonList(math),
                Arrays.asList(store.findMemberGroupKeys(store.find("app"))));
        for (final String outer : Arrays.asList("app:staff", "app:faculty")) {
            assertEquals(
                    Collections.singleton(SmartLdapGroupStore.ROOT_KEY),
                    parentKeys(store, store.find(key(outer))),
                    outer);
        }
    }

    @Test
    public void aGroupThatIsAlsoAFolderKeepsTheGroupsInIt() throws Exception {
        final Entry science = group("app:science");
        science.setAttribute("groupKey", "app:science");
        final Entry math = group("app:science:math");
        math.setAttribute("groupKey", "app:science:math");
        final SmartLdapGroupStore store = store(science, math);

        assertEquals(
                Collections.singletonList("app:science:math"),
                Arrays.asList(store.findMemberGroupKeys(store.find("app:science"))));
        assertTrue(parentKeys(store, store.find("app:science:math")).contains("app:science"));
    }

    @Test
    public void aColonInADnIsNoFolder() throws Exception {
        final Entry staff = group("staff");
        staff.setDN("cn=staff,ou=a:b," + BASE);
        staff.setAttribute("groupKey", "cn=staff,ou=a:b," + BASE);
        final SmartLdapGroupStore store = store();
        directory.add("dn: ou=a:b," + BASE, "objectClass: organizationalUnit");
        directory.add(staff);
        build(store);

        assertEquals(
                Collections.singletonList("cn=staff,ou=a:b," + BASE),
                Arrays.asList(store.findMemberGroupKeys(store.find(SmartLdapGroupStore.ROOT_KEY))));
    }

    @Test
    public void memberGroupsAreReadWithAnotherSpellingOfTheDn() throws Exception {
        final String child = "cn=child,ou=other,dc=example,dc=edu";
        final SmartLdapGroupStore store =
                store(group("parent", "CN=Child, OU=Other, DC=example, DC=edu"));
        directory.add("dn: ou=other,dc=example,dc=edu", "objectClass: organizationalUnit");
        final Entry entry = group("child");
        entry.setDN(child);
        entry.setAttribute("groupKey", child);
        entry.addAttribute("memberOf", key("parent"));
        directory.add(entry);
        store.setResolveMemberGroups(true);
        store.setResolveDn("ou=other,dc=example,dc=edu");

        build(store);

        assertEquals(Collections.singleton(child), memberKeys(store, "parent"));
    }

    @Test
    public void memberGroupsThatWereReadAreNotAskedForAgain() throws Exception {
        final SmartLdapGroupStore store =
                store(group("a"), group("z", "CN=A, OU=Groups, DC=example, DC=edu"));
        final LdapRecord a = record(store.find(key("a")));
        final LdapRecord z = record(store.find(key("z")), "CN=A, OU=Groups, DC=example, DC=edu");

        assertFalse(
                store.hasUndiscoveredChildrenWithinDn(
                        z, "OU=groups,DC=example,DC=edu", new HashSet<>(Arrays.asList(a, z))));
        assertTrue(
                store.hasUndiscoveredChildrenWithinDn(
                        z, "OU=groups,DC=example,DC=edu", Collections.singleton(z)));
        assertTrue(
                store.detectAndEliminateGroupReferences(z, Collections.singletonList(key("a")))
                        .getKeysOfChildren()
                        .isEmpty());
    }

    @Test
    public void peopleAndMissingMembersUnderTheBaseDontKeepTheSearchGoing() throws Exception {
        final SmartLdapGroupStore store =
                store(
                        group("a", key("b"), personDn("alice"), key("ghost")),
                        group("b", key("a"), personDn("alice"), key("ghost")));
        person("alice");
        for (final String name : Arrays.asList("a", "b")) {
            directory.modify(
                    key(name),
                    new Modification(
                            ModificationType.ADD, "memberOf", key(name.equals("a") ? "b" : "a")));
        }
        store.setResolveMemberGroups(true);
        store.setResolveDn("dc=example,dc=edu");
        searches = 0;

        build(store);

        // one for all groups, and at most one for the members of each group
        assertTrue(searches <= 3, "searches: " + searches);
        assertEquals(Collections.singleton(key("b")), memberKeys(store, "a"));
    }

    @Test
    public void thePeopleOfAGroupAreListedAgainAfterARefresh() throws Exception {
        final SmartLdapGroupStore store = store(group("staff", "alice", "bob"));
        store.setDisplayPersonMembers(true);
        for (int i = 0; i < 2; i++) {
            build(store);
            final Set<Object> people = new HashSet<>();
            store.findEntitiesForGroup(store.find(key("staff"))).forEachRemaining(people::add);
            assertEquals(
                    new HashSet<>(
                            Arrays.asList(
                                    new EntityImpl("alice", IPerson.class),
                                    new EntityImpl("bob", IPerson.class))),
                    people);
        }
    }

    @Test
    public void aRefreshThatFailsKeepsTheGroupsFromBefore() throws Exception {
        final SmartLdapGroupStore store = store(group("staff"));
        assertNotNull(store.find(key("staff")));

        // The directory is gone, and the next refresh is due
        directory.shutDown(true);
        ReflectionTestUtils.setField(store, "lastTreeRefreshTime", Long.valueOf(0L));

        // The failed rebuild runs in the background, so the old tree still answers
        assertNotNull(store.find(key("staff")));
    }

    /*
     * Helpers.
     */

    private void memberOf(String username, String... groups) {
        attribute(username, "memberOf", groups);
    }

    private void attribute(String username, String name, String... values) {
        final Map<String, List<Object>> personAttributes = new HashMap<>();
        personAttributes.put("username", Collections.singletonList(username));
        personAttributes.put(name, Arrays.asList(values));
        final PersonAttributes attributes = mock(PersonAttributes.class);
        when(attributes.getAttributes()).thenReturn(personAttributes);
        when(attributes.getAttributeValues(name)).thenReturn(personAttributes.get(name));
        when(personAttributeDao.getPerson(eq(username))).thenReturn(attributes);
    }

    private static void useMembers(SmartLdapGroupStore store) {
        store.setPersonGroupsFrom("members");
        build(store);
    }

    private static String personDn(String uid) {
        return "uid=" + uid + ",ou=people,dc=example,dc=edu";
    }

    private void person(String uid) throws LDAPException {
        directory.add(
                personDn(uid), new Attribute("objectClass", "person"), new Attribute("uid", uid));
    }

    /** The keys of these groups. */
    private Set<String> inGroups(String... names) {
        final Set<String> keys = new HashSet<>();
        for (final String name : names) {
            keys.add(key(name));
        }
        return keys;
    }

    /** The person's groups, without the root group that all groups are in. */
    private Set<String> groupsOf(SmartLdapGroupStore store, String username) {
        final Set<String> keys = parentKeys(store, new EntityImpl(username, IPerson.class));
        keys.remove(SmartLdapGroupStore.ROOT_KEY);
        return keys;
    }

    private Set<String> memberKeys(SmartLdapGroupStore store, String cn) {
        return new HashSet<>(Arrays.asList(store.findMemberGroupKeys(store.find(key(cn)))));
    }

    private Set<String> parentKeys(SmartLdapGroupStore store, IGroupMember member) {
        final Set<String> keys = new HashSet<>();
        for (Iterator<?> it = store.findParentGroups(member); it.hasNext(); ) {
            final IEntityGroup group = (IEntityGroup) it.next();
            if (group != null) {
                keys.add(group.getLocalKey());
            }
        }
        return keys;
    }

    /** One connection, tested before each use if the parameter says so, as the portal does. */
    private PooledContextSource pool(boolean testOnBorrow) {
        final PoolConfig poolConfig = new PoolConfig();
        poolConfig.setMaxTotal(1);
        poolConfig.setMaxWaitMillis(100);
        poolConfig.setTestOnBorrow(testOnBorrow);
        final PooledContextSource pool = new PooledContextSource(poolConfig);
        pool.setContextSource(source);
        pool.setDirContextValidator(new DefaultDirContextValidator());
        return pool;
    }

    /** What the search for a person's attributes does with a connection. */
    private static boolean canRead(PooledContextSource pool) {
        return new LdapTemplate(pool)
                        .search(BASE, "(cn=a)", (AttributesMapper<Object>) entry -> entry)
                        .size()
                == 1;
    }

    private String key(String cn) {
        return "cn=" + cn + "," + BASE;
    }

    private Entry group(String cn, String... memberKeys) {
        final List<Attribute> attributes = new ArrayList<>();
        attributes.add(new Attribute("objectClass", "uportalGroup"));
        attributes.add(new Attribute("cn", cn));
        attributes.add(new Attribute("groupKey", key(cn)));
        if (memberKeys.length > 0) {
            attributes.add(new Attribute("member", memberKeys));
        }
        return new Entry(key(cn), attributes);
    }

    /** A group whose key holds the odd characters; its directory entry keeps a plain name. */
    private Entry oddGroup(String oddKey) {
        return new Entry(
                "cn=odd," + BASE,
                new Attribute("objectClass", "uportalGroup"),
                new Attribute("cn", "odd"),
                new Attribute("groupKey", oddKey));
    }

    private static List<String> search(
            SmartLdapGroupStore store, String query, IGroupConstants.SearchMethod method) {
        final List<String> keys = new ArrayList<>();
        for (final EntityIdentifier found : store.searchForGroups(query, method, IPerson.class)) {
            keys.add(found.getKey());
        }
        return keys;
    }

    private static LdapRecord record(IEntityGroup group, String... children) {
        return new LdapRecord(group, Arrays.asList(children));
    }

    private static SimpleAttributesMapper mapper(String keyAttributeName) {
        final SimpleAttributesMapper mapper = new SimpleAttributesMapper();
        mapper.setKeyAttributeName(keyAttributeName);
        mapper.setGroupNameAttributeName("cn");
        mapper.setMembershipAttributeName("member");
        return mapper;
    }

    private SmartLdapGroupStore store(Entry... groups) throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addInMemoryOperationInterceptor(new ActiveDirectoryLimits());
        config.addAdditionalBindCredentials("cn=portal", "portal");
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: " + BASE, "objectClass: organizationalUnit", "ou: groups");
        directory.add(
                "dn: ou=people,dc=example,dc=edu", "objectClass: organizationalUnit", "ou: people");
        for (Entry group : groups) {
            directory.add(group);
        }
        directory.startListening();

        source = new LdapContextSource();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.setUserDn("cn=portal");
        source.setPassword("portal");
        source.afterPropertiesSet();

        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(source);
        store.setBaseGroupDn(BASE);
        store.setFilter("(objectClass=uportalGroup)");
        store.setAttributesMapper(mapper("groupKey"));
        store.setMemberOfAttributeName("memberOf");
        store.setGroupsTreeRefreshIntervalSeconds(900);
        ReflectionTestUtils.setField(store, "personAttributeDao", personAttributeDao);

        build(store);
        return store;
    }

    /**
     * Builds the tree on this thread, where the application-context stand-in applies. The store
     * builds it in a worker thread, which the thread-local stand-in would not reach.
     */
    private static void build(SmartLdapGroupStore store) {
        final Object tree = ReflectionTestUtils.invokeMethod(store, "buildGroupsTree");
        ReflectionTestUtils.setField(store, "groupsTree", tree);
        ReflectionTestUtils.setField(
                store, "lastTreeRefreshTime", Long.valueOf(System.currentTimeMillis()));
    }

    /** From now on, one answer has at most that many entries, as in Active Directory. */
    private void onlyPagesOf(int size) {
        entriesPerAnswer = size;
    }

    /** From now on, one answer has at most that many members, as in Active Directory. */
    private void rangesOf(int size) {
        membersPerAnswer = size;
    }

    /** Makes the in-memory directory limit its answers as Active Directory does. */
    private final class ActiveDirectoryLimits extends InMemoryOperationInterceptor {
        private int next;

        @Override
        public void processSearchRequest(InMemoryInterceptedSearchRequest intercepted)
                throws LDAPException {
            searches++;
            final SearchRequest request = intercepted.getRequest().duplicate();
            next = 0;
            final List<String> attributes = new ArrayList<>();
            for (final String attribute : request.getAttributeList()) {
                if (attribute.startsWith("member;range=")) {
                    next = Integer.parseInt(attribute.replaceAll("member;range=(\\d+)-\\*", "$1"));
                    attributes.add("member");
                } else {
                    attributes.add(attribute);
                }
            }
            request.setAttributes(attributes);
            if (pagesAreUnknown) {
                for (final Control control : request.getControls()) {
                    if (control.isCritical()) {
                        throw new LDAPException(ResultCode.UNAVAILABLE_CRITICAL_EXTENSION);
                    }
                }
                request.setControls();
            }
            if (entriesPerAnswer > 0
                    && request.getControl(SimplePagedResultsControl.PAGED_RESULTS_OID) == null) {
                request.setSizeLimit(entriesPerAnswer);
            }
            intercepted.setRequest(request);
        }

        @Override
        public void processSearchEntry(InMemoryInterceptedSearchEntry intercepted) {
            final SearchResultEntry entry = intercepted.getSearchEntry();
            if (entriesUntilDisconnect > 0 && --entriesUntilDisconnect == 0) {
                directory.closeAllConnections(false);
            }
            final Attribute members = entry.getAttribute("member");
            if (membersPerAnswer == 0 || members == null || members.size() <= membersPerAnswer) {
                return;
            }
            final List<Attribute> attributes = new ArrayList<>(entry.getAttributes());
            attributes.remove(members);
            if (next == 0 || !restIsMissing) {
                final int end = Math.min(next + membersPerAnswer, members.size());
                attributes.add(
                        new Attribute(
                                "member;range="
                                        + next
                                        + "-"
                                        + (end == members.size() ? "*" : end - 1),
                                Arrays.copyOfRange(members.getValues(), next, end)));
            }
            intercepted.setSearchEntry(new SearchResultEntry(entry.getDN(), attributes));
        }
    }
}
