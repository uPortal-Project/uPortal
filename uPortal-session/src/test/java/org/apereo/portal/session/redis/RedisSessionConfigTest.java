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

import static org.apereo.portal.session.PortalSessionConstants.REDIS_STORE_TYPE;
import static org.apereo.portal.session.PortalSessionConstants.SESSION_STORE_TYPE_SYSTEM_PROPERTY_NAME;
import static org.junit.jupiter.api.Assertions.*;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.cluster.ClusterClientOptions;
import io.lettuce.core.cluster.ClusterTopologyRefreshOptions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.RedisClusterNode;
import org.springframework.data.redis.connection.RedisNode;
import org.springframework.data.redis.connection.RedisSentinelConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.session.MapSession;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.events.SessionDeletedEvent;
import org.springframework.session.events.SessionExpiredEvent;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

/** The connection factory carries the org.apereo.portal.session.redis.* settings (MOD-D22). */
public class RedisSessionConfigTest {

    private RedisSessionConfig config;

    @BeforeEach
    public void setUp() {
        this.config = new RedisSessionConfig();
    }

    private void set(String field, Object value) {
        ReflectionTestUtils.setField(this.config, field, value);
    }

    private LettuceConnectionFactory factory() {
        return (LettuceConnectionFactory) this.config.redisConnectionFactory();
    }

    /** Only this repository publishes the events for a session that ends. */
    @Test
    public void sessionsAreInTheRepositoryWithSessionEvents() {
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        final ConfigurationClassPostProcessor configuration = new ConfigurationClassPostProcessor();
        configuration.setEnvironment(
                new MockEnvironment()
                        .withProperty(SESSION_STORE_TYPE_SYSTEM_PROPERTY_NAME, REDIS_STORE_TYPE));
        beans.registerBeanDefinition(
                "redisSessionConfig", new RootBeanDefinition(RedisSessionConfig.class));

        configuration.postProcessBeanDefinitionRegistry(beans);

        assertEquals(RedisIndexedSessionRepository.class, beans.getType("sessionRepository"));
    }

    @Test
    public void theEndOfASessionIsPublishedInThePortal() {
        final List<String> ended = new ArrayList<>();
        final MockServletContext servletContext = new MockServletContext();
        try (AnnotationConfigWebApplicationContext context =
                new AnnotationConfigWebApplicationContext()) {
            context.setEnvironment(
                    new MockEnvironment()
                            .withProperty(
                                    SESSION_STORE_TYPE_SYSTEM_PROPERTY_NAME, REDIS_STORE_TYPE));
            context.setServletContext(servletContext);
            servletContext.setAttribute(
                    WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
            context.register(RedisSessionConfig.class);
            context.addBeanFactoryPostProcessor(new WithoutRedisServer());
            context.addApplicationListener(
                    (ApplicationListener<HttpSessionDestroyedEvent>)
                            event -> ended.add(event.getSession().getId()));
            context.refresh();

            context.publishEvent(new SessionDeletedEvent(this, new MapSession("deleted")));
            context.publishEvent(new SessionExpiredEvent(this, new MapSession("expired")));
        }

        assertEquals(Arrays.asList("deleted", "expired"), ended);
    }

    /** Takes out the beans that connect to Redis at startup. */
    private static class WithoutRedisServer implements BeanDefinitionRegistryPostProcessor {
        @Override
        public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {}

        @Override
        public void postProcessBeanFactory(ConfigurableListableBeanFactory beans) {
            final BeanDefinitionRegistry registry = (BeanDefinitionRegistry) beans;
            registry.removeBeanDefinition("springSessionRedisMessageListenerContainer");
            registry.removeBeanDefinition("enableRedisKeyspaceNotificationsInitializer");
        }
    }

    @Test
    public void standaloneUsesHostPortDatabasePasswordAndTimeout() {
        set("redisMode", "standalone");
        set("redisHost", "redis.example.edu");
        set("redisPort", 6380);
        set("redisDatabase", 3);
        set("redisPassword", "secret");
        set("redisTimeout", 1500);

        final LettuceConnectionFactory factory = factory();

        assertEquals("redis.example.edu", factory.getHostName());
        assertEquals(6380, factory.getPort());
        assertEquals(3, factory.getDatabase());
        assertEquals("secret", factory.getPassword());
        assertEquals(Duration.ofMillis(1500), factory.getClientConfiguration().getCommandTimeout());
        assertNull(factory.getSentinelConfiguration());
        assertNull(factory.getClusterConfiguration());
    }

    @Test
    public void standaloneDefaultsToLocalhostWithoutPassword() {
        set("redisMode", "standalone");

        final LettuceConnectionFactory factory = factory();

        assertEquals("localhost", factory.getHostName());
        assertEquals(6379, factory.getPort());
        assertEquals(0, factory.getDatabase());
        assertNull(factory.getPassword());
    }

    @Test
    public void sentinelUsesMasterNodesDatabaseAndPassword() {
        set("redisMode", "SENTINEL");
        set("redisSentinelMaster", "portal");
        set("redisSentinelNodes", "s1.example.edu:26379,s2.example.edu:26380");
        set("redisDatabase", 2);
        set("redisPassword", "secret");

        final LettuceConnectionFactory factory = factory();

        final RedisSentinelConfiguration sentinel = factory.getSentinelConfiguration();
        assertEquals("portal", sentinel.getMaster().getName());
        assertTrue(sentinel.getSentinels().contains(new RedisNode("s1.example.edu", 26379)));
        assertTrue(sentinel.getSentinels().contains(new RedisNode("s2.example.edu", 26380)));
        assertEquals(2, sentinel.getDatabase());
        assertArrayEquals("secret".toCharArray(), sentinel.getPassword().get());
    }

    @Test
    public void clusterUsesNodesMaxRedirectsAndPassword() {
        set("redisMode", "cluster");
        set("redisClusterNodes", "c1.example.edu:7000,c2.example.edu:7001");
        set("redisClusterMaxRedirects", 4);
        set("redisPassword", "secret");

        final LettuceConnectionFactory factory = factory();

        final RedisClusterConfiguration cluster = factory.getClusterConfiguration();
        assertEquals(2, cluster.getClusterNodes().size());
        assertTrue(cluster.getClusterNodes().contains(new RedisNode("c1.example.edu", 7000)));
        assertEquals(Integer.valueOf(4), cluster.getMaxRedirects());
        assertArrayEquals("secret".toCharArray(), cluster.getPassword().get());
    }

    @Test
    public void theNodesOfAClusterAreReadAgain() {
        set("redisMode", "cluster");
        set("redisClusterNodes", "c1.example.edu:7000");

        final ClientOptions options =
                factory().getClientConfiguration().getClientOptions().orElseThrow();

        final ClusterTopologyRefreshOptions refresh =
                ((ClusterClientOptions) options).getTopologyRefreshOptions();
        assertTrue(refresh.isPeriodicRefreshEnabled());
        assertEquals(
                EnumSet.allOf(ClusterTopologyRefreshOptions.RefreshTrigger.class),
                refresh.getAdaptiveRefreshTriggers());
        assertTrue(options.getTimeoutOptions().isTimeoutCommands());
    }

    @Test
    public void aNodeGetsOneConnectionWithTheSettingsOfTheCluster() throws Exception {
        set("redisMode", "cluster");
        set("redisClusterNodes", "c1.example.edu:7000");
        set("redisPassword", "secret");
        final LettuceConnectionFactory cluster = factory();
        final RedisSessionConfig.NodeListenerContainer container =
                new RedisSessionConfig.NodeListenerContainer(
                        cluster.getClusterConfiguration(),
                        cluster.getClientConfiguration(),
                        new RedisClusterNode("c2.example.edu", 7001));

        final LettuceConnectionFactory node =
                (LettuceConnectionFactory) container.getConnectionFactory();
        assertEquals("c2.example.edu", node.getHostName());
        assertEquals(7001, node.getPort());
        assertEquals("secret", node.getPassword());
        // A shared connection is one more
        assertFalse(node.getShareNativeConnection());
        assertTrue(node.isRunning());

        container.destroy();

        assertFalse(node.isRunning());
    }

    @Test
    public void onlyAClusterHasSeveralNodesToHear() {
        set("redisMode", "standalone");
        assertNull(sessionEvents());

        set("redisMode", "cluster");
        set("redisClusterNodes", "c1.example.edu:7000");
        assertNotNull(sessionEvents());
    }

    private ClusterSessionEvents sessionEvents() {
        final RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory());
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("springSessionRedisMessageListenerContainer", container);
        return this.config.clusterSessionEvents(
                new RedisIndexedSessionRepository(new RedisTemplate<>()),
                beans.getBeanProvider(RedisMessageListenerContainer.class));
    }

    @Test
    public void unknownModeIsRejected() {
        set("redisMode", "shards");
        assertThrows(IllegalArgumentException.class, () -> this.config.redisConnectionFactory());
    }
}
