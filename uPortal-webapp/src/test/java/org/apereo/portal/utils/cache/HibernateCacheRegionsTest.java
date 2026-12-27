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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.cache.hibernate.InvalidatingRegionFactory;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.CacheRegionList;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.events.aggr.login.LoginPortalEventAggregator;
import org.hibernate.Session;
import org.hibernate.cache.CacheException;
import org.hibernate.cache.spi.access.CollectionDataAccess;
import org.hibernate.cache.spi.access.EntityDataAccess;
import org.hibernate.cache.spi.access.NaturalIdDataAccess;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.persister.collection.CollectionPersister;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.type.Type;
import org.junit.Test;

/**
 * Every second-level cache region of the two cached persistence units must be in
 * cache-regions.properties. The portal doesn't start without a region that Hibernate builds at
 * startup. This test boots both units with the portal's region factory, so that a missing region
 * stops the build, and also asks for the regions of the cached queries, which Hibernate builds when
 * the query runs.
 */
public class HibernateCacheRegionsTest {

    /** Persistence unit -> hibernate.cache.region_prefix, as the persistence contexts set it */
    private static final Map<String, String> UNITS = new TreeMap<>();

    static {
        UNITS.put("AggrEventsDb", "AggrEvents");
        UNITS.put("PortalDb", "");
    }

    /** The names Hibernate 5.3 and later give the regions that every cached query uses */
    private static final List<String> DEFAULT_REGIONS =
            Arrays.asList("default-query-results-region", "default-update-timestamps-region");

    /** The Hibernate 4 and 5.2 names, which 5.6 still accepts with warning HHH90001007 */
    private static final List<String> LEGACY_DEFAULT_REGIONS =
            Arrays.asList(
                    "org.hibernate.cache.internal.StandardQueryCache",
                    "org.hibernate.cache.spi.UpdateTimestampsCache");

    private static final Pattern QUERY_ROOT =
            Pattern.compile("\\.from\\(\\s*(\\w+)\\.class\\s*\\)");

    @Test
    public void everyRegionIsInTheList() throws IOException {
        final Set<String> queryRoots = rootsOfCachedQueries();
        final InvalidatingCacheManager cacheManager = TwoLinkedServers.singleServer();
        final Set<String> queryRegions = new TreeSet<>();
        final Set<String> missing = new TreeSet<>();
        for (final Map.Entry<String, String> unit : UNITS.entrySet()) {
            // Fails here for an entity, collection or natural-id region that isn't in the list
            final EntityManagerFactory entityManagerFactory =
                    boot(unit.getKey(), unit.getValue(), cacheManager);
            try {
                final SessionFactoryImplementor sessionFactory =
                        entityManagerFactory.unwrap(SessionFactoryImplementor.class);
                for (final EntityPersister persister :
                        sessionFactory.getMappingMetamodel().streamEntityDescriptors().toList()) {
                    final String entity = persister.getEntityName();
                    if (!queryRoots.contains(entity.substring(entity.lastIndexOf('.') + 1))) {
                        continue;
                    }
                    // BaseJpaDao.createCachedQuery names the region after the query's root
                    final String region = entity + ".Query";
                    queryRegions.add(region);
                    try {
                        sessionFactory.getCache().getQueryResultsCache(region);
                    } catch (CacheException e) {
                        missing.add(qualified(unit.getValue(), region));
                    }
                }
            } finally {
                entityManagerFactory.close();
            }
        }
        assertEquals(
                "Cached queries read these regions, and cache-regions.properties lacks them",
                new TreeSet<String>(),
                missing);
        // Guard against a scan that finds nothing, such as after a changed source layout
        assertTrue("Found only these query regions: " + queryRegions, queryRegions.size() >= 20);
    }

    /**
     * A cached query result must not hold the rows of a cached collection. Hibernate 6.6 leaves
     * columns out of them when the session already holds the collection's owner, and the next
     * session then gets a collection with elements missing (see LocalAccountQueryCacheTest).
     */
    @Test
    public void queryResultsHoldNoRowsOfCachedCollections() {
        final Set<String> stored = new TreeSet<>();
        for (final Map.Entry<String, String> unit : UNITS.entrySet()) {
            final EntityManagerFactory entityManagerFactory =
                    boot(unit.getKey(), unit.getValue(), TwoLinkedServers.singleServer());
            try {
                entityManagerFactory
                        .unwrap(SessionFactoryImplementor.class)
                        .getMappingMetamodel()
                        .forEachCollectionDescriptor(
                                collection -> {
                                    if (collection.hasCache()
                                            && !collection.useShallowQueryCacheLayout()) {
                                        stored.add(collection.getRole());
                                    }
                                });
            } finally {
                entityManagerFactory.close();
            }
        }
        assertEquals("Collections stored in query results", new TreeSet<String>(), stored);
    }

    @Test
    public void aUnitDoesNotStartWithoutOneOfItsRegions() {
        final String region = "org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl.parameters";
        final CacheRegionList list = TwoLinkedServers.regionList();
        final List<CacheRegion> regions =
                list.toRegions((r, key, value) -> {}, RegionTaggedCacheEntryPurger::tagsOf);
        assertTrue(regions.removeIf(r -> region.equals(r.getName())));
        try {
            boot(
                            "PortalDb",
                            "",
                            new InvalidatingCacheManager(regions, null, list.getKeptOnClearAll()))
                    .close();
            fail("PortalDb started without " + region);
        } catch (RuntimeException expected) {
            assertTrue(rootMessage(expected), rootMessage(expected).contains(region));
        }
    }

    /**
     * A cached query of the aggregation unit stores its result in the region with the unit's prefix
     * once.
     */
    @Test
    public void aCachedAggregationQueryUsesItsOwnRegion() {
        final String region = "org.apereo.portal.events.aggr.dao.jpa.QuarterDetailImpl.Query";
        final InvalidatingCacheManager cacheManager = TwoLinkedServers.singleServer();
        final Map<String, Object> schema = new HashMap<>();
        schema.put("hibernate.hbm2ddl.auto", "create-drop");
        final EntityManagerFactory entityManagerFactory =
                boot("AggrEventsDb", "AggrEvents", cacheManager, schema);
        try {
            // Twice: Hibernate stores the result on the first run and reads it on the second
            for (int i = 0; i < 2; i++) {
                final EntityManager entityManager = entityManagerFactory.createEntityManager();
                try {
                    // The hints of BaseJpaDao.createCachedQuery
                    entityManager
                            .createQuery("select q from QuarterDetailImpl q")
                            .setHint("org.hibernate.cacheable", true)
                            .setHint("org.hibernate.cacheRegion", region)
                            .getResultList();
                } finally {
                    entityManager.close();
                }
            }
            assertEquals(
                    "Query results in AggrEvents." + region,
                    1,
                    cacheManager.getCache("AggrEvents." + region).getNativeCache().asMap().size());
        } finally {
            entityManagerFactory.close();
        }
    }

    @Test
    public void theDefaultRegionsUseTheCurrentNames() {
        final Set<String> expected = new TreeSet<>();
        final Set<String> legacy = new TreeSet<>();
        for (final String prefix : UNITS.values()) {
            for (final String region : DEFAULT_REGIONS) {
                expected.add(qualified(prefix, region));
            }
            for (final String region : LEGACY_DEFAULT_REGIONS) {
                legacy.add(qualified(prefix, region));
            }
        }

        final Set<String> configured = TwoLinkedServers.regionList().getNames();
        final Set<String> absent = new TreeSet<>(expected);
        absent.removeAll(configured);
        assertEquals("Default regions that the list lacks", new TreeSet<String>(), absent);
        legacy.retainAll(configured);
        assertEquals("Default regions under Hibernate 4 names", new TreeSet<String>(), legacy);
    }

    /**
     * The portlet registry and the portlet manager read every published portlet. If one of these
     * caches is smaller than what the portlets need, each request reads the rest from the database
     * again.
     */
    @Test
    public void theCachesHoldAllPortletsOfALargeSite() {
        final int portlets = 5000;
        final Map<String, Integer> needed = new TreeMap<>();
        needed.put("PortletDefinitionImpl", portlets);
        needed.put("PortletDefinitionImpl-NaturalId", portlets);
        needed.put("PortletDefinitionImpl.lifecycleEntries", portlets);
        needed.put("PortletLifecycleEntryImpl", 3 * portlets);
        needed.put("PortletPreferenceImpl", 3 * portlets);
        needed.put("PortletPreferenceImpl.values", 3 * portlets);

        final InvalidatingCacheManager cacheManager = TwoLinkedServers.singleServer();
        final Set<String> tooSmall = new TreeSet<>();
        needed.forEach(
                (name, entries) -> {
                    final CacheRegion region =
                            cacheManager
                                    .getCache("org.apereo.portal.portlet.dao.jpa." + name)
                                    .getRegion();
                    if (region.getMaximumSize() < entries) {
                        tooSmall.add(region.getName() + " size=" + region.getMaximumSize());
                    }
                });
        assertEquals("Caches too small for " + portlets, new TreeSet<String>(), tooSmall);
    }

    /**
     * The timestamps regions copy every change to the other servers, never move back, and are kept
     * when a server empties its caches after a merge. Without the newest timestamp, Hibernate takes
     * an outdated query result for current.
     */
    @Test
    public void theTimestampsRegionsAreCopiedAndKept() {
        final InvalidatingCacheManager cacheManager = TwoLinkedServers.singleServer();
        final Set<String> timestamps = new TreeSet<>();
        for (final String prefix : UNITS.values()) {
            final String name = qualified(prefix, "default-update-timestamps-region");
            timestamps.add(name);
            final CacheRegion region = cacheManager.getCache(name).getRegion();
            assertEquals(name, ReplicationMode.COPY, region.getReplication());
            assertTrue(name, region.isForwardOnly());
        }
        final Set<String> kept = new TreeSet<>(TwoLinkedServers.regionList().getKeptOnClearAll());
        timestamps.add("org.apereo.portal.RDBMUserIdentityStore.userLockCache");
        timestamps.add("org.apereo.portal.url.RemovedUserSessionFilter.removedUserIds");
        timestamps.add("org.apereo.portal.security.oauth.SignIns.ended");
        assertEquals(timestamps, kept);
    }

    /**
     * The channel reads only the key classes it knows (InvalidationChannel's key filter). A key it
     * refuses empties the whole cache on the other server. This sends the real keys of every cache
     * with a {@code cluster} setting: Hibernate's and those of the portal's own code.
     */
    @Test
    public void theKeysOfEverySentCacheReachTheOtherServer() throws Exception {
        try (TwoLinkedServers servers = new TwoLinkedServers()) {
            final Set<String> checked = new TreeSet<>();
            final Set<String> emptied = new TreeSet<>();
            for (final Map.Entry<String, String> unit : UNITS.entrySet()) {
                final EntityManagerFactory entityManagerFactory =
                        boot(unit.getKey(), unit.getValue(), servers.a());
                try {
                    sampleKeys(entityManagerFactory.unwrap(SessionFactoryImplementor.class))
                            .forEach(
                                    (region, key) -> {
                                        final String name = qualified(unit.getValue(), region);
                                        if (servers.a().getCache(name).getRegion().getReplication()
                                                != ReplicationMode.LOCAL) {
                                            checked.add(name);
                                            if (!removedAloneOnB(servers, name, key)) {
                                                emptied.add(name);
                                            }
                                        }
                                    });
                } finally {
                    entityManagerFactory.close();
                }
            }
            PortalCacheKeys.all(servers.a())
                    .forEach(
                            (name, keys) -> {
                                checked.add(name);
                                final CacheRegion region = servers.a().getCache(name).getRegion();
                                for (Object key : keys) {
                                    for (Object tag :
                                            RegionTaggedCacheEntryPurger.tagsOf(key, null)) {
                                        assertTrue(
                                                name + " names the type of " + tag,
                                                region.getTagTypes()
                                                        .contains(
                                                                ((CacheEntryTag) tag)
                                                                        .getTagType()));
                                    }
                                    if (!removedAloneOnB(servers, name, key)) {
                                        emptied.add(name);
                                    }
                                }
                            });
            // These keys have a java.sql.Date or java.sql.Time. uPortal never deletes a dimension
            // row, so it never sends one, and the filter doesn't have to allow the two classes.
            final Set<String> neverSent = new TreeSet<>();
            for (final String dimension : Arrays.asList("DateDimensionImpl", "TimeDimensionImpl")) {
                neverSent.add(
                        "AggrEvents.org.apereo.portal.events.aggr.dao.jpa."
                                + dimension
                                + "-NaturalId");
            }
            assertEquals("Caches emptied, as the other server refused the key", neverSent, emptied);

            final Set<String> sent = new TreeSet<>(servers.a().getCacheNames());
            sent.removeIf(
                    name ->
                            servers.a().getCache(name).getRegion().getReplication()
                                    == ReplicationMode.LOCAL);
            assertEquals("The caches with a cluster setting, and those checked", sent, checked);
        }
    }

    /** Whether B removed the key's entry and kept the others. */
    private static boolean removedAloneOnB(TwoLinkedServers servers, String name, Object key) {
        final InvalidatingCache b = servers.b().getCache(name);
        b.put(key, "old");
        b.put("another entry", "kept");
        servers.a().getCache(name).evict(key);
        servers.deliver();
        assertNull(name + " removes " + key, b.get(key));
        // B empties a cache when it can't read the key
        return b.get("another entry") != null;
    }

    /** Region -> a key as Hibernate builds it, for entities, collections and natural ids. */
    private static Map<String, Object> sampleKeys(SessionFactoryImplementor sessionFactory) {
        final Map<String, Object> keys = new TreeMap<>();
        try (Session session = sessionFactory.openSession()) {
            for (final EntityPersister entity :
                    sessionFactory.getMappingMetamodel().streamEntityDescriptors().toList()) {
                if (entity.canReadFromCache()) {
                    final EntityDataAccess access = entity.getCacheAccessStrategy();
                    keys.put(
                            access.getRegion().getName(),
                            access.generateCacheKey(
                                    sample(entity.getIdentifierType()),
                                    entity,
                                    sessionFactory,
                                    null));
                }
                if (entity.hasNaturalIdCache()) {
                    final NaturalIdDataAccess access = entity.getNaturalIdCacheAccessStrategy();
                    keys.put(
                            access.getRegion().getName(),
                            access.generateCacheKey(
                                    sampleNaturalId(entity),
                                    entity,
                                    (SharedSessionContractImplementor) session));
                }
            }
            for (final CollectionPersister collection :
                    sessionFactory.getMappingMetamodel().streamCollectionDescriptors().toList()) {
                if (collection.hasCache()) {
                    final CollectionDataAccess access = collection.getCacheAccessStrategy();
                    keys.put(
                            access.getRegion().getName(),
                            access.generateCacheKey(
                                    sample(collection.getKeyType()),
                                    collection,
                                    sessionFactory,
                                    null));
                }
            }
        }
        return keys;
    }

    /** Hibernate takes the value itself for a natural id of one property, and an array for more. */
    private static Object sampleNaturalId(EntityPersister entity) {
        final Object[] values =
                Arrays.stream(entity.getNaturalIdentifierProperties())
                        .mapToObj(i -> sample(entity.getPropertyTypes()[i]))
                        .toArray();
        return values.length == 1 ? values[0] : values;
    }

    private static Object sample(Type type) {
        final Class<?> java = type.getReturnedClass();
        if (type.isEntityType()) {
            return null;
        } else if (java == String.class) {
            return "key";
        } else if (java == Long.class || java == long.class) {
            return 1L;
        } else if (java == Integer.class || java == int.class) {
            return 1;
        } else if (java == LocalDate.class) {
            return LocalDate.of(2026, 1, 2);
        } else if (java == LocalTime.class) {
            return LocalTime.of(3, 4);
        } else if (java == Class.class) {
            // The only classes in a natural id are the aggregators'
            return LoginPortalEventAggregator.class;
        } else if (java.isEnum()) {
            return java.getEnumConstants()[0];
        }
        throw new AssertionError("No sample for " + java);
    }

    private static String qualified(String prefix, String region) {
        return prefix.isEmpty() ? region : prefix + "." + region;
    }

    private static String rootMessage(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    private static EntityManagerFactory boot(
            String unit, String prefix, InvalidatingCacheManager cacheManager) {
        return boot(unit, prefix, cacheManager, new HashMap<String, Object>());
    }

    private static EntityManagerFactory boot(
            String unit,
            String prefix,
            InvalidatingCacheManager cacheManager,
            Map<String, Object> extra) {
        final Map<String, Object> properties = new HashMap<>();
        properties.put("jakarta.persistence.jdbc.driver", "org.hsqldb.jdbcDriver");
        properties.put("jakarta.persistence.jdbc.url", "jdbc:hsqldb:mem:HibernateCacheRegionsTest");
        properties.put("jakarta.persistence.jdbc.user", "sa");
        properties.put("jakarta.persistence.jdbc.password", "");
        properties.put(
                "hibernate.cache.region.factory_class",
                new InvalidatingRegionFactory(cacheManager));
        properties.put("hibernate.cache.region_prefix", prefix);
        properties.putAll(extra);
        return Persistence.createEntityManagerFactory(unit, properties);
    }

    /**
     * The simple class names of the query roots in every DAO that calls createCachedQuery. A DAO's
     * queries that aren't cached count too, so this can ask for a region more than the portal
     * reads, never for one less.
     */
    static Set<String> rootsOfCachedQueries() throws IOException {
        final List<Path> sources;
        try (Stream<Path> paths = Files.walk(root())) {
            sources =
                    paths.filter(p -> p.toString().endsWith(".java"))
                            .filter(p -> slashed(p).contains("/src/main/"))
                            .filter(p -> !slashed(p).contains("/build/"))
                            .filter(p -> !slashed(p).contains("/node_modules/"))
                            .collect(Collectors.toList());
        }
        final Set<String> roots = new TreeSet<>();
        for (final Path file : sources) {
            final String source = read(file);
            if (!source.contains("createCachedQuery(")) {
                continue;
            }
            final Matcher m = QUERY_ROOT.matcher(source);
            while (m.find()) {
                roots.add(m.group(1));
            }
        }
        return roots;
    }

    private static Path root() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null && !Files.exists(dir.resolve("settings.gradle"))) {
            dir = dir.getParent();
        }
        assertTrue("Could not find the root of the uPortal build", dir != null);
        return dir;
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /** The path with '/' separators, so the filters match on Windows too. */
    private static String slashed(Path path) {
        return path.toString().replace('\\', '/');
    }
}
