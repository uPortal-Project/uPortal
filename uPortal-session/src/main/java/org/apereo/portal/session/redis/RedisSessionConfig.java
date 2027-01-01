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

import static org.apereo.portal.session.PortalSessionConstants.REDIS_CLUSTER_MODE;
import static org.apereo.portal.session.PortalSessionConstants.REDIS_SENTINEL_MODE;
import static org.apereo.portal.session.PortalSessionConstants.REDIS_STANDALONE_MODE;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SslOptions;
import io.lettuce.core.SslVerifyMode;
import io.lettuce.core.TimeoutOptions;
import io.lettuce.core.cluster.ClusterClientOptions;
import io.lettuce.core.cluster.ClusterTopologyRefreshOptions;
import java.io.File;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.RedisClusterNode;
import org.springframework.data.redis.connection.RedisConfiguration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisNode;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisSentinelConfiguration;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.session.data.redis.RedisIndexedSessionRepository;
import org.springframework.session.data.redis.config.ConfigureRedisAction;
import org.springframework.session.data.redis.config.annotation.SpringSessionRedisConnectionFactory;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;

@Configuration
@Conditional(SpringSessionRedisEnabledCondition.class)
@EnableRedisIndexedHttpSession
public class RedisSessionConfig {

    private static final Logger logger = LoggerFactory.getLogger(RedisSessionConfig.class);

    private static final String TLS = "org.apereo.portal.session.redis.tls.";

    @Value("${org.apereo.portal.session.redis.mode:standalone}")
    private String redisMode;

    @Value("${org.apereo.portal.session.redis.host:#{null}}")
    private String redisHost;

    @Value("${org.apereo.portal.session.redis.port:#{null}}")
    private Integer redisPort;

    @Value("${org.apereo.portal.session.redis.cluster.nodes:#{null}}")
    private String redisClusterNodes;

    @Value("${org.apereo.portal.session.redis.cluster.maxredirects:#{null}}")
    private Integer redisClusterMaxRedirects;

    @Value("${org.apereo.portal.session.redis.sentinel.master:#{null}}")
    private String redisSentinelMaster;

    @Value("${org.apereo.portal.session.redis.sentinel.nodes:#{null}}")
    private String redisSentinelNodes;

    @Value("${org.apereo.portal.session.redis.database:#{null}}")
    private Integer redisDatabase;

    @Value("${org.apereo.portal.session.redis.username:#{null}}")
    private String redisUsername;

    @Value("${org.apereo.portal.session.redis.password:#{null}}")
    private String redisPassword;

    @Value("${org.apereo.portal.session.redis.timeout:#{null}}")
    private Integer redisTimeout;

    @Value("${org.apereo.portal.session.redis.skipconfigcommand:false}")
    private boolean redisSkipConfigCommand;

    @Value("${org.apereo.portal.session.redis.tls.enabled:false}")
    private boolean redisTls;

    /** The certificates to trust, in PEM format. Without it, those that the JVM trusts. */
    @Value("${org.apereo.portal.session.redis.tls.ca:#{null}}")
    private File redisTlsCa;

    /** The portal's own certificate with its chain, in PEM format, if the server asks for one. */
    @Value("${org.apereo.portal.session.redis.tls.certificate:#{null}}")
    private File redisTlsCertificate;

    /** The key of the certificate, as PKCS #8 in PEM format. */
    @Value("${org.apereo.portal.session.redis.tls.key:#{null}}")
    private File redisTlsKey;

    @Value("${org.apereo.portal.session.redis.tls.key.password:#{null}}")
    private String redisTlsKeyPassword;

    /**
     * The session filter takes this one, because it is the primary bean of its type. Declared as a
     * {@code SessionRepository<?>}, Spring wouldn't match it to the type that the filter asks for.
     */
    @Bean
    @Primary
    ConcurrentSessionRepository<?> concurrentSessionRepository(
            RedisIndexedSessionRepository sessionRepository) {
        return new ConcurrentSessionRepository<>(sessionRepository);
    }

    @Bean
    public RedisConnectionFactory redisConnectionFactory() {
        final RedisConfiguration configuration;
        if (REDIS_CLUSTER_MODE.equalsIgnoreCase(this.redisMode)) {
            configuration = this.createClusterConfiguration();
        } else if (REDIS_SENTINEL_MODE.equalsIgnoreCase(this.redisMode)) {
            configuration = this.createSentinelConfiguration();
        } else if (REDIS_STANDALONE_MODE.equalsIgnoreCase(this.redisMode)) {
            configuration = this.createStandaloneConfiguration();
        } else {
            throw new IllegalArgumentException(
                    "Invalid value for org.apereo.portal.session.redis.mode: " + this.redisMode);
        }
        final ClientOptions.Builder clientOptions;
        final LettuceClientConfiguration.LettuceClientConfigurationBuilder clientConfiguration =
                LettuceClientConfiguration.builder();
        if (configuration instanceof RedisClusterConfiguration) {
            clientOptions = clusterOptions();
        } else {
            clientOptions = ClientOptions.builder();
        }
        // As Spring Data does without options of our own
        clientOptions.timeoutOptions(TimeoutOptions.enabled());
        if (this.redisTls) {
            clientOptions.sslOptions(this.tlsOptions());
            // The certificate has to be valid, and for the name of the host
            clientConfiguration.useSsl().verifyPeer(SslVerifyMode.FULL);
        } else {
            this.checkNoTlsSettings();
            warnWithoutTls(configuration);
        }
        clientConfiguration.clientOptions(clientOptions.build());
        if (this.redisTimeout != null) {
            clientConfiguration.commandTimeout(Duration.ofMillis(this.redisTimeout));
        }
        return new LettuceConnectionFactory(configuration, clientConfiguration.build());
    }

    /** Spring Session calls the session listeners that are beans, but not those of web.xml. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /**
     * Spring Session takes this one instead of its own, which only sends CONFIG. An overlay can
     * have a second connection factory, so this finds the one for sessions as Spring Session does.
     */
    @Bean
    public ConfigureRedisAction configureRedisAction(
            @SpringSessionRedisConnectionFactory
                    ObjectProvider<RedisConnectionFactory> sessionConnections,
            ObjectProvider<RedisConnectionFactory> connections) {
        if (this.redisSkipConfigCommand) {
            return KeyspaceNotifications.skipped();
        }
        final RedisConnectionFactory sessions = sessionConnections.getIfAvailable();
        return new KeyspaceNotifications(sessions != null ? sessions : connections.getObject());
    }

    /**
     * Null without a cluster, and for a connection factory of another client, such as Jedis. The
     * portal then hears one node of the cluster only. An overlay's own Lettuce factory needs a
     * topology refresh, as in {@link #clusterOptions}, or this never sees a new master.
     *
     * @param springSession the container that Spring Session listens with
     */
    @Bean
    ClusterSessionEvents clusterSessionEvents(
            RedisIndexedSessionRepository sessionRepository,
            @Qualifier("springSessionRedisMessageListenerContainer")
                    ObjectProvider<RedisMessageListenerContainer> springSession) {
        final RedisMessageListenerContainer container = springSession.getIfAvailable();
        if (container == null
                || !(container.getConnectionFactory()
                        instanceof LettuceConnectionFactory connections)) {
            return null;
        }
        final RedisClusterConfiguration cluster = connections.getClusterConfiguration();
        if (cluster == null) {
            return null;
        }
        final LettuceClientConfiguration client = connections.getClientConfiguration();
        return new ClusterSessionEvents(
                connections,
                sessionRepository,
                container,
                node -> new NodeListenerContainer(cluster, client, node),
                Duration.ofSeconds(30));
    }

    /** Has a connection to one node of the cluster, with the settings of the cluster. */
    static final class NodeListenerContainer extends RedisMessageListenerContainer {

        private final LettuceConnectionFactory connection;

        NodeListenerContainer(
                RedisClusterConfiguration cluster,
                LettuceClientConfiguration client,
                RedisClusterNode node) {
            final RedisStandaloneConfiguration configuration =
                    new RedisStandaloneConfiguration(
                            Objects.requireNonNull(node.getHost()),
                            Objects.requireNonNull(node.getPort()));
            configuration.setUsername(cluster.getUsername());
            configuration.setPassword(cluster.getPassword());
            this.connection = new LettuceConnectionFactory(configuration, client);
            // Or Lettuce opens a second connection, for commands
            this.connection.setShareNativeConnection(false);
            this.connection.afterPropertiesSet();
            setConnectionFactory(this.connection);
            setBeanName("redis-events-" + node.asString());
            afterPropertiesSet();
        }

        @Override
        public void destroy() throws Exception {
            try {
                super.destroy();
            } finally {
                this.connection.destroy();
            }
        }
    }

    /**
     * By default, Lettuce reads the nodes of the cluster only once. When another node takes over
     * for a master that failed, it goes on asking the old one.
     */
    private static ClusterClientOptions.Builder clusterOptions() {
        return ClusterClientOptions.builder()
                .topologyRefreshOptions(
                        ClusterTopologyRefreshOptions.builder()
                                .enableAllAdaptiveRefreshTriggers()
                                .enablePeriodicRefresh(Duration.ofSeconds(30))
                                .build());
    }

    private SslOptions tlsOptions() {
        final SslOptions.Builder options = SslOptions.builder();
        if (this.redisTlsCa != null) {
            options.trustManager(readable("ca", this.redisTlsCa));
        }
        if ((this.redisTlsCertificate == null) != (this.redisTlsKey == null)) {
            throw new IllegalArgumentException(
                    TLS + "certificate and " + TLS + "key have to be set together");
        }
        if (this.redisTlsCertificate != null) {
            options.keyManager(
                    readable("certificate", this.redisTlsCertificate),
                    readable("key", this.redisTlsKey),
                    this.redisTlsKeyPassword == null
                            ? null
                            : this.redisTlsKeyPassword.toCharArray());
        }
        return options.build();
    }

    private static File readable(String setting, File file) {
        if (!file.canRead()) {
            throw new IllegalArgumentException(TLS + setting + ": can't read the file " + file);
        }
        return file;
    }

    private void checkNoTlsSettings() {
        if (this.redisTlsCa != null
                || this.redisTlsCertificate != null
                || this.redisTlsKey != null) {
            throw new IllegalArgumentException(
                    "Set " + TLS + "enabled=true to use the other settings of " + TLS + "*");
        }
    }

    private static void warnWithoutTls(RedisConfiguration configuration) {
        final List<String> remote =
                hosts(configuration).stream().filter(host -> !isThisComputer(host)).toList();
        if (!remote.isEmpty()) {
            logger.warn(
                    "Sessions go to {} without encryption. Set {}enabled=true if the server has TLS",
                    remote,
                    TLS);
        }
    }

    private static List<String> hosts(RedisConfiguration configuration) {
        if (configuration instanceof RedisClusterConfiguration cluster) {
            return cluster.getClusterNodes().stream().map(RedisNode::getHost).toList();
        }
        if (configuration instanceof RedisSentinelConfiguration sentinel) {
            return sentinel.getSentinels().stream().map(RedisNode::getHost).toList();
        }
        return List.of(((RedisStandaloneConfiguration) configuration).getHostName());
    }

    private static boolean isThisComputer(String host) {
        try {
            return InetAddress.getByName(host).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private RedisClusterConfiguration createClusterConfiguration() {
        List<String> nodesList = Arrays.asList(this.redisClusterNodes.split(",", -1));
        RedisClusterConfiguration clusterConfig = new RedisClusterConfiguration(nodesList);
        if (this.redisClusterMaxRedirects != null) {
            clusterConfig.setMaxRedirects(this.redisClusterMaxRedirects);
        }
        // A Redis cluster has only database 0
        clusterConfig.setUsername(this.redisUsername);
        clusterConfig.setPassword(this.password());
        return clusterConfig;
    }

    private RedisSentinelConfiguration createSentinelConfiguration() {
        RedisSentinelConfiguration sentinelConfig = new RedisSentinelConfiguration();
        sentinelConfig.master(this.redisSentinelMaster);
        String[] nodesArray = this.redisSentinelNodes.split(",", -1);
        for (String node : nodesArray) {
            String[] hostAndPort = node.split(":", -1);
            sentinelConfig.sentinel(hostAndPort[0], Integer.parseInt(hostAndPort[1]));
        }
        if (this.redisDatabase != null) {
            sentinelConfig.setDatabase(this.redisDatabase);
        }
        sentinelConfig.setUsername(this.redisUsername);
        sentinelConfig.setPassword(this.password());
        return sentinelConfig;
    }

    private RedisStandaloneConfiguration createStandaloneConfiguration() {
        final RedisStandaloneConfiguration standaloneConfig = new RedisStandaloneConfiguration();
        if (this.redisHost != null) {
            standaloneConfig.setHostName(this.redisHost);
        }
        if (this.redisPort != null) {
            standaloneConfig.setPort(this.redisPort);
        }
        if (this.redisDatabase != null) {
            standaloneConfig.setDatabase(this.redisDatabase);
        }
        standaloneConfig.setUsername(this.redisUsername);
        standaloneConfig.setPassword(this.password());
        return standaloneConfig;
    }

    private RedisPassword password() {
        return RedisPassword.of(this.redisPassword);
    }
}
