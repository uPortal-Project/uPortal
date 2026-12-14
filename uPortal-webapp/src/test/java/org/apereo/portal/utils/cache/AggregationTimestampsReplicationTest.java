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
package org.apereo.portal.utils.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.time.MonthDay;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;
import net.sf.ehcache.CacheException;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.Element;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.ConfigurationFactory;
import net.sf.ehcache.config.FactoryConfiguration;
import net.sf.ehcache.event.CacheEventListenerAdapter;
import net.sf.ehcache.util.PropertyUtil;
import org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl;
import org.hibernate.cache.ehcache.SpringBeanEhCacheRegionFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * A cached query of the aggregation unit on one node sees a change that another node made.
 *
 * <p>Hibernate keeps each table's last change time in the update timestamps region and serves a
 * cached query result only when no table it reads changed after the result was stored. A node that
 * doesn't learn of another node's change keeps serving the old result until the query region drops
 * it. The aggregation query regions with a configuration (quarters, terms, group and interval
 * settings) never expire.
 *
 * <p>Two nodes, each with its own cache manager built from ehcache.xml, share one database. JGroups
 * is taken out. In its place, a listener on node A applies to node B what the replicator settings
 * of {@code AggrEvents.default-update-timestamps-region} in ehcache.xml have JGroups send: a copy
 * of a new key when it replicates puts, and a copy or a removal of a replaced value when it
 * replicates updates. It applies them at once, where JGroups sends them a moment later.
 */
public class AggregationTimestampsReplicationTest {

    private static final String PREFIX = "AggrEvents";
    private static final String TIMESTAMPS = PREFIX + ".default-update-timestamps-region";
    private static final String REGION =
            "org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query";

    private CacheManager cacheManagerA;
    private CacheManager cacheManagerB;
    private EntityManagerFactory nodeA;
    private EntityManagerFactory nodeB;

    @Before
    public void setUp() {
        final Map<String, String> replication = replicatorSettings(parse());
        cacheManagerA = CacheManager.newInstance(configuration("A"));
        cacheManagerB = CacheManager.newInstance(configuration("B"));
        cacheManagerA
                .getCache(TIMESTAMPS)
                .getCacheEventNotificationService()
                .registerListener(new Replication(replication, cacheManagerB.getCache(TIMESTAMPS)));

        final Map<String, Object> schema = new HashMap<>();
        schema.put("hibernate.hbm2ddl.auto", "create-drop");
        nodeA = boot(cacheManagerA, schema);
        nodeB = boot(cacheManagerB, new HashMap<String, Object>());
    }

    @After
    public void tearDown() {
        if (nodeB != null) {
            nodeB.close();
        }
        if (nodeA != null) {
            nodeA.close();
        }
        cacheManagerB.shutdown();
        cacheManagerA.shutdown();
    }

    @Test
    public void theOtherNodeSeesEveryChangeToATable() throws InterruptedException {
        addQuarter(nodeA, 1);
        assertEquals("Node B after the first quarter", 1, quarters(nodeB));
        // Node B now serves its cached result
        assertEquals("Node B, from its query cache", 1, quarters(nodeB));

        addQuarter(nodeA, 2);
        assertEquals(
                "Node B after node A added a second quarter. The timestamp of the table on node B"
                        + " is older than node B's cached result: "
                        + TIMESTAMPS
                        + " in ehcache.xml must copy every update to the other nodes",
                2,
                quarters(nodeB));
    }

    /** Adds a quarter in its own transaction, as an import of the aggregation settings does. */
    private static void addQuarter(EntityManagerFactory node, int quarter)
            throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            entityManager.getTransaction().begin();
            entityManager.persist(
                    new QuarterDetailImpl(
                            MonthDay.of(quarter, 1), MonthDay.of(quarter, 2), quarter));
            entityManager.getTransaction().commit();
        } finally {
            entityManager.close();
        }
        // Hibernate's timestamps count milliseconds. A result cached in the same one could look
        // older than the change.
        Thread.sleep(5);
    }

    /** The number of quarters, read with the hints of BaseJpaDao.createCachedQuery. */
    private static int quarters(EntityManagerFactory node) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            return entityManager
                    .createQuery("select q from QuarterDetailImpl q")
                    .setHint("org.hibernate.cacheable", true)
                    .setHint("org.hibernate.cacheRegion", REGION)
                    .getResultList()
                    .size();
        } finally {
            entityManager.close();
            Thread.sleep(5);
        }
    }

    private Configuration parse() {
        return ConfigurationFactory.parseConfiguration(
                getClass().getResource("/properties/ehcache.xml"));
    }

    /** ehcache.xml without its peer provider and replicators, so no JGroups channel opens. */
    private Configuration configuration(String node) {
        final Configuration configuration = parse();
        configuration.getCacheManagerPeerProviderFactoryConfiguration().clear();
        for (final CacheConfiguration cache : configuration.getCacheConfigurations().values()) {
            cache.getCacheEventListenerConfigurations()
                    .removeIf(
                            listener ->
                                    ((FactoryConfiguration<?>) listener)
                                            .getFullyQualifiedClassPath()
                                            .contains(".jgroups."));
        }
        configuration.setName("AggregationTimestampsReplicationTest." + node);
        return configuration;
    }

    /**
     * The properties of the JGroups replicator of the timestamps region, with its spaces trimmed.
     */
    private static Map<String, String> replicatorSettings(Configuration configuration) {
        final CacheConfiguration cache = configuration.getCacheConfigurations().get(TIMESTAMPS);
        assertNotNull(TIMESTAMPS + " in ehcache.xml", cache);
        for (final Object configured : cache.getCacheEventListenerConfigurations()) {
            final FactoryConfiguration<?> listener = (FactoryConfiguration<?>) configured;
            if (!listener.getFullyQualifiedClassPath().contains(".jgroups.")) {
                continue;
            }
            final Properties properties =
                    PropertyUtil.parseProperties(
                            listener.getProperties(), listener.getPropertySeparator());
            final Map<String, String> settings = new HashMap<>();
            for (final String name : properties.stringPropertyNames()) {
                settings.put(name.trim(), properties.getProperty(name).trim());
            }
            return settings;
        }
        // No replicator: nothing reaches the other node
        return new HashMap<>();
    }

    private static EntityManagerFactory boot(CacheManager cacheManager, Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("javax.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "javax.persistence.jdbc.url",
                "jdbc:hsqldb:mem:AggregationTimestampsReplicationTest");
        properties.put("javax.persistence.jdbc.user", "sa");
        properties.put("javax.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                SpringBeanEhCacheRegionFactory.class.getName());
        properties.put(SpringBeanEhCacheRegionFactory.CACHE_MANAGER_NAME, cacheManager.getName());
        properties.put("hibernate.cache.region_prefix", PREFIX);
        properties.put("hibernate.cache.use_query_cache", "true");
        // A change first marks its tables as changing until now plus this timeout, 60 s in the
        // portal. Node B holds that mark when only the first change of a table reaches it, and its
        // results look out of date until the mark passes. One millisecond lets the test get past
        // it, as a portal does after a minute.
        properties.put("net.sf.ehcache.hibernate.cache_lock_timeout", "1");
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory("AggrEventsDb", properties);
    }

    /**
     * What JGroupsCacheReplicator sends from node A for a change to its cache, applied to node B:
     * replicatePuts sends a copy of a new key, replicateUpdates sends a replaced value as a copy
     * (replicateUpdatesViaCopy) or as a removal, and replicateRemovals sends removals. The
     * replicator's defaults are true.
     */
    private static final class Replication extends CacheEventListenerAdapter {
        private final Map<String, String> settings;
        private final Ehcache target;

        Replication(Map<String, String> settings, Ehcache target) {
            this.settings = settings;
            this.target = target;
        }

        private boolean on(String setting) {
            return settings.isEmpty() ? false : !"false".equals(settings.get(setting));
        }

        private void copy(Element element) {
            target.put(new Element(element.getObjectKey(), element.getObjectValue()));
        }

        @Override
        public void notifyElementPut(Ehcache cache, Element element) throws CacheException {
            if (on("replicatePuts")) {
                copy(element);
            }
        }

        @Override
        public void notifyElementUpdated(Ehcache cache, Element element) throws CacheException {
            if (!on("replicateUpdates")) {
                return;
            }
            if (on("replicateUpdatesViaCopy")) {
                copy(element);
            } else {
                target.remove(element.getObjectKey());
            }
        }

        @Override
        public void notifyElementRemoved(Ehcache cache, Element element) throws CacheException {
            if (on("replicateRemovals")) {
                target.remove(element.getObjectKey());
            }
        }

        @Override
        public void notifyRemoveAll(Ehcache cache) {
            if (on("replicateRemovals")) {
                target.removeAll();
            }
        }
    }
}
