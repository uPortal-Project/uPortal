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

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.session.data.redis.config.ConfigureRedisAction;

/**
 * Switches on the notifications with which Redis reports the end of a session. This needs the
 * CONFIG command, which many hosted Redis services refuse. The error then says what to do.
 */
class KeyspaceNotifications implements ConfigureRedisAction, DisposableBean {

    static final String SKIP_PROPERTY = "org.apereo.portal.session.redis.skipconfigcommand";

    private static final Logger logger = LoggerFactory.getLogger(KeyspaceNotifications.class);

    /**
     * What {@link #switchOn} sets: E for events by their name, g for a deleted key and x for an
     * expired one.
     */
    private static final String WHAT_TO_SET =
            "Set the Redis parameter notify-keyspace-events to Egx (or to a value with these letters,"
                    + " where A stands for g and x too) in the settings of the Redis service.";

    private static final String PARAMETER = "notify-keyspace-events";

    private final RedisConnectionFactory connections;

    private final Duration checkInterval;

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    /** Used by the thread of the scheduler only. */
    private boolean warned;

    KeyspaceNotifications(RedisConnectionFactory connections) {
        this(connections, Duration.ofSeconds(30));
    }

    KeyspaceNotifications(RedisConnectionFactory connections, Duration checkInterval) {
        this.connections = connections;
        this.checkInterval = checkInterval;
    }

    static ConfigureRedisAction skipped() {
        logger.warn(
                "{} is true, so the portal did not switch on the notifications of Redis, and did not"
                        + " check them. {} Without it, the portal isn't told when a session ends.",
                SKIP_PROPERTY,
                WHAT_TO_SET);
        return ConfigureRedisAction.NO_OP;
    }

    @Override
    public void configure(RedisConnection connection) {
        try {
            switchOn(connection);
        } catch (RuntimeException e) {
            if (isConfigRefused(e)) {
                throw new IllegalStateException(
                        "Redis refused the CONFIG command, with which the portal switches on the"
                                + " notifications about ended sessions. "
                                + WHAT_TO_SET
                                + " Then set "
                                + SKIP_PROPERTY
                                + "=true in uPortal.properties.",
                        e);
            }
            throw e;
        }
        keepOn();
    }

    /**
     * Spring Session has an action for this too, but it looks at one node of a cluster only. A
     * change goes to all nodes, so it keeps the letters of each.
     */
    private static void switchOn(RedisConnection connection) {
        final Properties nodes = connection.serverCommands().getConfig(PARAMETER);
        final Set<String> letters = new TreeSet<>();
        boolean complete = nodes != null && !nodes.isEmpty();
        if (nodes != null) {
            for (String node : nodes.stringPropertyNames()) {
                final String value = nodes.getProperty(node);
                value.chars().forEach(letter -> letters.add(Character.toString(letter)));
                complete &=
                        value.contains("E")
                                && (value.contains("A")
                                        || value.contains("g") && value.contains("x"));
            }
        }
        if (!complete) {
            letters.add("E");
            if (!letters.contains("A")) {
                letters.addAll(Set.of("g", "x"));
            }
            connection.serverCommands().setConfig(PARAMETER, String.join("", letters));
        }
    }

    /**
     * Redis forgets the parameter when it restarts, and another server that takes over may not have
     * it. Has a thread of its own, because a check can wait as long as a Redis command may take.
     */
    private void keepOn() {
        this.scheduler.setThreadNamePrefix("redis-notifications-");
        this.scheduler.setDaemon(true);
        this.scheduler.initialize();
        this.scheduler.scheduleWithFixedDelay(
                this::check, Instant.now().plus(this.checkInterval), this.checkInterval);
    }

    private void check() {
        try (RedisConnection connection = this.connections.getConnection()) {
            switchOn(connection);
            this.warned = false;
        } catch (RuntimeException e) {
            if (!isConfigRefused(e)) {
                // Each request logs that Redis is away
                logger.debug("Could not check the notifications of Redis", e);
            } else if (!this.warned) {
                this.warned = true;
                logger.warn(
                        "Redis now refuses the CONFIG command, so the portal can't check that it is"
                                + " told when a session ends. {} Then set {}=true in"
                                + " uPortal.properties.",
                        WHAT_TO_SET,
                        SKIP_PROPERTY,
                        e);
            }
        }
    }

    @Override
    public void destroy() {
        this.scheduler.shutdown();
    }

    /** By the answer of Redis, because the exceptions differ between a server and a cluster. */
    private static boolean isConfigRefused(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            final String message = String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT);
            if (message.contains("config")
                    && (message.contains("err unknown command") || message.contains("noperm "))) {
                return true;
            }
        }
        return false;
    }
}
