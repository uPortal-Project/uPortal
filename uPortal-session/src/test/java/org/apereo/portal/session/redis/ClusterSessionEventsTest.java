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
package org.apereo.portal.session.redis;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisClusterCommands;
import org.springframework.data.redis.connection.RedisClusterConnection;
import org.springframework.data.redis.connection.RedisClusterNode;
import org.springframework.data.redis.connection.RedisClusterNode.Flag;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisNode.NodeType;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;

/** A cluster whose nodes change. Each node has a container that would connect to it. */
@SuppressWarnings("unchecked")
public class ClusterSessionEventsTest {

    private static final int WAIT = 5000;

    private static final String DELETED = "__keyevent@0__:del";
    private static final String EXPIRED = "__keyevent@0__:expired";

    private static final List<Topic> ENDED =
            List.of(new ChannelTopic(DELETED), new ChannelTopic(EXPIRED));

    private static final String KEY = "spring:session:sessions:expires:";

    private final RedisMessageListenerContainer springSession =
            mock(RedisMessageListenerContainer.class);
    private final Map<String, RedisMessageListenerContainer> containers = new ConcurrentHashMap<>();

    /** What the cluster says about its nodes. */
    private volatile Supplier<List<RedisClusterNode>> answer;

    private final RedisIndexedSessionRepository sessions =
            mock(RedisIndexedSessionRepository.class);
    private final RedisOperations<String, Object> redis = mock(RedisOperations.class);
    private ClusterSessionEvents events;

    @BeforeEach
    public void setUp() {
        final RedisConnectionFactory connections = mock(RedisConnectionFactory.class);
        final RedisClusterConnection connection = mock(RedisClusterConnection.class);
        when(connections.getClusterConnection()).thenReturn(connection);
        final RedisClusterCommands commands = mock(RedisClusterCommands.class);
        when(connection.clusterCommands()).thenReturn(commands);
        when(commands.clusterGetNodes()).thenAnswer(call -> this.answer.get());
        when(this.sessions.getSessionDeletedChannel()).thenReturn(DELETED);
        when(this.sessions.getSessionExpiredChannel()).thenReturn(EXPIRED);
        when(this.sessions.getSessionRedisOperations()).thenReturn(this.redis);
        this.events =
                new ClusterSessionEvents(
                        connections,
                        this.sessions,
                        this.springSession,
                        node -> container(node.asString()),
                        Duration.ofMillis(10));
    }

    @AfterEach
    public void tearDown() {
        this.events.stop();
    }

    private RedisMessageListenerContainer container(String address) {
        return this.containers.computeIfAbsent(
                address, key -> mock(RedisMessageListenerContainer.class));
    }

    private static RedisClusterNode node(int port, NodeType type, Flag... flags) {
        return RedisClusterNode.newRedisClusterNode()
                .listeningAt("127.0.0.1", port)
                .promotedAs(type)
                .withFlags(Set.of(flags))
                .build();
    }

    private void nodes(RedisClusterNode... nodes) {
        this.answer = () -> List.of(nodes);
    }

    @Test
    public void everyMasterReportsEndedSessionsOnce() {
        nodes(node(1, NodeType.MASTER), node(2, NodeType.MASTER), node(3, NodeType.REPLICA));

        this.events.start();

        verify(container("127.0.0.1:1"), timeout(WAIT)).start();
        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
        verify(container("127.0.0.1:1")).addMessageListener(any(), eq(ENDED));
        verify(container("127.0.0.1:2")).addMessageListener(any(), eq(ENDED));
        // Checked again and again, but started once
        verify(container("127.0.0.1:1"), after(100)).start();
        verify(container("127.0.0.1:3"), never()).start();
        // Its connection is to one of the masters
        verify(this.springSession).removeMessageListener(this.sessions, ENDED);
    }

    @Test
    public void aReplicaThatTakesOverIsHeard() throws Exception {
        nodes(node(1, NodeType.MASTER), node(2, NodeType.REPLICA));
        this.events.start();
        verify(container("127.0.0.1:1"), timeout(WAIT)).start();

        nodes(node(1, NodeType.MASTER, Flag.FAIL), node(2, NodeType.MASTER));

        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
        verify(container("127.0.0.1:1")).destroy();
    }

    @Test
    public void aMasterThatSomeNodesCannotReachIsStillHeard() throws Exception {
        nodes(node(1, NodeType.MASTER));
        this.events.start();
        verify(container("127.0.0.1:1"), timeout(WAIT)).start();

        nodes(node(1, NodeType.MASTER, Flag.PFAIL), node(2, NodeType.MASTER));

        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
        verify(container("127.0.0.1:1"), never()).destroy();
    }

    /** The node that had the session reports its key as deleted. */
    @Test
    public void aSessionThatMovesToAnotherNodeHasNotEnded() {
        nodes(node(1, NodeType.MASTER));
        this.events.start();
        final var listener = ArgumentCaptor.forClass(MessageListener.class);
        verify(container("127.0.0.1:1"), timeout(WAIT))
                .addMessageListener(listener.capture(), anyCollection());
        when(this.redis.hasKey(KEY + "moved")).thenReturn(true);
        when(this.redis.hasKey(KEY + "ended")).thenReturn(false);
        final Message moved = message(DELETED, KEY + "moved");
        final Message deleted = message(DELETED, KEY + "ended");
        final Message expired = message(EXPIRED, KEY + "ended");

        listener.getValue().onMessage(moved, null);
        listener.getValue().onMessage(deleted, null);
        listener.getValue().onMessage(expired, null);

        verify(this.sessions, never()).onMessage(moved, null);
        verify(this.sessions).onMessage(deleted, null);
        verify(this.sessions).onMessage(expired, null);
    }

    private static Message message(String channel, String key) {
        return new DefaultMessage(channel.getBytes(UTF_8), key.getBytes(UTF_8));
    }

    @Test
    public void thePortalStopsWhileANodeDoesNotAnswer() throws Exception {
        final CountDownLatch connecting = new CountDownLatch(1);
        final CountDownLatch answered = new CountDownLatch(1);
        doAnswer(
                        call -> {
                            connecting.countDown();
                            awaitUninterruptibly(answered);
                            return null;
                        })
                .when(container("127.0.0.1:1"))
                .start();
        nodes(node(1, NodeType.MASTER));
        this.events.start();
        assertTrue(connecting.await(WAIT, TimeUnit.MILLISECONDS));

        try {
            final Thread stop = new Thread(this.events::stop);
            stop.start();
            stop.join(WAIT);
            assertFalse(stop.isAlive());
            verify(container("127.0.0.1:1"), never()).destroy();
        } finally {
            answered.countDown();
        }
        // It answers after all, and then nobody needs it
        verify(container("127.0.0.1:1"), timeout(WAIT)).destroy();
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        while (latch.getCount() > 0) {
            try {
                latch.await();
            } catch (InterruptedException e) {
                // As a connection attempt that goes on
            }
        }
    }

    @Test
    public void eachFaultIsLoggedOnce() {
        final var logger = (Logger) LoggerFactory.getLogger(ClusterSessionEvents.class);
        final var log = new ListAppender<ILoggingEvent>();
        log.start();
        logger.addAppender(log);
        try {
            doThrow(new RedisConnectionFailureException("refused"))
                    .when(container("127.0.0.1:1"))
                    .start();
            nodes(node(1, NodeType.MASTER));
            this.events.start();
            verify(container("127.0.0.1:1"), timeout(WAIT).atLeast(3)).start();
            final AtomicInteger reads = new AtomicInteger();
            this.answer =
                    () -> {
                        reads.incrementAndGet();
                        throw new RedisConnectionFailureException("refused");
                    };
            await(() -> reads.get() >= 3);
        } finally {
            logger.detachAppender(log);
        }
        assertEquals(
                List.of(true, false),
                log.list.stream()
                        .filter(event -> event.getLevel() == Level.WARN)
                        .map(event -> event.getMessage().startsWith("Could not listen"))
                        .toList());
    }

    private static void await(BooleanSupplier condition) {
        final long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.onSpinWait();
        }
        assertTrue(condition.getAsBoolean());
    }

    @Test
    public void aNodeThatDoesNotAnswerIsTriedAgain() throws Exception {
        doThrow(new RedisConnectionFailureException("refused"))
                .doNothing()
                .when(container("127.0.0.1:1"))
                .start();
        nodes(node(1, NodeType.MASTER), node(2, NodeType.MASTER));

        this.events.start();

        verify(container("127.0.0.1:1"), timeout(WAIT).times(2)).start();
        verify(container("127.0.0.1:1")).destroy();
        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
    }

    @Test
    public void thePortalGoesOnListeningWhenTheClusterDoesNotAnswer() throws Exception {
        nodes(node(1, NodeType.MASTER));
        this.events.start();
        verify(container("127.0.0.1:1"), timeout(WAIT)).start();

        this.answer =
                () -> {
                    throw new RedisConnectionFailureException("refused");
                };
        verify(container("127.0.0.1:1"), after(100).never()).destroy();
        nodes(node(1, NodeType.MASTER), node(2, NodeType.MASTER));

        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
    }

    @Test
    public void allConnectionsEndWithThePortal() throws Exception {
        nodes(node(1, NodeType.MASTER), node(2, NodeType.MASTER));
        this.events.start();
        verify(container("127.0.0.1:2"), timeout(WAIT)).start();
        verify(container("127.0.0.1:1"), timeout(WAIT)).start();

        this.events.stop();

        verify(container("127.0.0.1:1"), timeout(WAIT)).destroy();
        verify(container("127.0.0.1:2"), timeout(WAIT)).destroy();
        verify(this.springSession, never()).addMessageListener(any(), anyCollection());
    }
}
