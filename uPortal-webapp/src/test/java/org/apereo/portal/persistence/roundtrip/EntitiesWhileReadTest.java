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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.PluralAttribute;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.jpa.ReadingTransactionCoordinatorBuilder;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.PersistenceUnits;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;
import org.slf4j.LoggerFactory;

/**
 * Reads the rows of every entity of PortalDb outside a transaction, where a proxy that is loaded
 * for one of the rows gives the connection back. Without {@link
 * ReadingTransactionCoordinatorBuilder} the query then fails at its next row. So the tests without
 * it show whether an entity does that: its {@code equals}, {@code hashCode}, {@code toString} and
 * {@code @PostLoad} methods and its converters.
 *
 * <p>The entities come from the mappings, so a new one is tested without a change here.
 */
@RunWith(Parameterized.class)
public class EntitiesWhileReadTest {
    private static final Logger HIBERNATE_LOG = (Logger) LoggerFactory.getLogger("org.hibernate");

    private final boolean guarded;

    private EntityManagerFactory emf;
    private final List<Object[]> stored = new ArrayList<>();

    public EntitiesWhileReadTest(boolean guarded) {
        this.guarded = guarded;
    }

    @Parameters(name = "guarded {0}")
    public static Collection<Object[]> parameters() {
        return Arrays.asList(new Object[] {false}, new Object[] {true});
    }

    @Before
    public void storeTwoOfEach() {
        // At TRACE Hibernate itself loads the proxies in a natural id, to log them
        HIBERNATE_LOG.setLevel(Level.INFO);
        final Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "jakarta.persistence.jdbc.url", "jdbc:hsqldb:mem:EntitiesWhileReadTest" + guarded);
        properties.put("jakarta.persistence.jdbc.user", "sa");
        properties.put("jakarta.persistence.jdbc.password", "");
        properties.put("hibernate.hbm2ddl.auto", "create-drop");
        properties.put(
                "hibernate.connection.handling_mode",
                "DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(TwoLinkedServers.singleServer()));
        properties.put("hibernate.cache.use_second_level_cache", "true");
        properties.put("hibernate.cache.use_query_cache", "true");
        if (guarded) {
            properties.put(
                    "hibernate.transaction.coordinator_class",
                    new ReadingTransactionCoordinatorBuilder());
        }
        emf = Persistence.createEntityManagerFactory("PortalDb", properties);

        int seed = 1;
        for (final Class<?> type : types()) {
            for (int i = 0; i < 2; i++) {
                final EntityManager em = emf.createEntityManager();
                em.getTransaction().begin();
                final EntityGraphBuilder builder =
                        new EntityGraphBuilder(
                                        em,
                                        emf.getMetamodel(),
                                        new EdgeValues(DatabaseVendor.HSQLDB),
                                        seed)
                                .withSeveralElements();
                final Map.Entry<Class<?>, PluralAttribute<?, ?, ?>> owner =
                        EntityRoundTripGoldenTest.ownerOf(emf.getMetamodel(), type);
                em.persist(
                        owner == null
                                ? builder.buildRoot(type, Variant.UNICODE)
                                : builder.buildOwnerOf(
                                        owner.getKey(), owner.getValue(), type, Variant.UNICODE));
                em.getTransaction().commit();
                seed = builder.nextSeed();
                em.close();
            }
        }
        for (final Class<?> type : types()) {
            final EntityManager em = emf.createEntityManager();
            for (final Object entity : em.createQuery(query(type)).getResultList()) {
                stored.add(new Object[] {type, emf.getPersistenceUnitUtil().getIdentifier(entity)});
            }
            em.close();
        }
    }

    @After
    public void close() {
        emf.close();
        HIBERNATE_LOG.setLevel(null);
    }

    private List<Class<?>> types() {
        final List<Class<?>> types = new ArrayList<>();
        for (final EntityType<?> type : PersistenceUnits.entityTypes(emf.getMetamodel())) {
            if (!Modifier.isAbstract(type.getJavaType().getModifiers())) {
                types.add(type.getJavaType());
            }
        }
        return types;
    }

    private static String query(Class<?> type) {
        return "SELECT e FROM " + type.getName() + " e";
    }

    @Test
    public void everyEntityCanBeReadWithTheOthersAsProxies() {
        final Set<String> read = new TreeSet<>();
        final Map<String, String> failed = new TreeMap<>();
        for (final Class<?> type : types()) {
            for (final boolean cached : new boolean[] {false, true}) {
                for (final boolean proxies : new boolean[] {false, true}) {
                    for (final boolean stream : new boolean[] {false, true}) {
                        final String label =
                                type.getSimpleName()
                                        + (cached ? ", cached" : "")
                                        + (proxies ? ", others as proxies" : "")
                                        + (stream ? ", one by one" : "");
                        try {
                            read(type, cached, proxies, stream);
                            read.add(type.getSimpleName());
                        } catch (RuntimeException | AssertionError e) {
                            failed.put(label, EntityRoundTripGoldenTest.rootCause(e));
                        }
                    }
                }
            }
        }
        assertEquals("Entities that load while they are read", Collections.emptyMap(), failed);
        // These two use an association in equals and hashCode
        assertTrue(read.toString(), read.contains("PortletEntityImpl"));
        assertTrue(read.toString(), read.contains("StylesheetUserPreferencesImpl"));
        assertEquals(types().size(), read.size());
    }

    /** That a load is noticed without the guard, so the test above can fail. */
    @Test
    public void aProxyLoadedForARowFailsTheQueryWithoutTheGuard() {
        if (guarded) {
            assertEquals(count(PortletDefinitionImpl.class), rowsWithAProxyLoaded());
        } else {
            assertThrows(PersistenceException.class, this::rowsWithAProxyLoaded);
        }
    }

    /**
     * At TRACE Hibernate 7.4 loads the proxies in a natural id to log them. If this fails without
     * the guard after an update, Hibernate has fixed that.
     */
    @Test
    public void theLogOfNaturalIdsFailsTheQueryWithoutTheGuard() {
        HIBERNATE_LOG.setLevel(Level.TRACE);
        final Class<?> preferences =
                types().stream()
                        .filter(
                                type ->
                                        type.getSimpleName()
                                                .equals("StylesheetUserPreferencesImpl"))
                        .findFirst()
                        .orElseThrow();
        if (guarded) {
            read(preferences, false, false, false);
        } else {
            assertThrows(PersistenceException.class, () -> read(preferences, false, false, false));
        }
    }

    private long rowsWithAProxyLoaded() {
        emf.unwrap(SessionFactoryImplementor.class).getCache().evictAllRegions();
        final EntityManager em = emf.createEntityManager();
        try (Stream<String> names =
                em.createQuery("SELECT d.fname FROM PortletDefinitionImpl d", String.class)
                        .getResultStream()) {
            final Object id =
                    stored.stream()
                            .filter(entity -> entity[0] == PortletTypeImpl.class)
                            .findFirst()
                            .orElseThrow()[1];
            final PortletTypeImpl proxy = em.getReference(PortletTypeImpl.class, id);
            long rows = 0;
            for (final Iterator<String> i = names.iterator(); i.hasNext(); rows++) {
                assertNotEquals(i.next(), proxy.getName());
            }
            return rows;
        } finally {
            em.close();
        }
    }

    private long count(Class<?> type) {
        return stored.stream().filter(entity -> entity[0] == type).count();
    }

    private void read(Class<?> type, boolean cached, boolean proxies, boolean stream) {
        if (!cached) {
            emf.unwrap(SessionFactoryImplementor.class).getCache().evictAllRegions();
        }
        final EntityManager em = emf.createEntityManager();
        try {
            if (proxies) {
                for (final Object[] other : stored) {
                    if (other[0] != type) {
                        em.getReference((Class<?>) other[0], other[1]);
                    }
                }
            }
            final long expected = count(type);
            assertTrue(type + " has " + expected, expected >= 2);
            if (!stream) {
                // The query cache is empty the first time, and has the ids the second time
                for (int i = 0; i < 2; i++) {
                    final Query query = em.createQuery(query(type));
                    query.setHint("org.hibernate.cacheable", cached);
                    assertEquals(expected, query.getResultList().size());
                    em.clear();
                }
                return;
            }
            int rows = 0;
            Object previous = null;
            try (Stream<?> entities = em.createQuery(query(type)).getResultStream()) {
                for (final Iterator<?> i = entities.iterator(); i.hasNext(); rows++) {
                    final Object entity = i.next();
                    assertEquals(entity.hashCode(), entity.hashCode());
                    assertTrue(entity.equals(entity));
                    assertNotEquals("", entity.toString());
                    if (previous != null) {
                        assertEquals(previous.equals(entity), entity.equals(previous));
                    }
                    previous = entity;
                }
            }
            assertEquals(expected, rows);
        } finally {
            em.close();
        }
    }
}
