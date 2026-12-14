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
package org.apereo.portal.cache.invalidation;

import static org.apereo.portal.cache.invalidation.TestNode.await;
import static org.apereo.portal.cache.invalidation.TestNode.awaitView;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.apereo.portal.cache.hibernate.Counter;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.hibernate.Thing;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.junit.After;
import org.junit.Test;

/**
 * Hibernate's second-level cache on {@link InvalidatingRegionFactory}: two session factories share
 * one in-memory database, each with the caches of its own node, and the nodes talk over JGroups.
 */
public class HibernateRegionClusterTest {

    private static final String ENTITY = "Thing";
    private static final String NATURAL_ID = "Thing##NaturalId";

    private final String cluster = "hibernate-test-" + UUID.randomUUID();
    private final String database = "jdbc:hsqldb:mem:" + UUID.randomUUID();
    private final List<AutoCloseable> closeables = new ArrayList<>();

    @After
    public void close() throws Exception {
        for (int i = closeables.size() - 1; i >= 0; i--) {
            closeables.get(i).close();
        }
    }

    private static List<CacheRegion> regions(String... names) {
        final List<CacheRegion> regions = new ArrayList<>();
        for (String name : names) {
            regions.add(CacheRegion.named(name).replication(ReplicationMode.INVALIDATE).build());
        }
        return regions;
    }

    private TestNode node(String name, List<CacheRegion> regions) throws Exception {
        final TestNode node = new TestNode(name, cluster, regions, 1000);
        closeables.add(node);
        return node;
    }

    private SessionFactory sessionFactory(TestNode node, boolean createSchema) {
        return sessionFactory(node, createSchema, false);
    }

    private SessionFactory sessionFactory(TestNode node, boolean createSchema, boolean queryCache) {
        final StandardServiceRegistry registry =
                new StandardServiceRegistryBuilder()
                        .applySetting(AvailableSettings.URL, database)
                        .applySetting(AvailableSettings.USER, "sa")
                        .applySetting(AvailableSettings.PASS, "")
                        .applySetting(
                                AvailableSettings.HBM2DDL_AUTO, createSchema ? "create" : "none")
                        .applySetting(AvailableSettings.USE_SECOND_LEVEL_CACHE, true)
                        .applySetting(AvailableSettings.USE_QUERY_CACHE, queryCache)
                        .applySetting(
                                AvailableSettings.CACHE_REGION_FACTORY,
                                new InvalidatingRegionFactory(node.caches))
                        .build();
        try {
            final SessionFactory factory =
                    new MetadataSources(registry)
                            .addAnnotatedClass(Thing.class)
                            .buildMetadata()
                            .buildSessionFactory();
            closeables.add(factory);
            return factory;
        } catch (RuntimeException e) {
            StandardServiceRegistryBuilder.destroy(registry);
            throw e;
        }
    }

    private static String label(SessionFactory factory) {
        try (Session session = factory.openSession()) {
            return session.get(Thing.class, 1L).getLabel();
        }
    }

    private static String labelByCode(SessionFactory factory) {
        try (Session session = factory.openSession()) {
            return session.bySimpleNaturalId(Thing.class).load("one").getLabel();
        }
    }

    @Test
    public void anUpdateOnOneNodeRemovesTheEntryOnTheOther() throws Exception {
        final TestNode a = node("A", regions(ENTITY, NATURAL_ID));
        final TestNode b = node("B", regions(ENTITY, NATURAL_ID));
        awaitView(a, b);
        final SessionFactory onA = sessionFactory(a, true);
        final SessionFactory onB = sessionFactory(b, false);
        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.persist(new Thing(1L, "one", "old"));
            session.persist(new Thing(2L, "two", "other"));
            tx.commit();
        }
        assertEquals("old", label(onB));
        assertEquals("old", labelByCode(onB));
        try (Session session = onB.openSession()) {
            session.get(Thing.class, 2L);
        }
        assertEquals("B cached the entities", 2, b.cache(ENTITY).getNativeCache().estimatedSize());
        assertEquals(
                "B cached the natural ids",
                2,
                b.cache(NATURAL_ID).getNativeCache().estimatedSize());

        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.get(Thing.class, 1L).setLabel("new");
            tx.commit();
        }

        // B read Hibernate's key through the key filter and removed that entry only
        await("B removed the entity", () -> b.cache(ENTITY).getNativeCache().estimatedSize() == 1);
        assertEquals(0, b.channel.getGaps());
        assertEquals("new", label(onB));
        assertEquals("new", labelByCode(onB));
    }

    /**
     * Node B caches a query. Node A adds a row. The update timestamps region copies A's timestamp
     * for the table to B, so B runs the query again and sees the row. The query results region is
     * local, as each node computes its own results.
     */
    @Test
    public void aRowAddedOnOneNodeIsSeenByACachedQueryOnTheOther() throws Exception {
        final List<CacheRegion> regions = regions(ENTITY, NATURAL_ID);
        regions.add(CacheRegion.named("default-query-results-region").build());
        regions.add(
                CacheRegion.named("default-update-timestamps-region")
                        .replication(ReplicationMode.COPY)
                        .build());
        final TestNode a = node("A", regions);
        final TestNode b = node("B", new ArrayList<>(regions));
        awaitView(a, b);
        final SessionFactory onA = sessionFactory(a, true, true);
        final SessionFactory onB = sessionFactory(b, false, true);
        insert(onA, new Thing(1L, "one", "first"));
        assertEquals(1, count(onB));
        assertEquals(1, count(onB));
        assertTrue(
                "B answered from its query cache",
                b.caches.getStatistics("default-query-results-region").getHits() > 0);

        insert(onA, new Thing(2L, "two", "second"));

        await("B's cached query has A's new row", () -> count(onB) == 2);
    }

    private static void insert(SessionFactory factory, Thing thing) {
        try (Session session = factory.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.persist(thing);
            tx.commit();
        }
    }

    private static int count(SessionFactory factory) {
        try (Session session = factory.openSession()) {
            return session.createQuery("from Thing", Thing.class).setCacheable(true).list().size();
        }
    }

    /** A session factory with a region prefix, as the aggregation unit has, for these classes. */
    private SessionFactory sessionFactory(
            TestNode node, boolean createSchema, String prefix, Class<?>... classes) {
        final StandardServiceRegistry registry =
                new StandardServiceRegistryBuilder()
                        .applySetting(AvailableSettings.URL, database)
                        .applySetting(AvailableSettings.USER, "sa")
                        .applySetting(AvailableSettings.PASS, "")
                        .applySetting(
                                AvailableSettings.HBM2DDL_AUTO, createSchema ? "create" : "none")
                        .applySetting(AvailableSettings.USE_SECOND_LEVEL_CACHE, true)
                        .applySetting(AvailableSettings.CACHE_REGION_PREFIX, prefix)
                        .applySetting(
                                AvailableSettings.CACHE_REGION_FACTORY,
                                new InvalidatingRegionFactory(node.caches))
                        .build();
        final MetadataSources sources = new MetadataSources(registry);
        for (Class<?> annotated : classes) {
            sources.addAnnotatedClass(annotated);
        }
        final SessionFactory factory = sources.buildMetadata().buildSessionFactory();
        closeables.add(factory);
        return factory;
    }

    private static int count(SessionFactory factory, long id) {
        try (Session session = factory.openSession()) {
            return session.get(Counter.class, id).getCount();
        }
    }

    /**
     * A READ_WRITE region: Hibernate puts a lock over the cached item, then the new item. Each
     * replacing put removes the entry on the other node, which then reads the new state.
     */
    @Test
    public void aReadWriteUpdateOnOneNodeReachesTheOther() throws Exception {
        final TestNode a = node("A", regions("Counter"));
        final TestNode b = node("B", regions("Counter"));
        awaitView(a, b);
        final SessionFactory onA = sessionFactory(a, true, "", Counter.class);
        final SessionFactory onB = sessionFactory(b, false, "", Counter.class);
        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.persist(new Counter(1L));
            tx.commit();
        }
        assertEquals(0, count(onB, 1L));
        assertEquals("B cached it", 1, b.cache("Counter").getNativeCache().estimatedSize());

        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.get(Counter.class, 1L).increment();
            tx.commit();
        }

        await("B reads the new count", () -> count(onB, 1L) == 1);
        assertEquals(0, b.channel.getGaps());
    }

    /** With a region prefix, the regions are named with it, natural id regions included. */
    @Test
    public void aRegionPrefixQualifiesEveryRegion() throws Exception {
        final TestNode a = node("A", regions("Aggr.Thing", "Aggr.Thing##NaturalId"));
        final TestNode b = node("B", regions("Aggr.Thing", "Aggr.Thing##NaturalId"));
        awaitView(a, b);
        final SessionFactory onA = sessionFactory(a, true, "Aggr", Thing.class);
        final SessionFactory onB = sessionFactory(b, false, "Aggr", Thing.class);
        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.persist(new Thing(1L, "one", "old"));
            tx.commit();
        }
        assertEquals("old", labelByCode(onB));
        assertEquals(1, b.cache("Aggr.Thing##NaturalId").getNativeCache().estimatedSize());

        try (Session session = onA.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.get(Thing.class, 1L).setLabel("new");
            tx.commit();
        }

        await("B reads the new label", () -> "new".equals(label(onB)));
    }

    @Test
    public void aRegionMissingFromTheListFailsTheSessionFactory() throws Exception {
        final TestNode a = node("A", regions(ENTITY));
        try {
            sessionFactory(a, true);
            fail();
        } catch (RuntimeException expected) {
            final List<String> messages = new ArrayList<>();
            for (Throwable t = expected; t != null; t = t.getCause()) {
                messages.add(String.valueOf(t.getMessage()));
            }
            assertTrue(messages.toString(), messages.toString().contains(NATURAL_ID));
        }
    }

    @Test
    public void theDefaultQueryRegionsFallBackToTheirLegacyNames() throws Exception {
        final TestNode a =
                node(
                        "A",
                        regions(
                                ENTITY,
                                NATURAL_ID,
                                "org.hibernate.cache.internal.StandardQueryCache",
                                "org.hibernate.cache.spi.UpdateTimestampsCache"));
        final StandardServiceRegistry registry =
                new StandardServiceRegistryBuilder()
                        .applySetting(AvailableSettings.URL, database)
                        .applySetting(AvailableSettings.USER, "sa")
                        .applySetting(AvailableSettings.PASS, "")
                        .applySetting(AvailableSettings.HBM2DDL_AUTO, "create")
                        .applySetting(AvailableSettings.USE_SECOND_LEVEL_CACHE, true)
                        .applySetting(AvailableSettings.USE_QUERY_CACHE, true)
                        .applySetting(
                                AvailableSettings.CACHE_REGION_FACTORY,
                                new InvalidatingRegionFactory(a.caches))
                        .build();
        final SessionFactory factory =
                new MetadataSources(registry)
                        .addAnnotatedClass(Thing.class)
                        .buildMetadata()
                        .buildSessionFactory();
        closeables.add(factory);
        try (Session session = factory.openSession()) {
            final Transaction tx = session.beginTransaction();
            session.persist(new Thing(1L, "one", "old"));
            tx.commit();
        }
        try (Session session = factory.openSession()) {
            session.createQuery("from Thing", Thing.class).setCacheable(true).list();
        }
        assertEquals(
                1,
                a.cache("org.hibernate.cache.internal.StandardQueryCache")
                        .getNativeCache()
                        .estimatedSize());
        assertTrue(
                Arrays.asList(1L, 2L)
                        .contains(
                                a.cache("org.hibernate.cache.spi.UpdateTimestampsCache")
                                        .getNativeCache()
                                        .estimatedSize()));
    }
}
