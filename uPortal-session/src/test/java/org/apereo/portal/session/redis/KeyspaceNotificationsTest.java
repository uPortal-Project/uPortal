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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.lettuce.core.RedisCommandExecutionException;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisServerCommands;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.session.data.redis.config.annotation.SpringSessionRedisConnectionFactory;

/** Starts the session beans with a Redis that allows, refuses or doesn't answer CONFIG. */
public class KeyspaceNotificationsTest {

    private static final String SKIP = "org.apereo.portal.session.redis.skipconfigcommand";

    private final RedisConnectionFactory redis = mock(RedisConnectionFactory.class);
    private final RedisServerCommands commands = mock(RedisServerCommands.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(KeyspaceNotifications.class);

    @BeforeEach
    public void setUp() {
        final RedisConnection connection = mock(RedisConnection.class);
        when(redis.getConnection()).thenReturn(connection);
        when(connection.serverCommands()).thenReturn(commands);
        log.start();
        logger.addAppender(log);
    }

    @AfterEach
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
                        context.removeBeanDefinition("springSessionRedisMessageListenerContainer");
                        context.removeBeanDefinition("redisConnectionFactory");
                        beans.registerSingleton("redisConnectionFactory", redis);
                    });
            context.refresh();
        }
    }

    private static Properties notifications(String value) {
        final Properties properties = new Properties();
        properties.setProperty("notify-keyspace-events", value);
        return properties;
    }

    private static RedisSystemException answer(String error) {
        return new RedisSystemException(
                "Error in execution", new RedisCommandExecutionException(error));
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
        assertTrue(warning.contains(SKIP), warning);
        assertTrue(warning.contains("notify-keyspace-events to Egx"), warning);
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

            assertTrue(message.contains(SKIP + "=true"), message);
            assertTrue(message.contains("notify-keyspace-events to Egx"), message);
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
            assertFalse(e.getMessage().contains(SKIP), e.getMessage());
        }
    }

    @Test
    public void thePortalSwitchesTheNotificationsOnAgainAfterARestartOfRedis() {
        when(commands.getConfig(anyString()))
                .thenReturn(notifications("Egx"))
                .thenThrow(new RedisConnectionFailureException("Unable to connect to Redis"))
                .thenReturn(notifications(""))
                .thenReturn(notifications("Egx"));
        final KeyspaceNotifications notifications =
                new KeyspaceNotifications(redis, Duration.ofMillis(10));

        notifications.configure(redis.getConnection());

        try {
            verify(commands, timeout(10_000)).setConfig("notify-keyspace-events", "Egx");
            verify(commands, timeout(10_000).atLeast(5)).getConfig(anyString());
            verify(commands).setConfig(any(), any());
        } finally {
            notifications.destroy();
        }
    }

    @Test
    public void aLaterRefusalIsLoggedOnceUntilItWorksAgain() {
        final RedisSystemException refused =
                answer("NOPERM User portal has no permissions to run the 'config|get' command");
        when(commands.getConfig(anyString()))
                .thenReturn(notifications("Egx"))
                .thenThrow(refused, refused)
                .thenReturn(notifications("Egx"))
                .thenThrow(refused, refused)
                .thenReturn(notifications("Egx"));
        final KeyspaceNotifications notifications =
                new KeyspaceNotifications(redis, Duration.ofMillis(10));

        notifications.configure(redis.getConnection());

        verify(commands, timeout(10_000).atLeast(8)).getConfig(anyString());
        notifications.destroy();
        assertEquals(2, log.list.size());
        for (ILoggingEvent event : log.list) {
            assertSame(Level.WARN, event.getLevel());
            assertTrue(event.getFormattedMessage().contains("notify-keyspace-events to Egx"));
            assertTrue(event.getFormattedMessage().contains(SKIP + "=true"));
        }
    }

    @Test
    public void everyNodeOfAClusterCounts() {
        final Properties nodes = new Properties();
        nodes.setProperty("10.0.0.1:7000.notify-keyspace-events", "Egx");
        nodes.setProperty("10.0.0.2:7000.notify-keyspace-events", "K$K");
        when(commands.getConfig(anyString())).thenReturn(nodes);

        start(null);

        verify(commands).setConfig("notify-keyspace-events", "$EKgx");
    }

    @Test
    public void theConnectionForSessionsIsUsedWhenThereAreMore() {
        final RedisConnectionFactory other = mock(RedisConnectionFactory.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.setEnvironment(
                    new MockEnvironment()
                            .withProperty("org.apereo.portal.session.storetype", "redis"));
            context.register(RedisSessionConfig.class);
            context.registerBean("overlay", OverlayConnection.class, redis);
            context.addBeanFactoryPostProcessor(
                    beans -> {
                        context.removeBeanDefinition("springSessionRedisMessageListenerContainer");
                        context.removeBeanDefinition("redisConnectionFactory");
                        beans.registerSingleton("redisConnectionFactory", other);
                    });
            when(commands.getConfig(anyString())).thenReturn(notifications(""));

            context.refresh();
        }

        verify(commands).setConfig("notify-keyspace-events", "Egx");
        verifyNoInteractions(other);
    }

    static class OverlayConnection {
        private final RedisConnectionFactory redis;

        OverlayConnection(RedisConnectionFactory redis) {
            this.redis = redis;
        }

        @Bean
        @SpringSessionRedisConnectionFactory
        RedisConnectionFactory overlayConnectionFactory() {
            return this.redis;
        }
    }
}
