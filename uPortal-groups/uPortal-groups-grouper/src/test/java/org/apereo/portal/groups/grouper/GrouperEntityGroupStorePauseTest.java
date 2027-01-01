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

import static org.junit.jupiter.api.Assertions.*;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;

/**
 * When Grouper stops answering, GrouperEntityGroupStore asks it again only every
 * failurePauseSeconds, through the SourceGate it holds. In the pause each read skips the call,
 * answers with no groups and still notes the "Grouper" source, so a sign-in during an outage does
 * not ask Grouper over and over and does not treat the user as having lost those groups. A proper
 * Grouper answer about one subject, and a proxy error such as a 503, are told apart by the store's
 * own test, which the gate uses. A test clock drives the pause, so none of this waits in real time.
 *
 * <p>The harness is the one GrouperEntityGroupStoreReplayTest uses: grouperClient reads its address
 * from grouper.client.properties on the class path, pointed at a fixed local port, and a local HTTP
 * server replays the web services answers. No server listening on the port is a Grouper the store
 * cannot reach.
 */
// In the thread of the test, because the static mocks belong to that thread
@Timeout(60)
public class GrouperEntityGroupStorePauseTest {

    /** Matches the port in src/test/resources/grouper.client.properties. */
    private static final int PORT = 53619;

    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private static final String GET_GROUPS =
            "{\"WsGetGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"T\",\"resultCode\":\"SUCCESS\"},"
                    + "\"wsGroups\":["
                    + "{\"name\":\"test:staff\",\"displayName\":\"Staff\",\"uuid\":\"g1\"},"
                    + "{\"name\":\"test:faculty\",\"displayName\":\"Faculty\",\"uuid\":\"g2\"}"
                    + "]}]}}";

    // getGroups for a subject Grouper does not know: Grouper answered, so no pause and no note.
    private static final String GET_GROUPS_NOT_FOUND =
            "{\"WsGetGroupsResults\":{"
                    + "\"resultMetadata\":{\"success\":\"F\",\"resultCode\":\"SUBJECT_NOT_FOUND\"},"
                    + "\"results\":[{"
                    + "\"resultMetadata\":{\"success\":\"F\",\"resultCode\":\"SUBJECT_NOT_FOUND\"}"
                    + "}]}}";

    private static final Set<String> GROUPER = Collections.singleton("Grouper");
    private static final Set<String> STAFF_AND_FACULTY =
            new HashSet<>(Arrays.asList("test:staff", "test:faculty"));

    private final GenericApplicationContext context = new GenericApplicationContext();
    private MockedStatic<EntityTypesLocator> entityTypes;
    private MockedStatic<ApplicationContextLocator> appContext;

    private HttpServer server;
    private ExecutorService serverPool;
    private CountDownLatch release;
    private GrouperEntityGroupStore store;
    private final AtomicLong clock = new AtomicLong(0);

    @BeforeEach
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
        store.setNanoTime(clock::get);
        store.setFailurePauseSeconds(30);
    }

    @AfterEach
    public void tearDown() {
        if (release != null) {
            release.countDown();
        }
        if (server != null) {
            server.stop(0);
        }
        if (serverPool != null) {
            serverPool.shutdownNow();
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

    /** Starts the happy-path getGroups server and returns a counter of the requests it receives. */
    private AtomicInteger startCountingServer() throws IOException {
        final AtomicInteger calls = new AtomicInteger();
        startServer(
                (HttpExchange ex) -> {
                    calls.incrementAndGet();
                    drain(ex);
                    respond(ex, GET_GROUPS, true);
                });
        return calls;
    }

    private static void drain(HttpExchange ex) throws IOException {
        ex.getRequestBody().readAllBytes();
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

    private static void respond503(HttpExchange ex) throws IOException {
        final byte[] bytes =
                "<html><body>503 Service Unavailable</body></html>"
                        .getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/html");
        ex.sendResponseHeaders(503, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private interface Call {
        void run() throws Exception;
    }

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

    private static IEntity person(String key) {
        return new EntityImpl(key, IPerson.class);
    }

    // The first failure to reach Grouper holds it out. While the gate holds, the store skips the
    // call even once Grouper is reachable again: it answers with no groups and still notes the
    // failure. After the pause one call gets through and the groups are back, without a restart.
    @Test
    public void pausesAfterAFailureAndSkipsCallsEvenOnceGrouperIsBack() throws Exception {
        final IEntity jstudent = person("jstudent");

        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));

        final AtomicInteger calls = startCountingServer();
        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));
        assertEquals(0, calls.get(), "no call should reach Grouper during the pause");

        clock.addAndGet(31L * NANOS_PER_SECOND);
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(jstudent)));
        assertEquals(1, calls.get());

        assertTrue(store.findParentGroups(jstudent).hasNext());
        assertEquals(2, calls.get());
    }

    // A subject Grouper does not know is Grouper answering, not an outage, so it holds nothing out.
    @Test
    public void aProperAnswerAboutOneSubjectStartsNoPause() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        startServer(
                (HttpExchange ex) -> {
                    calls.incrementAndGet();
                    drain(ex);
                    respond(ex, GET_GROUPS_NOT_FOUND, false);
                });
        final IEntity ghost = person("ghost");

        assertTrue(
                failedSourcesOf(() -> assertFalse(store.findParentGroups(ghost).hasNext()))
                        .isEmpty(),
                "an unknown subject must not be noted as a failure");
        store.findParentGroups(ghost);
        assertEquals(2, calls.get(), "a proper answer must not hold Grouper out");
    }

    // A 502, 503 or 504, or an HTML page, from a proxy in front of a down Grouper is not an answer
    // from Grouper, so it holds Grouper out the same as no answer at all.
    @Test
    public void aProxyErrorPausesLikeAnOutage() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        startServer(
                (HttpExchange ex) -> {
                    calls.incrementAndGet();
                    drain(ex);
                    respond503(ex);
                });
        final IEntity jstudent = person("jstudent");

        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));
        assertEquals(1, calls.get());

        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));
        assertEquals(1, calls.get(), "a proxy error must hold Grouper out");
    }

    // The one call that tries Grouper after the pause fails again, so Grouper is held out afresh.
    @Test
    public void aFailedRetryAfterThePauseArmsItAgain() throws Exception {
        final IEntity jstudent = person("jstudent");
        store.findParentGroups(jstudent); // no server: hold Grouper out

        clock.addAndGet(31L * NANOS_PER_SECOND);
        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));

        final AtomicInteger calls = startCountingServer();
        assertEquals(
                GROUPER,
                failedSourcesOf(() -> assertFalse(store.findParentGroups(jstudent).hasNext())));
        assertEquals(0, calls.get(), "the retry failure should hold Grouper out again");
    }

    // After the pause only one call tries Grouper; others that arrive while it is in flight skip.
    @Test
    public void onlyOneCallTriesGrouperAfterThePause() throws Exception {
        final IEntity jstudent = person("jstudent");
        store.findParentGroups(jstudent); // no server: hold Grouper out

        final CountDownLatch inHandler = new CountDownLatch(1);
        release = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        serverPool = Executors.newCachedThreadPool();
        server =
                HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.setExecutor(serverPool);
        server.createContext(
                "/",
                (HttpExchange ex) -> {
                    calls.incrementAndGet();
                    inHandler.countDown();
                    awaitLatch(release);
                    drain(ex);
                    respond(ex, GET_GROUPS, true);
                });
        server.start();

        clock.addAndGet(31L * NANOS_PER_SECOND);

        final Thread probe = inFlight(jstudent);
        assertTrue(inHandler.await(10, TimeUnit.SECONDS), "the probe should reach Grouper");

        assertFalse(store.findParentGroups(jstudent).hasNext());
        assertEquals(1, calls.get(), "only the probe should reach Grouper");

        release.countDown();
        probe.join(10_000);
    }

    // A group of calls is in flight when one of them holds Grouper out. The others, which began
    // before the pause, must not push it out as they fail in turn.
    @Test
    public void callsInFlightWhenThePauseStartsDoNotLengthenIt() throws Exception {
        final CountDownLatch inHandlerA = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final AtomicBoolean answer = new AtomicBoolean(false);
        startConcurrentServer(inHandlerA, releaseA, answer, false);

        final Thread a = inFlight(person("holdme"));
        assertTrue(inHandlerA.await(10, TimeUnit.SECONDS));

        store.findParentGroups(
                person("arm")); // fails fast and holds Grouper out while A is in flight

        clock.set(20L * NANOS_PER_SECOND);
        answer.set(true);
        releaseA.countDown();
        a.join(10_000);

        // A's late failure must not push the pause out to 20 + 30. At 35 the pause of 0 + 30 has
        // lapsed, so a fresh call goes through to the now-answering server.
        clock.set(35L * NANOS_PER_SECOND);
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(person("jstudent"))));
    }

    // A call in flight when the pause started and answered late ends the pause, before its time.
    @Test
    public void aCallAnsweredAfterThePauseStartsEndsIt() throws Exception {
        final CountDownLatch inHandlerA = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final AtomicBoolean answer = new AtomicBoolean(false);
        startConcurrentServer(inHandlerA, releaseA, answer, true);

        final Thread a = inFlight(person("holdme"));
        assertTrue(inHandlerA.await(10, TimeUnit.SECONDS));

        store.findParentGroups(person("arm")); // holds Grouper out

        clock.set(10L * NANOS_PER_SECOND);
        answer.set(true);
        releaseA.countDown(); // A is answered, which ends the pause
        a.join(10_000);

        clock.set(11L * NANOS_PER_SECOND); // still short of 30, but the pause has ended
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(person("jstudent"))));
    }

    // (a) One call times out while another answers: the source is not held out.
    @Test
    public void aSlowCallThatTimesOutWhileAnotherAnswersStartsNoPause() throws Exception {
        final CountDownLatch inHandlerA = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final AtomicBoolean answer = new AtomicBoolean(true); // other calls answer
        startConcurrentServer(inHandlerA, releaseA, answer, false); // the slow one will fail

        final Thread slow = inFlight(person("holdme"));
        assertTrue(inHandlerA.await(10, TimeUnit.SECONDS));

        // Another call answers while the slow one is still out.
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(person("jstudent"))));

        releaseA.countDown(); // the slow one now fails
        slow.join(10_000);

        // Its failure, with an answer in between, does not hold Grouper out.
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(person("jstudent"))));
    }

    // (b) A call from before the outage fails after a retry has found Grouper again: it holds
    // nothing out, because an answer came after it began.
    @Test
    public void aCallFromBeforeTheOutageThatFailsAfterARecoveryStartsNoPause() throws Exception {
        final CountDownLatch inHandlerA = new CountDownLatch(1);
        final CountDownLatch releaseA = new CountDownLatch(1);
        final AtomicBoolean answer = new AtomicBoolean(false);
        startConcurrentServer(inHandlerA, releaseA, answer, false); // the old call will fail

        final Thread old = inFlight(person("holdme"));
        assertTrue(inHandlerA.await(10, TimeUnit.SECONDS));

        store.findParentGroups(person("arm")); // holds Grouper out

        clock.set(31L * NANOS_PER_SECOND);
        answer.set(true); // Grouper is reachable again
        assertEquals(
                STAFF_AND_FACULTY,
                keysOfGroups(store.findParentGroups(person("probe")))); // the retry finds it

        releaseA.countDown(); // the old call now fails, after the recovery
        old.join(10_000);

        clock.set(32L * NANOS_PER_SECOND);
        assertEquals(STAFF_AND_FACULTY, keysOfGroups(store.findParentGroups(person("jstudent"))));
    }

    /**
     * A server on several threads: a request for "holdme" waits on releaseA and then answers (when
     * holdmeSucceeds) or returns a proxy error; every other request answers once answer is set and
     * returns a proxy error before that.
     */
    private void startConcurrentServer(
            CountDownLatch inHandlerA,
            CountDownLatch releaseA,
            AtomicBoolean answer,
            boolean holdmeSucceeds)
            throws IOException {
        serverPool = Executors.newCachedThreadPool();
        server =
                HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.setExecutor(serverPool);
        server.createContext(
                "/",
                (HttpExchange ex) -> {
                    final String body =
                            new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    if (body.contains("holdme")) {
                        inHandlerA.countDown();
                        awaitLatch(releaseA);
                        if (holdmeSucceeds) {
                            respond(ex, GET_GROUPS, true);
                        } else {
                            respond503(ex);
                        }
                    } else if (answer.get()) {
                        respond(ex, GET_GROUPS, true);
                    } else {
                        respond503(ex);
                    }
                });
        server.start();
    }

    private Thread inFlight(IEntity subject) {
        // Build the subject on the test thread: Mockito's static mocks are thread-local, so the
        // worker only runs the Grouper call, not entity construction that needs those mocks.
        final Thread thread =
                new Thread(
                        () -> {
                            try {
                                store.findParentGroups(subject);
                            } catch (RuntimeException ignored) {
                                // the point is that the call ran, not what it threw
                            }
                        });
        thread.start();
        return thread;
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
