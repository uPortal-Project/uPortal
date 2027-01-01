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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import com.unboundid.ldap.sdk.Attribute;
import com.unboundid.ldap.sdk.Entry;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * When the directory that SmartLdap reads its groups from stops answering, the first build with no
 * tree still waits for its one attempt, but after that failure the store waits out a short pause
 * before another build. In that pause a request goes on without the tree, so a silent directory
 * does not make every sign-in wait for a fresh build and its timeout. A test clock drives the
 * pause, so none of this waits in real time.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class SmartLdapPauseAfterFailureTest {

    private static final String BASE = "ou=groups,dc=example,dc=edu";
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private GenericApplicationContext applicationContext;
    private ApplicationContextLocator applicationContextLocator;
    private EntityTypesLocator entityTypesLocator;
    private PersonAttributeSource personAttributeDao;
    private InMemoryDirectoryServer directory;
    private final AtomicLong clock = new AtomicLong(0);

    @BeforeEach
    public void setUp() throws Exception {
        // The build runs in a worker thread, so the application context and entity types must be
        // visible there, not only on the test thread. Register them as the global singletons the
        // locators keep, rather than a thread-local mock.
        applicationContext = new GenericApplicationContext();
        applicationContext
                .getBeanFactory()
                .registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        applicationContext.refresh();
        applicationContextLocator = new ApplicationContextLocator(applicationContext);
        applicationContextLocator.afterPropertiesSet();

        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(IPerson.class)).thenReturn(Integer.valueOf(1));
        entityTypesLocator = new EntityTypesLocator(types);
        entityTypesLocator.afterPropertiesSet();

        personAttributeDao = mock(PersonAttributeSource.class);
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (entityTypesLocator != null) {
            entityTypesLocator.destroy();
        }
        if (applicationContextLocator != null) {
            applicationContextLocator.destroy();
        }
        if (applicationContext != null) {
            applicationContext.close();
        }
        if (directory != null) {
            directory.shutDown(true);
        }
    }

    @Test
    public void aSignInDuringThePauseDoesNotRebuildAndStillNotesTheFailure() {
        final ControllableContextSource source = new ControllableContextSource(); // down
        final SmartLdapGroupStore store = store(source, 900L, 10L);

        try (SourceFailures.Recorder recorder = SourceFailures.record()) {
            assertNull(store.find(key("staff"))); // first use: one build, which fails
            clock.addAndGet(1 * NANOS_PER_SECOND); // still inside the 10 second pause
            assertNull(store.find(key("staff"))); // goes on without the tree, no new build
            assertTrue(
                    recorder.getSources().contains("SmartLdap"),
                    "the failed source is noted so the user's layout is kept");
        }
        assertEquals(1, source.connectionRequests(), "only the first build ran");
    }

    @Test
    public void twoCallersDuringASlowFirstBuildBothGetTheGroups() throws Exception {
        // The directory answers, but slowly. A caller that arrives while the first build runs waits
        // for that same build, so it has the groups too. After a restart this keeps the pages of
        // everyone who signs in during the build whole.
        final CountDownLatch release = new CountDownLatch(1);
        final ControllableContextSource source = new ControllableContextSource();
        source.setDelegate(liveDirectory(group("staff")));
        source.blockOn(release);
        final SmartLdapGroupStore store = store(source, 900L, 10L);

        final AtomicReference<IEntityGroup> first = new AtomicReference<>();
        final AtomicReference<IEntityGroup> second = new AtomicReference<>();
        final Thread a = new Thread(() -> first.set(store.find(key("staff"))));
        final Thread b = new Thread(() -> second.set(store.find(key("staff"))));

        a.start();
        source.awaitFirstConnection(); // the first build is running, held open
        b.start();
        Thread.sleep(500); // let the second caller reach the build and wait for it
        release.countDown(); // let the build finish
        a.join();
        b.join();

        assertNotNull(first.get(), "the caller that started the build has the group");
        assertNotNull(second.get(), "the caller that arrived during it has the group too");
    }

    @Test
    public void twoCallersDuringAFailingFirstBuildBothGetNoTreeAndTheNote() throws Exception {
        final CountDownLatch release = new CountDownLatch(1);
        final ControllableContextSource source = new ControllableContextSource(); // down
        source.blockOn(release);
        final SmartLdapGroupStore store = store(source, 900L, 10L);

        final AtomicReference<IEntityGroup> first = new AtomicReference<>();
        final AtomicReference<IEntityGroup> second = new AtomicReference<>();
        final Thread a = new Thread(() -> first.set(store.find(key("staff"))));
        final Thread b = new Thread(() -> second.set(store.find(key("staff"))));

        a.start();
        source.awaitFirstConnection();
        b.start();
        Thread.sleep(500); // the second caller waits for the same build
        release.countDown(); // the one build fails
        a.join();
        b.join();

        assertNull(first.get(), "no tree for the first caller");
        assertNull(second.get(), "no tree for the second caller");
        assertEquals(1, source.connectionRequests(), "the two callers shared one build");

        // Nobody waits a second time: within the pause a later sign-in starts no build, and still
        // gets the note so the layout is kept.
        try (SourceFailures.Recorder recorder = SourceFailures.record()) {
            assertNull(store.find(key("staff")));
            assertTrue(recorder.getSources().contains("SmartLdap"));
        }
        assertEquals(1, source.connectionRequests(), "still one build");
    }

    @Test
    public void theGroupsAppearAfterThePauseWhenTheDirectoryAnswers() throws Exception {
        final ControllableContextSource source = new ControllableContextSource(); // down
        final SmartLdapGroupStore store = store(source, 900L, 10L);

        assertNull(store.find(key("staff"))); // first build fails
        assertEquals(1, source.connectionRequests());

        // The directory answers again.
        source.setDelegate(liveDirectory(group("staff")));
        clock.addAndGet(11 * NANOS_PER_SECOND); // past the pause

        // The next request starts a build but does not wait for it; the groups appear once the
        // background build finishes, without a restart.
        final long deadline = System.currentTimeMillis() + 20_000;
        while (store.find(key("staff")) == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertNotNull(store.find(key("staff")), "the group is there after the directory answers");
    }

    @Test
    public void withTheRefreshDisabledTheFirstTreeStillBuildsAndRetriesAfterAFailure()
            throws Exception {
        final ControllableContextSource source = new ControllableContextSource(); // down
        final SmartLdapGroupStore store = store(source, 0L, 10L); // refresh disabled

        assertNull(store.find(key("staff"))); // first use builds even with refresh disabled
        assertEquals(1, source.connectionRequests());

        clock.addAndGet(1 * NANOS_PER_SECOND); // inside the pause
        assertNull(store.find(key("staff")));
        assertEquals(1, source.connectionRequests(), "no rebuild inside the pause");

        clock.addAndGet(11 * NANOS_PER_SECOND); // past the pause
        assertNull(store.find(key("staff"))); // starts a build in the background, does not wait
        // That later build does not make the request wait, so give its worker a moment to connect.
        final long deadline = System.currentTimeMillis() + 20_000;
        while (source.connectionRequests() < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(2, source.connectionRequests(), "one more build after the pause");
    }

    /*
     * Helpers.
     */

    private SmartLdapGroupStore store(
            org.springframework.ldap.core.ContextSource source,
            long refreshSeconds,
            long pauseSeconds) {
        final SimpleAttributesMapper mapper = new SimpleAttributesMapper();
        mapper.setKeyAttributeName("groupKey");
        mapper.setGroupNameAttributeName("cn");
        mapper.setMembershipAttributeName("member");

        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(source);
        store.setBaseGroupDn(BASE);
        store.setFilter("(objectClass=uportalGroup)");
        store.setAttributesMapper(mapper);
        store.setMemberOfAttributeName("memberOf");
        store.setGroupsTreeRefreshIntervalSeconds(refreshSeconds);
        store.setGroupsTreeFailurePauseSeconds(pauseSeconds);
        store.setNanoTime(clock::get);
        ReflectionTestUtils.setField(store, "personAttributeDao", personAttributeDao);
        return store;
    }

    private LdapContextSource liveDirectory(Entry... groups) throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addAdditionalBindCredentials("cn=portal", "portal");
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: " + BASE, "objectClass: organizationalUnit", "ou: groups");
        for (Entry group : groups) {
            directory.add(group);
        }
        directory.startListening();

        final LdapContextSource source = new LdapContextSource();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.setUserDn("cn=portal");
        source.setPassword("portal");
        source.afterPropertiesSet();
        return source;
    }

    private Entry group(String cn) {
        return new Entry(
                key(cn),
                new Attribute("objectClass", "uportalGroup"),
                new Attribute("cn", cn),
                new Attribute("groupKey", key(cn)));
    }

    private String key(String cn) {
        return "cn=" + cn + "," + BASE;
    }
}
