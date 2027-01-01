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
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.Metamodel;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.jpa.BaseAggrEventsJpaDao;
import org.apereo.portal.jpa.BaseJpaDao;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.hibernate.Cache;
import org.hibernate.Hibernate;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.collection.CollectionPersister;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Every cached query for an entity with collections returns all of their elements, whatever the
 * caches and the session hold.
 *
 * <p>Hibernate takes a cached result apart in a different way for each layout of the query cache
 * ({@code hibernate.cache.query_cache_layout}). With {@code full}, results lose elements if the
 * session that stored them held the entity already. With {@code auto}, a query fails if its session
 * holds an element that isn't saved. No entity may add one when it is only read.
 *
 * <p>The queries come from the DAOs, without their conditions, and the entities are filled from the
 * metamodel. A new DAO, query, entity or collection is tested without a change here.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("parameters")
public class CachedQueryStatesTest {

    private static final String REGION = ".Query";
    private static final String EMPTY_SESSION = "an empty session";

    private static final Logger HIBERNATE_LOG = (Logger) LoggerFactory.getLogger("org.hibernate");

    private final String unit;
    private final String prefix;
    private final Class<? extends BaseJpaDao> daoType;

    private EntityManagerFactory emf;
    private Metamodel metamodel;
    private SessionFactoryImplementor sessionFactory;
    private final Map<Class<?>, ManagedType<?>> types = new HashMap<>();
    private int seed = 1;

    public CachedQueryStatesTest(String unit, String prefix, Class<? extends BaseJpaDao> daoType) {
        this.unit = unit;
        this.prefix = prefix;
        this.daoType = daoType;
    }

    public static Collection<Object[]> parameters() {
        return Arrays.asList(
                new Object[] {"PortalDb", "", BasePortalJpaDao.class},
                new Object[] {"AggrEventsDb", "AggrEvents", BaseAggrEventsJpaDao.class});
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
    public void everyCachedQueryReturnsWholeCollections() throws Exception {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put(
                "jakarta.persistence.jdbc.url", "jdbc:hsqldb:mem:CachedQueryStatesTest" + unit);
        properties.put("jakarta.persistence.jdbc.user", "sa");
        properties.put("jakarta.persistence.jdbc.password", "");
        properties.put("hibernate.hbm2ddl.auto", "create-drop");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(TwoLinkedServers.singleServer()));
        properties.put("hibernate.cache.region_prefix", prefix);
        emf = Persistence.createEntityManagerFactory(unit, properties);
        try {
            metamodel = emf.getMetamodel();
            metamodel.getManagedTypes().forEach(type -> types.put(type.getJavaType(), type));
            sessionFactory = emf.unwrap(SessionFactoryImplementor.class);
            final Map<String, String> wrong = new TreeMap<>();
            final Map<Class<?>, List<CriteriaQuery<?>>> queries = queriesByRoot();
            assertTrue(queries.size() >= 2, "Found only " + queries.keySet());
            for (final Map.Entry<Class<?>, List<CriteriaQuery<?>>> root : queries.entrySet()) {
                check(root.getKey(), root.getValue(), wrong);
            }
            assertEquals(Collections.emptyMap(), wrong, "Wrong results");
        } finally {
            emf.close();
        }
    }

    /** The queries of the DAOs for entities that have a collection, or lead to one */
    private Map<Class<?>, List<CriteriaQuery<?>>> queriesByRoot() throws Exception {
        final Map<Class<?>, List<CriteriaQuery<?>>> queries = new LinkedHashMap<>();
        for (final Class<?> dao : daosWithCachedQueries()) {
            if (!daoType.isAssignableFrom(dao)) {
                continue;
            }
            for (final CriteriaQuery<?> query : queriesOf(dao)) {
                final Class<?> type = query.getResultType();
                if (metamodel.getEntities().stream().noneMatch(e -> e.getJavaType() == type)) {
                    continue;
                }
                if (hasCollections(type, new HashSet<>())) {
                    queries.computeIfAbsent(type, t -> new ArrayList<>(plain(t))).add(query);
                }
            }
        }
        return queries;
    }

    /** What a DAO that builds its query for each call can ask */
    private <T> List<CriteriaQuery<?>> plain(Class<T> type) {
        final CriteriaQuery<T> query = emf.getCriteriaBuilder().createQuery(type);
        query.select(query.from(type));
        return Collections.singletonList(query);
    }

    /** A DAO compiles each of its queries once when it starts. */
    private List<CriteriaQuery<?>> queriesOf(Class<?> daoClass) throws Exception {
        final List<CriteriaQuery<?>> queries = new ArrayList<>();
        final EntityManager recorder =
                (EntityManager)
                        Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {EntityManager.class},
                                (proxy, method, args) -> {
                                    if (method.getName().equals("getEntityManagerFactory")) {
                                        return emf;
                                    }
                                    if (method.getName().equals("createQuery")) {
                                        queries.add((CriteriaQuery<?>) args[0]);
                                        return null;
                                    }
                                    throw new UnsupportedOperationException(method.toString());
                                });
        final TransactionOperations noTransaction =
                new TransactionOperations() {
                    @Override
                    public <T> T execute(TransactionCallback<T> action) {
                        return action.doInTransaction(new SimpleTransactionStatus());
                    }
                };
        final BaseJpaDao dao = (BaseJpaDao) EntityGraphBuilder.instantiate(daoClass);
        if (dao instanceof BasePortalJpaDao) {
            ((BasePortalJpaDao) dao).setEntityManager(recorder);
            ((BasePortalJpaDao) dao).setTransactionOperations(noTransaction);
        } else {
            ((BaseAggrEventsJpaDao) dao).setEntityManager(recorder);
            ((BaseAggrEventsJpaDao) dao).setTransactionOperations(noTransaction);
        }
        dao.afterPropertiesSet();
        return queries;
    }

    private <T> void check(
            Class<T> type, List<CriteriaQuery<?>> queries, Map<String, String> wrong) {
        final List<Object> ids = new ArrayList<>();
        inSession(
                em -> {
                    em.getTransaction().begin();
                    final EntityGraphBuilder builder =
                            new EntityGraphBuilder(
                                            em,
                                            metamodel,
                                            new EdgeValues(DatabaseVendor.HSQLDB),
                                            seed)
                                    .withSeveralElements();
                    for (final Variant variant : Arrays.asList(Variant.MAX, Variant.UNICODE)) {
                        final T entity = builder.buildRoot(type, variant);
                        em.persist(entity);
                        em.flush();
                        ids.add(emf.getPersistenceUnitUtil().getIdentifier(entity));
                    }
                    em.getTransaction().commit();
                    seed = builder.nextSeed();
                });
        final String id =
                metamodel.entity(type).getSingularAttributes().stream()
                        .filter(SingularAttribute::isId)
                        .findFirst()
                        .get()
                        .getName();
        for (final CriteriaQuery<?> query : queries) {
            // Instead of the conditions of the DAO, whose values the test doesn't know
            query.where(query.getRoots().iterator().next().get(id).in(ids));
        }
        final Set<String> regions = new TreeSet<>();
        final Set<String> filled = new TreeSet<>();
        final String[] expected = {null};
        sessionFactory.getCache().evictAllRegions();
        inSession(
                em ->
                        expected[0] =
                                render(
                                        ids.stream()
                                                .map(key -> em.find(type, key))
                                                .collect(Collectors.toList()),
                                        regions,
                                        filled));
        assertEquals(
                regions.stream()
                        .filter(region -> region.contains("#"))
                        .collect(Collectors.toCollection(TreeSet::new)),
                filled,
                "Collections with several elements");

        final Map<String, Consumer<EntityManager>> sessions = new LinkedHashMap<>();
        sessions.put(EMPTY_SESSION, em -> {});
        sessions.put("a session with one of the entities", em -> em.find(type, ids.get(0)));
        sessions.put(
                "a session with the elements",
                em -> {
                    for (final String region : regions) {
                        if (!region.contains("#") && !region.equals(type.getName())) {
                            em.createQuery("select e from " + region + " e").getResultList();
                        }
                    }
                });
        for (int i = 0; i < queries.size(); i++) {
            final CriteriaQuery<?> query = queries.get(i);
            sessions.put("a session that ran the query", em -> run(em, query));
            for (final String first : sessions.keySet()) {
                for (final Set<String> empty : emptied(regions)) {
                    for (final String second : sessions.keySet()) {
                        if (empty.size() == 1
                                && !(first.equals(EMPTY_SESSION) && second.equals(EMPTY_SESSION))) {
                            continue; // All sessions meet only the kinds of regions, to save time
                        }
                        sessionFactory.getCache().evictAllRegions();
                        inSession(
                                em -> {
                                    sessions.get(first).accept(em);
                                    evict(REGION); // So that this session stores a result
                                    run(em, query);
                                });
                        // The entities get into their caches also if the query didn't read them
                        empty.forEach(this::evict);
                        for (int read = 1; read <= 2; read++) {
                            final Consumer<EntityManager> before =
                                    sessions.get(read == 1 ? second : EMPTY_SESSION);
                            final String[] actual = {null};
                            try {
                                inSession(
                                        em -> {
                                            before.accept(em);
                                            actual[0] =
                                                    render(
                                                            run(em, query),
                                                            new TreeSet<>(),
                                                            new TreeSet<>());
                                        });
                            } catch (RuntimeException e) {
                                actual[0] = e.toString();
                            }
                            if (!expected[0].equals(actual[0])) {
                                wrong.putIfAbsent(
                                        type.getSimpleName() + " query " + i,
                                        "stored by "
                                                + first
                                                + ", without "
                                                + empty
                                                + " in the caches, read "
                                                + read
                                                + " by "
                                                + second
                                                + ": "
                                                + (actual[0].startsWith("[")
                                                        ? "not what the database has"
                                                        : actual[0]));
                            }
                        }
                    }
                }
            }
        }
    }

    /** Which regions can be empty: each alone, all of a kind, and all, with and without results */
    private static Collection<Set<String>> emptied(Set<String> regions) {
        final Set<Set<String>> all = new LinkedHashSet<>();
        all.add(Collections.emptySet());
        regions.forEach(region -> all.add(Collections.singleton(region)));
        for (final boolean collections : new boolean[] {false, true}) {
            all.add(
                    regions.stream()
                            .filter(region -> region.contains("#") == collections)
                            .collect(Collectors.toCollection(TreeSet::new)));
        }
        all.add(regions);
        for (final Set<String> some : Arrays.asList(Collections.<String>emptySet(), regions)) {
            final Set<String> withResults = new TreeSet<>(some);
            withResults.add(REGION);
            all.add(withResults);
        }
        return all;
    }

    private void evict(String region) {
        final Cache cache = sessionFactory.getCache();
        if (region.equals(REGION)) {
            cache.evictQueryRegions();
        } else if (region.contains("#")) {
            cache.evictCollectionData(region.replace('#', '.'));
        } else {
            cache.evictEntityData(region);
        }
    }

    private static List<?> run(EntityManager em, CriteriaQuery<?> query) {
        // As BaseJpaDao.createCachedQuery
        return em.createQuery(query)
                .setHint("org.hibernate.cacheable", true)
                .setHint(
                        "org.hibernate.cacheRegion",
                        query.getRoots().iterator().next().getJavaType().getName() + REGION)
                .getResultList();
    }

    private void inSession(Consumer<EntityManager> work) {
        final EntityManager em = emf.createEntityManager();
        try {
            work.accept(em);
        } finally {
            em.close();
        }
    }

    /** Whether the entity, or one that it loads, has a collection that is loaded with it */
    private boolean hasCollections(Class<?> type, Set<Class<?>> visited) {
        for (final ManagedType<?> managed : metamodel.getManagedTypes()) {
            if (!type.isAssignableFrom(managed.getJavaType())
                    || !visited.add(managed.getJavaType())) {
                continue;
            }
            for (final Attribute<?, ?> attribute : managed.getAttributes()) {
                if (attribute.isCollection()
                        ? !isLazy((PluralAttribute<?, ?, ?>) attribute)
                        : hasCollections(EntityGraphBuilder.field(attribute).getType(), visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String role(Attribute<?, ?> attribute) {
        return attribute.getDeclaringType().getJavaType().getName() + "#" + attribute.getName();
    }

    private boolean isLazy(PluralAttribute<?, ?, ?> attribute) {
        final CollectionPersister collection =
                sessionFactory
                        .getMappingMetamodel()
                        .getCollectionDescriptor(role(attribute).replace('#', '.'));
        return collection.isLazy();
    }

    /**
     * The entities as text, with everything that is loaded with them
     *
     * @param regions gets the names of the entities, and of the collections with a #
     * @param filled gets the collections that have several elements somewhere
     */
    private String render(Collection<?> entities, Set<String> regions, Set<String> filled) {
        final List<String> texts = new ArrayList<>();
        for (final Object entity : entities) {
            texts.add(render(entity, new ArrayDeque<>(), regions, filled));
        }
        Collections.sort(texts);
        return texts.toString();
    }

    private String render(
            Object value, Deque<Object> path, Set<String> regions, Set<String> filled) {
        final Object instance = Hibernate.unproxy(value);
        final ManagedType<?> type = instance == null ? null : types.get(instance.getClass());
        if (type == null) {
            return EntityGraphComparator.render(instance);
        }
        final String name = type.getJavaType().getSimpleName();
        if (path.stream().anyMatch(outer -> outer == instance)) {
            return name;
        }
        if (type instanceof EntityType) {
            regions.add(type.getJavaType().getName());
        }
        path.push(instance);
        final StringBuilder text = new StringBuilder(name).append('{');
        for (final Attribute<?, ?> attribute : EntityGraphBuilder.sorted(type.getAttributes())) {
            final Field field = EntityGraphBuilder.field(attribute);
            if (attribute.isCollection() && isLazy((PluralAttribute<?, ?, ?>) attribute)) {
                continue;
            }
            final Object content = EntityGraphBuilder.get(field, instance);
            text.append(attribute.getName()).append('=');
            if (attribute.isCollection()) {
                regions.add(role(attribute));
                final List<String> elements = new ArrayList<>();
                if (content instanceof Map) {
                    ((Map<?, ?>) content)
                            .forEach(
                                    (key, element) ->
                                            elements.add(
                                                    EntityGraphComparator.render(key)
                                                            + ":"
                                                            + render(
                                                                    element, path, regions,
                                                                    filled)));
                } else if (content != null) {
                    for (final Object element : (Collection<?>) content) {
                        elements.add(render(element, path, regions, filled));
                    }
                }
                if (elements.size() > 1) {
                    filled.add(role(attribute));
                }
                if (!EntityGraphComparator.isOrdered(field)) {
                    Collections.sort(elements);
                }
                text.append(elements);
            } else {
                text.append(render(content, path, regions, filled));
            }
            text.append(' ');
        }
        path.pop();
        return text.append('}').toString();
    }

    private static List<Class<?>> daosWithCachedQueries() throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        while (!Files.exists(root.resolve("settings.gradle"))) {
            root = root.getParent();
        }
        final List<Class<?>> daos = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.sorted().collect(Collectors.toList())) {
                final String path = file.toString().replace('\\', '/');
                final int source = path.indexOf("/src/main/java/");
                if (source < 0 || path.contains("/build/") || !path.endsWith(".java")) {
                    continue;
                }
                if (Files.readString(file).contains("createCachedQuery(")) {
                    final Class<?> dao =
                            Class.forName(
                                    path.substring(
                                                    source + "/src/main/java/".length(),
                                                    path.length() - ".java".length())
                                            .replace('/', '.'));
                    if (!Modifier.isAbstract(dao.getModifiers())) {
                        daos.add(dao);
                    }
                }
            }
        }
        return daos;
    }
}
