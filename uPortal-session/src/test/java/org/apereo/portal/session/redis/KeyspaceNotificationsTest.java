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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Arrays;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.mock.env.MockEnvironment;
import redis.clients.jedis.exceptions.JedisDataException;

/** Starts the session beans with a Redis that allows, refuses or doesn't answer CONFIG. */
public class KeyspaceNotificationsTest {

    private static final String SKIP = "org.apereo.portal.session.redis.skipconfigcommand";

    private final RedisConnectionFactory redis = mock(RedisConnectionFactory.class);
    private final RedisConnection commands = mock(RedisConnection.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(KeyspaceNotifications.class);

    @Before
    public void setUp() {
        when(redis.getConnection()).thenReturn(commands);
        log.start();
        logger.addAppender(log);
    }

    @After
    public void tearDown() {
        logger.detachAppender(log);
    }

    private void start(String skip) {
        final MockEnvironment environment =
                new MockEnvironment().withProperty("org.apereo.portal.session.storetype", "redis");
        if (skip != null) {
            environment.setProperty(SKIP, skip);
        }
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(environment);
            context.register(RedisSessionConfig.class);
            context.addBeanFactoryPostProcessor(
                    beans -> {
                        context.removeBeanDefinition("redisMessageListenerContainer");
                        context.removeBeanDefinition("redisConnectionFactory");
                        beans.registerSingleton("redisConnectionFactory", redis);
                    });
            context.refresh();
        }
    }

    private static List<String> notifications(String value) {
        return Arrays.asList("notify-keyspace-events", value);
    }

    /** What Spring Data makes of an error that Jedis reads from Redis. */
    private static InvalidDataAccessApiUsageException answer(String error) {
        return new InvalidDataAccessApiUsageException(error, new JedisDataException(error));
    }

    private String startFails() {
        final Exception e = assertThrows(Exception.class, () -> start(null));
        assertTrue(log.list.isEmpty());
        Throwable cause = e;
        while (!(cause instanceof IllegalStateException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return String.valueOf(cause.getMessage());
    }

    @Test
    public void thePortalSwitchesTheNotificationsOn() {
        when(commands.getConfig(anyString())).thenReturn(notifications(""));

        start(null);

        verify(commands).setConfig("notify-keyspace-events", "Egx");
        assertTrue(log.list.isEmpty());
    }

    @Test
    public void nothingIsSetWhenTheNotificationsAreOn() {
        when(commands.getConfig(anyString())).thenReturn(notifications("AKE"));

        start("false");

        verify(commands, never()).setConfig(any(), any());
    }

    @Test
    public void withTheSettingThePortalSendsNoCommandAndWarnsOnce() {
        start("true");

        verifyNoInteractions(redis);
        assertEquals(1, log.list.size());
        assertSame(Level.WARN, log.list.get(0).getLevel());
        final String warning = log.list.get(0).getFormattedMessage();
        assertTrue(warning, warning.contains(SKIP));
        assertTrue(warning, warning.contains("notify-keyspace-events to Egx"));
    }

    @Test
    public void theErrorNamesTheSettingWhenConfigIsRefused() {
        for (String error :
                List.of(
                        "ERR unknown command 'CONFIG', with args beginning with: 'GET' ",
                        "ERR unknown command `config`, with args beginning with: `get`, ",
                        "NOPERM User portal has no permissions to run the 'config|get' command",
                        "NOPERM this user has no permissions to run the 'config' command")) {
            doThrow(answer(error)).when(commands).getConfig(anyString());

            final String message = startFails();

            assertTrue(message, message.contains(SKIP + "=true"));
            assertTrue(message, message.contains("notify-keyspace-events to Egx"));
        }
    }

    @Test
    public void theErrorNamesTheSettingWhenOnlyTheChangeIsRefused() {
        when(commands.getConfig(anyString())).thenReturn(notifications(""));
        doThrow(answer("NOPERM User portal has no permissions to run the 'config|set' command"))
                .when(commands)
                .setConfig(any(), any());

        assertTrue(startFails().contains(SKIP + "=true"));
    }

    @Test
    public void otherErrorsStayAsTheyAre() {
        for (RuntimeException error :
                List.of(
                        new RedisConnectionFailureException("Unable to connect to Redis"),
                        answer("NOAUTH Authentication required."),
                        answer("WRONGPASS invalid username-password pair or user is disabled."),
                        answer("LOADING Redis is loading the dataset in memory"))) {
            doThrow(error).when(commands).getConfig(anyString());

            final Exception e = assertThrows(Exception.class, () -> start(null));

            assertSame(
                    NestedExceptionUtils.getMostSpecificCause(error),
                    NestedExceptionUtils.getMostSpecificCause(e));
            assertFalse(e.getMessage(), e.getMessage().contains(SKIP));
        }
    }
}
