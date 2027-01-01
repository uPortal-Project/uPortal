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
package org.apereo.portal.persistence.roundtrip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.metamodel.PluralAttribute;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.hibernate.Cache;
import org.hibernate.engine.jdbc.connections.internal.DriverManagerConnectionProviderImpl;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.collection.CollectionPersister;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;

/**
 * A request that reads a collection while another one removes an element must not put the old
 * collection into the second-level cache after the removal.
 *
 * <p>For a collection of entities the cache keeps only the ids. With the id of a removed one, no
 * later request can load the owner until the cache entry expires, which takes up to six hours for
 * the parameters of a portlet. {@code READ_WRITE} compares the time of the change with the start of
 * the reader and doesn't store the old collection. {@code NONSTRICT_READ_WRITE} stores it.
 *
 * <p>The collections come from the mappings, so a new one is tested without a change here.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("parameters")
public class CachedCollectionRaceTest {

    private static final long WAIT_SECONDS = 30;

    private static final Logger HIBERNATE_LOG = (Logger) LoggerFactory.getLogger("org.hibernate");

    private final String unit;
    private final String prefix;

    private EntityManagerFactory emf;
    private int seed = 1;

    public CachedCollectionRaceTest(String unit, String prefix) {
        this.unit = unit;
        this.prefix = prefix;
    }

    public static Collection<Object[]> parameters() {
        return Arrays.asList(
                new Object[] {"PortalDb", ""}, new Object[] {"AggrEventsDb", "AggrEvents"});
    }

    /** The other tests have Hibernate format each value for a log that nobody reads. */
    @BeforeEach
    public void logLess() {
        HIBERNATE_LOG.setLevel(Level.INFO);
    }

    @AfterEach
    public void logAsBefore() {
        HIBERNATE_LOG.setLevel(null);
    }

    @Test
    public void aReadDuringARemovalLeavesNoOldCollectionInTheCache() {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "jakarta.persistence.jdbc.url", "jdbc:hsqldb:mem:CachedCollectionRaceTest" + unit);
        properties.put("jakarta.persistence.jdbc.user", "sa");
        properties.put("jakarta.persistence.jdbc.password", "");
        properties.put("hibernate.hbm2ddl.auto", "create-drop");
        properties.put("hibernate.connection.provider_class", new PausingConnectionProvider());
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(TwoLinkedServers.singleServer()));
        properties.put("hibernate.cache.region_prefix", prefix);
        emf = Persistence.createEntityManagerFactory(unit, properties);
        try {
            final List<CollectionPersister> cached = new ArrayList<>();
            emf.unwrap(SessionFactoryImplementor.class)
                    .getRuntimeMetamodels()
                    .getMappingMetamodel()
                    .forEachCollectionDescriptor(
                            collection -> {
                                if (collection.hasCache()) {
                                    cached.add(collection);
                                }
                            });
            assertTrue(cached.size() >= 5, "Found only " + cached.size() + " collections");
            final Map<String, String> wrong = new TreeMap<>();
            for (final CollectionPersister collection : cached) {
                for (final boolean ownerCached : new boolean[] {true, false}) {
                    int query = 1;
                    while (race(collection, ownerCached, query, wrong)) {
                        query++;
                    }
                    assertTrue(query > 1, collection.getRole() + " was read");
                }
            }
            assertEquals(Collections.emptyMap(), wrong, "Old collections in the cache");
        } finally {
            emf.close();
        }
    }

    /**
     * Removes an element while a reader waits after one of its queries
     *
     * @param query which one, from 1
     * @return false if the reader had fewer queries
     */
    private boolean race(
            CollectionPersister collection,
            boolean ownerCached,
            int query,
            Map<String, String> wrong) {
        final Cache cache = emf.unwrap(SessionFactoryImplementor.class).getCache();
        final Class<?> type = collection.getOwnerEntityPersister().getMappedClass();
        final Object[] stored = store(type);
        final Object id = stored[0];
        cache.evictAllRegions();
        final int size = size(collection, id);
        assertTrue(size > 1, collection.getRole() + " has several elements");
        if (ownerCached) {
            cache.evictCollectionData(collection.getRole());
        } else {
            cache.evictAllRegions();
        }

        final FutureTask<Integer> reader = new FutureTask<>(() -> size(collection, id));
        final Pause pause = new Pause(new Thread(reader, "cache-race-reader"), query);
        PausingConnectionProvider.pause = pause;
        String result = null;
        try {
            pause.reader.start();
            while (!pause.reached.await(10, TimeUnit.MILLISECONDS)) {
                if (reader.isDone()) {
                    reader.get();
                    return false;
                }
            }
            inTransaction(
                    em -> {
                        final Iterator<?> elements =
                                elements(collection, em.find(type, id)).iterator();
                        elements.next();
                        elements.remove();
                        return null;
                    });
            pause.release.countDown();
            reader.get(WAIT_SECONDS, TimeUnit.SECONDS);
            // The owner may be read with its elements first, and only then be in the cache
            for (int read = 1; read <= 2 && result == null; read++) {
                final int next = size(collection, id);
                if (next != size - 1) {
                    result = "has " + next + " elements instead of " + (size - 1);
                }
            }
        } catch (Exception e) {
            result = EntityRoundTripGoldenTest.rootCause(e);
        } finally {
            pause.release.countDown();
            PausingConnectionProvider.pause = null;
            cache.evictAllRegions();
            inTransaction(
                    em -> {
                        em.remove(em.find((Class<?>) stored[1], stored[2]));
                        return null;
                    });
        }
        if (result != null) {
            wrong.putIfAbsent(
                    collection.getRole() + (ownerCached ? ", owner in the cache" : ""),
                    "after query " + query + ": " + result);
        }
        return true;
    }

    /** The id of a new entity with several elements, and the type and id of what to delete */
    private Object[] store(Class<?> type) {
        final Map.Entry<Class<?>, PluralAttribute<?, ?, ?>> parent =
                EntityRoundTripGoldenTest.ownerOf(emf.getMetamodel(), type);
        return inTransaction(
                em -> {
                    final EntityGraphBuilder builder =
                            new EntityGraphBuilder(
                                            em,
                                            emf.getMetamodel(),
                                            new EdgeValues(DatabaseVendor.HSQLDB),
                                            seed)
                                    .withSeveralElements();
                    final Object root;
                    final Object entity;
                    if (parent == null) {
                        root = builder.buildRoot(type, Variant.UNICODE);
                        entity = root;
                    } else {
                        root =
                                builder.buildOwnerOf(
                                        parent.getKey(), parent.getValue(), type, Variant.UNICODE);
                        entity =
                                values(
                                                EntityGraphBuilder.get(
                                                        EntityGraphBuilder.field(parent.getValue()),
                                                        root))
                                        .iterator()
                                        .next();
                    }
                    em.persist(root);
                    em.flush();
                    seed = builder.nextSeed();
                    final PersistenceUnitUtil ids = emf.getPersistenceUnitUtil();
                    return new Object[] {
                        ids.getIdentifier(entity), root.getClass(), ids.getIdentifier(root)
                    };
                });
    }

    private int size(CollectionPersister collection, Object id) {
        final Class<?> type = collection.getOwnerEntityPersister().getMappedClass();
        return inTransaction(em -> elements(collection, em.find(type, id)).size());
    }

    private static Collection<?> elements(CollectionPersister collection, Object owner) {
        final String role = collection.getRole();
        return values(
                collection
                        .getOwnerEntityPersister()
                        .getPropertyValue(owner, role.substring(role.lastIndexOf('.') + 1)));
    }

    private static Collection<?> values(Object collection) {
        return collection instanceof Map
                ? ((Map<?, ?>) collection).values()
                : (Collection<?>) collection;
    }

    private <T> T inTransaction(Function<EntityManager, T> work) {
        final EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            final T result = work.apply(em);
            em.getTransaction().commit();
            return result;
        } finally {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            em.close();
        }
    }

    private static final class Pause {
        private final Thread reader;
        private final AtomicInteger queriesLeft;
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        Pause(Thread reader, int query) {
            this.reader = reader;
            this.queriesLeft = new AtomicInteger(query);
        }

        void afterQuery() throws InterruptedException {
            if (Thread.currentThread() == reader && queriesLeft.decrementAndGet() == 0) {
                reached.countDown();
                release.await(WAIT_SECONDS, TimeUnit.SECONDS);
            }
        }
    }

    /** Pauses a reader when it has the rows, but Hibernate hasn't put anything into the cache */
    private static final class PausingConnectionProvider
            extends DriverManagerConnectionProviderImpl {
        private static final long serialVersionUID = 1L;

        private static volatile Pause pause;

        @Override
        public Connection getConnection() throws SQLException {
            return proxy(Connection.class, super.getConnection());
        }

        @Override
        public void closeConnection(Connection connection) throws SQLException {
            super.closeConnection(connection.unwrap(Connection.class));
        }

        private static <T> T proxy(Class<T> type, T target) {
            return type.cast(
                    Proxy.newProxyInstance(
                            CachedCollectionRaceTest.class.getClassLoader(),
                            new Class<?>[] {type},
                            (proxy, method, args) -> {
                                if (method.getName().equals("unwrap")) {
                                    return target;
                                }
                                final Object result;
                                try {
                                    result = method.invoke(target, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                                if (method.getName().equals("prepareStatement")) {
                                    return proxy(
                                            PreparedStatement.class, (PreparedStatement) result);
                                }
                                final Pause current = pause;
                                if (current != null && method.getName().equals("executeQuery")) {
                                    current.afterQuery();
                                }
                                return result;
                            }));
        }
    }
}
