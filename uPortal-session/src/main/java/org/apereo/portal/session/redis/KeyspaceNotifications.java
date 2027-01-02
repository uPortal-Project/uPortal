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

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.session.data.redis.config.ConfigureNotifyKeyspaceEventsAction;
import org.springframework.session.data.redis.config.ConfigureRedisAction;

/**
 * Switches on the notifications with which Redis reports the end of a session. This needs the
 * CONFIG command, which many hosted Redis services refuse. The error then says what to do.
 */
class KeyspaceNotifications implements ConfigureRedisAction {

    static final String SKIP_PROPERTY = "org.apereo.portal.session.redis.skipconfigcommand";

    private static final Logger logger = LoggerFactory.getLogger(KeyspaceNotifications.class);

    /**
     * What {@link ConfigureNotifyKeyspaceEventsAction} sets: E for events by their name, g for a
     * deleted key and x for an expired one.
     */
    private static final String WHAT_TO_SET =
            "Set the Redis parameter notify-keyspace-events to Egx (or to a value with these letters,"
                    + " where A stands for g and x too) in the settings of the Redis service.";

    private final ConfigureRedisAction action = new ConfigureNotifyKeyspaceEventsAction();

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
            this.action.configure(connection);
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
