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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.RedisClusterConnection;
import org.springframework.data.redis.connection.RedisClusterNode;
import org.springframework.data.redis.connection.RedisClusterNode.Flag;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.Topic;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;

/**
 * Hears of ended sessions from every master of a Redis cluster. A node reports only the keys that
 * it has, and only to its own subscribers. Spring Session subscribes on one node.
 *
 * <p>A replica reports the end of a session again, so this doesn't listen there.
 */
class ClusterSessionEvents implements SmartLifecycle {

    private static final Logger logger = LoggerFactory.getLogger(ClusterSessionEvents.class);

    /** Spring Session gives each session a key without content that ends when the session does. */
    private static final String EXPIRES =
            RedisIndexedSessionRepository.DEFAULT_NAMESPACE + ":sessions:expires:";

    private final RedisConnectionFactory connections;

    private final RedisIndexedSessionRepository sessions;

    private final Function<RedisClusterNode, RedisMessageListenerContainer> containers;

    private final Duration checkInterval;

    private final Collection<Topic> topics;

    /** By the address of the node. Changed under the lock of this object. */
    private final Map<String, RedisMessageListenerContainer> listening = new HashMap<>();

    /** The nodes that didn't answer, so that each is logged once. Used by the check only. */
    private final Set<String> silent = new HashSet<>();

    /** Whether the last check failed. Used by the check only. */
    private boolean unreadable;

    /** Null when this doesn't run. */
    private volatile ThreadPoolTaskScheduler scheduler;

    /**
     * @param springSession the container of Spring Session, which goes on to hear of new sessions
     * @param containers a container without listeners for a node, not started
     */
    ClusterSessionEvents(
            RedisConnectionFactory connections,
            RedisIndexedSessionRepository sessions,
            RedisMessageListenerContainer springSession,
            Function<RedisClusterNode, RedisMessageListenerContainer> containers,
            Duration checkInterval) {
        this.connections = connections;
        this.sessions = sessions;
        this.containers = containers;
        this.checkInterval = checkInterval;
        this.topics =
                List.of(
                        new ChannelTopic(sessions.getSessionDeletedChannel()),
                        new ChannelTopic(sessions.getSessionExpiredChannel()));
        // Or a session of its node would be reported twice
        springSession.removeMessageListener(sessions, this.topics);
    }

    @Override
    public synchronized void start() {
        final ThreadPoolTaskScheduler started = new ThreadPoolTaskScheduler();
        started.setThreadNamePrefix("redis-cluster-events-");
        started.setDaemon(true);
        started.initialize();
        this.scheduler = started;
        started.scheduleWithFixedDelay(this::check, this.checkInterval);
    }

    /**
     * Another node becomes a master when one fails, or when somebody adds one. This doesn't hold
     * the lock while it connects, or the portal couldn't stop meanwhile.
     */
    private void check() {
        final Map<String, RedisClusterNode> masters = masters();
        if (masters == null) {
            return;
        }
        final List<RedisMessageListenerContainer> gone = new ArrayList<>();
        final Map<String, RedisClusterNode> added = new HashMap<>(masters);
        synchronized (this) {
            for (String address : List.copyOf(this.listening.keySet())) {
                if (!masters.containsKey(address)) {
                    gone.add(this.listening.remove(address));
                }
            }
            added.keySet().removeAll(this.listening.keySet());
        }
        gone.forEach(ClusterSessionEvents::stop);
        this.silent.retainAll(masters.keySet());
        added.forEach(
                (address, node) -> {
                    if (isRunning() && !node.isMarkedAsFail()) {
                        listen(address, node);
                    }
                });
    }

    /**
     * Without those that the cluster has given up. One that only some nodes can't reach is still a
     * master. Null if the cluster doesn't answer.
     */
    private Map<String, RedisClusterNode> masters() {
        try (RedisClusterConnection connection = this.connections.getClusterConnection()) {
            final Map<String, RedisClusterNode> masters = new HashMap<>();
            for (RedisClusterNode node : connection.clusterCommands().clusterGetNodes()) {
                if (node.isMaster() && !node.getFlags().contains(Flag.FAIL)) {
                    masters.put(node.asString(), node);
                }
            }
            this.unreadable = false;
            return masters;
        } catch (RuntimeException e) {
            if (!this.unreadable) {
                this.unreadable = true;
                logger.warn(
                        "Could not read the nodes of the Redis cluster. Until it answers, the"
                                + " portal doesn't hear of ended sessions from new masters.",
                        e);
            }
            return null;
        }
    }

    private void listen(String address, RedisClusterNode node) {
        final RedisMessageListenerContainer container = this.containers.apply(node);
        container.addMessageListener(this::onMessage, this.topics);
        try {
            container.start();
            this.silent.remove(address);
        } catch (RuntimeException e) {
            stop(container);
            if (isRunning() && this.silent.add(address)) {
                logger.warn(
                        "Could not listen to the Redis node {} for ended sessions. The portal tries"
                                + " it again every {} seconds.",
                        address,
                        this.checkInterval.toSeconds(),
                        e);
            }
            return;
        }
        synchronized (this) {
            if (isRunning()) {
                this.listening.put(address, container);
                return;
            }
        }
        // Stopped meanwhile
        stop(container);
    }

    /**
     * When a slot moves to another node, the old node reports its keys as deleted. The session goes
     * on, and the cluster finds its key on the new node.
     */
    private void onMessage(Message message, byte[] pattern) {
        final String key = new String(message.getBody(), StandardCharsets.UTF_8);
        if (key.startsWith(EXPIRES)
                && Boolean.TRUE.equals(this.sessions.getSessionRedisOperations().hasKey(key))) {
            return;
        }
        this.sessions.onMessage(message, pattern);
    }

    private static void stop(RedisMessageListenerContainer container) {
        try {
            container.destroy();
        } catch (Exception e) {
            logger.debug("Could not stop listening to a Redis node", e);
        }
    }

    @Override
    public void stop() {
        final List<RedisMessageListenerContainer> stopped;
        synchronized (this) {
            if (this.scheduler == null) {
                return;
            }
            this.scheduler.shutdown();
            this.scheduler = null;
            stopped = List.copyOf(this.listening.values());
            this.listening.clear();
        }
        stopped.forEach(ClusterSessionEvents::stop);
    }

    @Override
    public boolean isRunning() {
        return this.scheduler != null;
    }
}
