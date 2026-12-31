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

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.time.MonthDay;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.TwoServersOverJGroups;
import org.apereo.portal.dao.portletlist.jpa.PortletList;
import org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl;
import org.apereo.portal.security.provider.PersonImpl;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A cached query on one node sees a change that another node made, in each persistence unit with a
 * second-level cache.
 *
 * <p>Hibernate keeps each table's last change time in the update timestamps region and serves a
 * cached query result only when no table it reads changed after the result was stored. A node that
 * doesn't learn of another node's change keeps serving the old result until the query region drops
 * it. The aggregation query regions with a configuration (quarters, terms, group and interval
 * settings) never expire, and the one for portlet definitions keeps a result for six hours.
 *
 * <p>Two nodes, each with the caches of cache-regions.properties ({@link TwoServersOverJGroups}),
 * share one database. Node B applies what node A sends when the test says so. The query regions are
 * local, so the timestamps have to be enough.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("units")
public class TimestampsReplicationTest {

    public static Object[][] units() {
        return new Object[][] {
            {
                "PortalDb",
                "",
                PortletList.class,
                (IntFunction<Object>) TimestampsReplicationTest::portletList
            },
            {
                "AggrEventsDb",
                "AggrEvents",
                QuarterDetailImpl.class,
                (IntFunction<Object>)
                        i -> new QuarterDetailImpl(MonthDay.of(i, 1), MonthDay.of(i, 2), i)
            },
        };
    }

    private final String unit;
    private final String prefix;
    private final Class<?> entity;
    private final IntFunction<Object> newEntity;

    private TwoServersOverJGroups servers;
    private EntityManagerFactory nodeA;
    private EntityManagerFactory nodeB;

    public TimestampsReplicationTest(
            String unit, String prefix, Class<?> entity, IntFunction<Object> newEntity) {
        this.unit = unit;
        this.prefix = prefix;
        this.entity = entity;
        this.newEntity = newEntity;
    }

    @BeforeEach
    public void setUp() throws Exception {
        servers = new TwoServersOverJGroups();
        final Map<String, Object> schema = new HashMap<>();
        schema.put("hibernate.hbm2ddl.auto", "create-drop");
        nodeA = boot(servers.a(), schema);
        nodeB = boot(servers.b(), new HashMap<String, Object>());
    }

    @AfterEach
    public void tearDown() {
        if (nodeB != null) {
            nodeB.close();
        }
        if (nodeA != null) {
            nodeA.close();
        }
        if (servers != null) {
            servers.close();
        }
    }

    @Test
    public void theOtherNodeSeesEveryChangeToATable() throws InterruptedException {
        add(nodeA, 1);
        servers.deliver();
        assertEquals(1, rows(nodeB), "Node B after the first quarter");
        // Node B now serves its cached result
        assertEquals(1, rows(nodeB), "Node B, from its query cache");

        add(nodeA, 2);
        servers.deliver();
        assertEquals(
                2,
                rows(nodeB),
                "Node B after node A added a second quarter. The timestamp of the table on node B"
                        + " is older than node B's cached result: the timestamps region must copy"
                        + " every update to the other nodes");
    }

    /**
     * Node A's message is late: node B has changed the table itself by then. Had node B gone back
     * to the time of node A's change, a result that it cached between the two changes would count
     * as current.
     */
    @Test
    public void aLateMessageDoesNotHideTheNodesOwnChange() throws InterruptedException {
        assertEquals(0, rows(nodeB));
        add(nodeA, 1);
        servers.b().getCache(queryRegion()).clear();
        assertEquals(1, rows(nodeB), "Node B reads node A's row");
        add(nodeB, 2);

        servers.deliver();

        assertEquals(2, rows(nodeB), "Node B sees its own row");
    }

    /** The same order, with node B's query and its change in one transaction. */
    @Test
    public void aLateMessageDoesNotHideAChangeAfterAQueryInOneTransaction()
            throws InterruptedException {
        for (boolean beforeTheCommit : new boolean[] {true, false}) {
            servers.b().getCache(queryRegion()).clear();
            final int before = rows(nodeA);
            add(nodeA, before + 1);
            final EntityManager entityManager = nodeB.createEntityManager();
            try {
                entityManager.getTransaction().begin();
                assertEquals(before + 1, rows(entityManager));
                entityManager.persist(newEntity.apply(before + 2));
                entityManager.flush();
                if (beforeTheCommit) {
                    servers.deliver();
                }
                entityManager.getTransaction().commit();
            } finally {
                entityManager.close();
            }
            Thread.sleep(5);
            servers.deliver();

            assertEquals(before + 2, rows(nodeB), "Node B sees its own row");
        }
    }

    /** Node B caches the old result while node A's change isn't committed. */
    @Test
    public void aResultFromBeforeTheCommitGoesWithTheMessage() throws InterruptedException {
        final EntityManager entityManager = nodeA.createEntityManager();
        try {
            entityManager.getTransaction().begin();
            entityManager.persist(newEntity.apply(1));
            entityManager.flush();
            servers.deliver();
            assertEquals(0, rows(nodeB), "Node B, before the commit");
            entityManager.getTransaction().commit();
        } finally {
            entityManager.close();
        }

        servers.deliver();

        assertEquals(1, rows(nodeB), "Node B, after the message");
    }

    /**
     * Hibernate marks the table as changed for 60 seconds before the commit. If the mark reached
     * node B, it would not use its query cache for that long.
     */
    @Test
    public void theQueryCacheIsUsedAgainRightAfterTheMessage() throws InterruptedException {
        for (int row = 1; row <= 3; row++) {
            add(nodeA, row);
            servers.deliver();
            assertEquals(row, rows(nodeB));
            final long hits = hits();
            assertEquals(row, rows(nodeB));
            assertEquals(hits + 1, hits(), "Node B's hits after change " + row);
        }
    }

    private long hits() {
        return nodeB.unwrap(SessionFactory.class).getStatistics().getQueryCacheHitCount();
    }

    private String queryRegion() {
        return (prefix.isEmpty() ? "" : prefix + ".") + entity.getName() + ".Query";
    }

    private static PortletList portletList(int number) {
        final PersonImpl owner = new PersonImpl();
        owner.setUserName("owner");
        final PortletList list = new PortletList();
        list.setOwnerUsername("owner");
        list.setName("List" + number);
        list.prepareForPersistence(owner);
        return list;
    }

    /** Adds a row in its own transaction. */
    private void add(EntityManagerFactory node, int number) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            entityManager.getTransaction().begin();
            entityManager.persist(newEntity.apply(number));
            entityManager.getTransaction().commit();
        } finally {
            entityManager.close();
        }
        // Hibernate's timestamps count milliseconds. A result cached in the same one could look
        // older than the change.
        Thread.sleep(5);
    }

    /** The number of rows, read with the hints of BaseJpaDao.createCachedQuery. */
    private int rows(EntityManagerFactory node) throws InterruptedException {
        final EntityManager entityManager = node.createEntityManager();
        try {
            return rows(entityManager);
        } finally {
            entityManager.close();
            Thread.sleep(5);
        }
    }

    private int rows(EntityManager entityManager) {
        return entityManager
                .createQuery("select e from " + entity.getSimpleName() + " e")
                .setHint("org.hibernate.cacheable", true)
                .setHint("org.hibernate.cacheRegion", entity.getName() + ".Query")
                .getResultList()
                .size();
    }

    private EntityManagerFactory boot(
            InvalidatingCacheManager cacheManager, Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "jakarta.persistence.jdbc.url",
                "jdbc:hsqldb:mem:TimestampsReplicationTest." + unit + ";hsqldb.tx=mvcc");
        properties.put("jakarta.persistence.jdbc.user", "sa");
        properties.put("jakarta.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(cacheManager));
        properties.put("hibernate.cache.region_prefix", prefix);
        properties.put("hibernate.cache.use_query_cache", "true");
        properties.put("hibernate.generate_statistics", "true");
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory(unit, properties);
    }
}
