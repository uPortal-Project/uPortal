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
package org.apereo.portal.tenants;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.PersistenceException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.jpa.StylesheetParameterDescriptorImpl;
import org.apereo.portal.layout.om.IStylesheetData.Scope;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetParameterDescriptor;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.persondir.LocalAccountQuery;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.cache.internal.NaturalIdCacheKey;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Pins how uPortal's two string column types behave: fnames, which are checked on the way in and
 * out, and strings stored with a "_" in front, so that an empty one isn't NULL on Oracle. Every
 * check reads or writes a real entity and compares the columns through plain JDBC. The second-level
 * cache is on, as in the portal. {@link JpaTenant} has all three uses (an fname, map keys and map
 * values), so the test is in its package.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class StringColumnTypesTest extends BasePortalJpaDaoTest {
    @Autowired private ApplicationContext applicationContext;
    @Autowired private JdbcOperations jdbc;
    @Autowired private ILocalAccountDao localAccountDao;
    @Autowired private IPermissionOwnerDao permissionOwnerDao;
    @Autowired private IStylesheetDescriptorDao stylesheetDescriptorDao;

    private ITenantDao tenantDao;
    private SessionFactoryImplementor sessionFactory;
    private Statistics statistics;

    @BeforeEach
    public void setUp() {
        // Not a bean of this context. The context wraps it in a proxy of its interface.
        final Class<? extends ITenantDao> daoClass = JpaTenantDao.class;
        tenantDao = applicationContext.getAutowireCapableBeanFactory().createBean(daoClass);
        sessionFactory =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactoryImplementor.class);
        evictAll();
        statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
    }

    @AfterEach
    public void tearDown() {
        statistics.setStatisticsEnabled(false);
        // A test may leave a value that the entity can't load, and the base class loads them all
        jdbc.update("DELETE FROM UP_TENANT_ATTRIBUTES");
        jdbc.update("DELETE FROM UP_TENANT");
        evictAll();
    }

    @Test
    public void mapKeysAndValuesRoundTrip() {
        final Map<String, String> attributes = new HashMap<>();
        attributes.put("", "empty key");
        attributes.put("empty", "");
        attributes.put("space", " ");
        attributes.put("_", "_");
        attributes.put("_prefixed", "_value");
        attributes.put("plain", "Value 1");
        final long id = createTenant("tenant_one", attributes);

        final Map<String, String> stored = new TreeMap<>();
        attributes.forEach((name, value) -> stored.put("_" + name, "_" + value));
        assertEquals(stored, storedAttributes());

        evictAll();
        assertEquals(attributes, readAttributes(id));
    }

    @Test
    public void aNullMapValueStoresNoRow() {
        final Map<String, String> attributes = new HashMap<>();
        attributes.put("none", null);
        attributes.put("some", "x");
        final long id = createTenant("tenant_one", attributes);

        assertEquals(Collections.singletonMap("_some", "_x"), storedAttributes());
        evictAll();
        assertEquals(Collections.singletonMap("some", "x"), readAttributes(id));
    }

    @Test
    public void listElementsRoundTrip() {
        createPerson("zoe", "attr", "first", "", null, "_last");

        assertEquals(
                Arrays.asList("0=_first", "1=_", "3=__last"),
                jdbc.query(
                        "SELECT VALUE_ORDER, ATTR_VALUE FROM UP_PERSON_ATTR_VALUES"
                                + " ORDER BY VALUE_ORDER",
                        (rs, row) -> rs.getInt(1) + "=" + rs.getString(2)));
        evictAll();
        assertEquals(Arrays.asList("first", "", null, "_last"), readPerson("zoe", "attr"));

        // A row whose value is NULL reads as null too
        jdbc.update("UPDATE UP_PERSON_ATTR_VALUES SET ATTR_VALUE = NULL WHERE VALUE_ORDER = 1");
        evictAll();
        assertEquals(Arrays.asList("first", null, null, "_last"), readPerson("zoe", "attr"));
    }

    @Test
    public void aSingleValueKeepsNullAndEmptyApart() {
        final long id =
                this.<Long>execute(
                        () -> {
                            final IStylesheetDescriptor descriptor =
                                    stylesheetDescriptorDao.createStylesheetDescriptor(
                                            "columns", "classpath:/layout/struct/columns.xsl");
                            descriptor.setStylesheetParameterDescriptors(
                                    Arrays.<IStylesheetParameterDescriptor>asList(
                                            parameter("a_null", null),
                                            parameter("b_empty", ""),
                                            parameter("c_value", "x")));
                            stylesheetDescriptorDao.updateStylesheetDescriptor(descriptor);
                            return descriptor.getId();
                        });

        assertEquals(
                Arrays.asList("a_null=null", "b_empty=_", "c_value=_x"),
                jdbc.query(
                        "SELECT DATA_NAME, DEFAULT_VALUE FROM UP_SS_DESC_PARAM ORDER BY DATA_NAME",
                        (rs, row) -> rs.getString(1) + "=" + rs.getString(2)));
        evictAll();
        this.execute(
                () -> {
                    final IStylesheetDescriptor descriptor =
                            stylesheetDescriptorDao.getStylesheetDescriptor(id);
                    assertNull(defaultValue(descriptor, "a_null"));
                    assertEquals("", defaultValue(descriptor, "b_empty"));
                    assertEquals("x", defaultValue(descriptor, "c_value"));
                    return null;
                });
    }

    @Test
    public void aStoredValueWithoutThePrefixIsReported() {
        final long id = createTenant("tenant_one", Collections.singletonMap("key", "value"));
        jdbc.update("UPDATE UP_TENANT_ATTRIBUTES SET ATTR_VALUE = 'value'");
        evictAll();
        assertFailsWith(
                "corrupted, database contained string [value] which should be prefixed by: _",
                () -> readAttributes(id));
    }

    @Test
    public void queriesConvertParametersForKeysAndValues() {
        final Map<String, String> attributes = new HashMap<>();
        attributes.put("a", "1");
        attributes.put("b", "2");
        attributes.put("c", "");
        createTenant("tenant_one", attributes);

        this.execute(
                () -> {
                    final List<?> all =
                            getEntityManager()
                                    .createQuery(
                                            "SELECT index(a), a FROM JpaTenant t"
                                                    + " JOIN t.attributes a ORDER BY index(a)")
                                    .getResultList();
                    assertEquals(3, all.size());
                    assertArrayEquals(new Object[] {"a", "1"}, (Object[]) all.get(0));
                    assertArrayEquals(new Object[] {"b", "2"}, (Object[]) all.get(1));
                    assertArrayEquals(new Object[] {"c", ""}, (Object[]) all.get(2));

                    assertEquals(
                            Collections.singletonList("2"),
                            getEntityManager()
                                    .createQuery(
                                            "SELECT a FROM JpaTenant t JOIN t.attributes a"
                                                    + " WHERE index(a) = :key AND a = :value")
                                    .setParameter("key", "b")
                                    .setParameter("value", "2")
                                    .getResultList());
                    assertEquals(
                            Collections.singletonList("c"),
                            getEntityManager()
                                    .createQuery(
                                            "SELECT index(a) FROM JpaTenant t"
                                                    + " JOIN t.attributes a WHERE a = :value")
                                    .setParameter("value", "")
                                    .getResultList());
                    return null;
                });
    }

    /**
     * The search binds {@code %<term>%}. The term "_" matches any one character, so it tells
     * whether the parameter gets the prefix: with it, the pattern needs a character after the
     * stored prefix, and an empty value doesn't match.
     */
    @Test
    public void theAccountSearchBindsItsPatternThroughTheType() {
        createPerson("empty", "attr", "");
        createPerson("value", "attr", "Value");

        this.execute(
                () -> {
                    assertEquals(Collections.singletonList("value"), search("alu"));
                    assertEquals(Collections.singletonList("value"), search("_"));
                    return null;
                });
    }

    @Test
    public void unchangedValuesAreNotWritten() {
        final Map<String, String> attributes = new HashMap<>();
        attributes.put("a", "1");
        attributes.put("b", "");
        final long id = createTenant("tenant_one", attributes);
        createPerson("zoe", "attr", "x", "", null);
        evictAll();

        final long unchanged =
                statementsOfFlush(
                        () -> {
                            final JpaTenant tenant = getEntityManager().find(JpaTenant.class, id);
                            // Equal strings that aren't the same objects
                            tenant.setFname(new String(tenant.getFname().toCharArray()));
                            tenant.setAttribute("a", new String(new char[] {'1'}));
                            assertNotNull(localAccountDao.getPerson("zoe"));
                        });
        assertEquals(0, unchanged, "statements for equal values");

        final long changed =
                statementsOfFlush(
                        () -> {
                            final JpaTenant tenant = getEntityManager().find(JpaTenant.class, id);
                            tenant.setFname("tenant_two");
                            tenant.setAttribute("a", "2");
                        });
        assertEquals(2, changed, "one row of each table");
        final Map<String, String> stored = new TreeMap<>();
        stored.put("_a", "_2");
        stored.put("_b", "_");
        assertEquals(stored, storedAttributes());
        assertEquals("tenant_two", storedFname());
    }

    @Test
    public void theCacheHoldsTheValuesOfTheEntity() {
        final Map<String, String> attributes = new HashMap<>();
        attributes.put("a", "1");
        attributes.put("b", "");
        final long id = createTenant("tenant_one", attributes);
        evictAll();
        assertEquals(attributes, readAttributes(id));

        // The database now differs, so the next read shows that it came from the cache
        jdbc.update("UPDATE UP_TENANT_ATTRIBUTES SET ATTR_VALUE = '_changed'");
        statistics.clear();
        assertEquals(attributes, readAttributes(id));
        assertEquals(1, statistics.getDomainDataRegionStatistics(role("attributes")).getHitCount());
    }

    @Test
    public void anFnameIsANaturalIdCacheKeyAsItIs() {
        this.execute(() -> permissionOwnerDao.getOrCreatePermissionOwner("Owner", "UP_OWNER-1"));
        assertEquals(
                "UP_OWNER-1",
                jdbc.queryForObject("SELECT OWNER_FNAME FROM UP_PERMISSION_OWNER", String.class));
        evictAll();
        this.execute(() -> permissionOwnerDao.getPermissionOwner("UP_OWNER-1"));
        statistics.clear();
        this.execute(
                () -> {
                    assertNotNull(permissionOwnerDao.getPermissionOwner("UP_OWNER-1"));
                    return null;
                });
        assertEquals(1, statistics.getNaturalIdCacheHitCount());
        assertEquals(0, statistics.getNaturalIdQueryExecutionCount());

        this.execute(
                () -> {
                    final EntityPersister persister =
                            sessionFactory
                                    .getMappingMetamodel()
                                    .getEntityDescriptor(
                                            "org.apereo.portal.permission.dao.jpa.PermissionOwnerImpl");
                    final NaturalIdCacheKey key =
                            (NaturalIdCacheKey)
                                    persister
                                            .getNaturalIdCacheAccessStrategy()
                                            .generateCacheKey(
                                                    "UP_OWNER-1",
                                                    persister,
                                                    getEntityManager()
                                                            .unwrap(
                                                                    SharedSessionContractImplementor
                                                                            .class));
                    assertArrayEquals(
                            new Object[] {"UP_OWNER-1"}, (Object[]) key.getNaturalIdValues());
                    return null;
                });
    }

    @Test
    public void fnamesAreQueriedAndSortedAsStored() {
        createTenant("b_tenant", Collections.emptyMap());
        createTenant("a_tenant", Collections.emptyMap());

        this.execute(
                () -> {
                    assertEquals("a_tenant", tenantDao.getTenantByFName("a_tenant").getFname());
                    assertEquals(
                            Arrays.asList("a_tenant", "b_tenant"),
                            getEntityManager()
                                    .createQuery("SELECT t.fname FROM JpaTenant t ORDER BY t.fname")
                                    .getResultList());
                    assertEquals(
                            Collections.singletonList("b_tenant"),
                            getEntityManager()
                                    .createQuery(
                                            "SELECT t.fname FROM JpaTenant t WHERE t.fname IN"
                                                    + " (:fnames)")
                                    .setParameter("fnames", Arrays.asList("b_tenant", "nope"))
                                    .getResultList());
                    return null;
                });
    }

    /**
     * A tenant that can't exist is reported like one that doesn't: TenantService relies on it. It
     * calls the DAO without the interceptor of {@code execute}, which translates exceptions.
     */
    @Test
    public void aTenantLookupWithoutAValidFnameFindsNothing() {
        for (final String fname : new String[] {"nope", "not valid", "", null}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> tenantDao.getTenantByFName(fname),
                    String.valueOf(fname));
        }
    }

    @Test
    public void anInvalidFnameIsRefused() {
        assertFailsWith(
                "Value being stored 'not valid' does not validate against pattern: ",
                () -> createTenant("not valid", Collections.emptyMap()));
        assertFailsWith(
                "Value being stored '' does not validate against pattern: ",
                () -> createTenant("", Collections.emptyMap()));
        assertFailsWith(
                "Value being stored 'not valid' does not validate against pattern: ",
                () -> this.execute(() -> findTenants("not valid")));
        assertEquals(
                Integer.valueOf(0),
                jdbc.queryForObject("SELECT COUNT(*) FROM UP_TENANT", Integer.class));

        createTenant("tenant_one", Collections.emptyMap());
        jdbc.update("UPDATE UP_TENANT SET TENANT_FNAME = 'not valid'");
        evictAll();
        assertFailsWith(
                "Value from database 'not valid' does not validate against pattern: ",
                () -> this.execute(() -> tenantDao.getAllTenants()));
    }

    /** The types that UPGRADING-6.0.md names for a caller that catches the exception. */
    @Test
    public void anInvalidFnameHasTheExceptionOfWhereItFails() {
        // Caught inside, because the interceptor of execute() translates it as well
        this.execute(
                () ->
                        assertThrows(
                                PersistenceException.class,
                                () -> findTenants("not valid"),
                                "In a call to Hibernate"));
        assertThrows(
                JpaSystemException.class,
                () -> createTenant("not valid", Collections.emptyMap()),
                "At the commit, where Spring translates it");
    }

    private List<?> findTenants(String fname) {
        return getEntityManager()
                .createQuery("SELECT t.fname FROM JpaTenant t WHERE t.fname = :fname")
                .setParameter("fname", fname)
                .getResultList();
    }

    /** How many statements Hibernate prepares to write what the action changed */
    private long statementsOfFlush(Runnable action) {
        return this.<Long>executeInTransaction(
                () -> {
                    action.run();
                    statistics.clear();
                    getEntityManager().flush();
                    return statistics.getPrepareStatementCount();
                });
    }

    private long createTenant(String fname, Map<String, String> attributes) {
        return this.<Long>executeInTransaction(
                () -> {
                    final ITenant tenant = tenantDao.instantiate();
                    tenant.setName("Tenant " + fname);
                    tenant.setFname(fname);
                    attributes.forEach(tenant::setAttribute);
                    getEntityManager().persist(tenant);
                    return tenant.getId();
                });
    }

    private Map<String, String> readAttributes(long tenantId) {
        return this.execute(
                () -> getEntityManager().find(JpaTenant.class, tenantId).getAttributesMap());
    }

    private Map<String, String> storedAttributes() {
        final Map<String, String> stored = new TreeMap<>();
        jdbc.query(
                "SELECT ATTR_NAME, ATTR_VALUE FROM UP_TENANT_ATTRIBUTES",
                rs -> {
                    stored.put(rs.getString(1), rs.getString(2));
                });
        return stored;
    }

    private String storedFname() {
        return jdbc.queryForObject("SELECT TENANT_FNAME FROM UP_TENANT", String.class);
    }

    private void createPerson(String name, String attribute, String... values) {
        this.execute(
                () -> {
                    final ILocalAccountPerson person = localAccountDao.createPerson(name);
                    person.setAttribute(attribute, values);
                    return localAccountDao.updateAccount(person);
                });
    }

    private List<Object> readPerson(String name, String attribute) {
        return this.execute(() -> localAccountDao.getPerson(name).getAttributeValues(attribute));
    }

    private List<String> search(String term) {
        final LocalAccountQuery query = new LocalAccountQuery();
        query.setAttribute("attr", Collections.singletonList(term));
        final List<String> names = new ArrayList<>();
        for (final ILocalAccountPerson person : localAccountDao.getPeople(query)) {
            names.add(person.getName());
        }
        Collections.sort(names);
        return names;
    }

    private static StylesheetParameterDescriptorImpl parameter(String name, String defaultValue) {
        final StylesheetParameterDescriptorImpl parameter =
                new StylesheetParameterDescriptorImpl(name, Scope.PERSISTENT);
        parameter.setDefaultValue(defaultValue);
        return parameter;
    }

    private static String defaultValue(IStylesheetDescriptor descriptor, String name) {
        return descriptor.getStylesheetParameterDescriptor(name).getDefaultValue();
    }

    private static String role(String attribute) {
        return JpaTenant.class.getName() + "." + attribute;
    }

    private void evictAll() {
        sessionFactory.getCache().evictAllRegions();
    }

    /** The exception, or one of its causes, has a message that contains the text */
    private static void assertFailsWith(String text, Callable<?> action) {
        final RuntimeException thrown = assertThrows(RuntimeException.class, () -> action.call());
        final StringBuilder messages = new StringBuilder();
        for (Throwable t = thrown; t != null; t = t.getCause()) {
            messages.append(t).append('\n');
        }
        assertTrue(messages.toString().contains(text), messages.toString());
    }
}
