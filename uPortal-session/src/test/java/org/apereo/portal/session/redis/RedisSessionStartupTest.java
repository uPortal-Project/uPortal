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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.SessionRepository;
import org.springframework.session.web.http.SessionRepositoryFilter;
import org.springframework.test.util.ReflectionTestUtils;

/** Starts the session beans, without the two that connect to Redis at once. */
public class RedisSessionStartupTest {

    private static final List<String> CONNECT_AT_START =
            Arrays.asList(
                    "redisMessageListenerContainer", "enableRedisKeyspaceNotificationsInitializer");

    private AnnotationConfigApplicationContext start(String storeType) {
        final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.setEnvironment(
                new MockEnvironment()
                        .withProperty("org.apereo.portal.session.storetype", storeType));
        context.register(RedisSessionConfig.class);
        context.addBeanFactoryPostProcessor(
                beans -> {
                    for (String name : CONNECT_AT_START) {
                        if (beans.containsBeanDefinition(name)) {
                            context.removeBeanDefinition(name);
                        }
                    }
                });
        context.refresh();
        return context;
    }

    @Test
    public void theSessionFilterUsesTheConcurrentRepositoryWithRedis() {
        try (AnnotationConfigApplicationContext context = start("redis")) {
            final SessionRepository<?> repository = context.getBean(SessionRepository.class);

            assertEquals(ConcurrentSessionRepository.class, repository.getClass());
            assertSame(repository, context.getBean(FindByIndexNameSessionRepository.class));
            assertSame(
                    repository,
                    ReflectionTestUtils.getField(
                            context.getBean(SessionRepositoryFilter.class), "sessionRepository"));
        }
    }

    @Test
    public void thereIsNoSessionFilterWithoutRedis() {
        try (AnnotationConfigApplicationContext context = start("none")) {
            assertTrue(context.getBeansOfType(SessionRepositoryFilter.class).isEmpty());
            assertTrue(context.getBeansOfType(SessionRepository.class).isEmpty());
        }
    }
}
