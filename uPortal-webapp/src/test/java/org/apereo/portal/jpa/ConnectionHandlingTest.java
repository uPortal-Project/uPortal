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
package org.apereo.portal.jpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceException;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.portlet.WindowState;
import org.apache.tomcat.jdbc.pool.ConnectionPool;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.JdbcInterceptor;
import org.apache.tomcat.jdbc.pool.PooledConnection;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.profile.dao.IProfileSelectionDao;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletTypeImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.apereo.portal.test.golden.PersistenceUnits;
import org.hibernate.Session;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.springframework.beans.PropertyValues;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.TypedStringValue;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A request has an open EntityManager from its start to its end, as here, and must not keep a
 * database connection for that long: its portlets and its JDBC code need connections meanwhile.
 */
public class ConnectionHandlingTest {
    private static final String QUERY = "SELECT COUNT(t) FROM PortletTypeImpl t";

    private static final String COUNT_TYPES = "SELECT COUNT(*) FROM UP_PORTLET_TYPE";

    private static GenericXmlApplicationContext context;
    private static EntityManagerFactory factory;
    private static DataSource pool;
    private static JdbcTemplate jdbc;

    private EntityManager entityManager;

    @BeforeClass
    public static void createContext() {
        context = new GenericXmlApplicationContext("classpath:goldenDaoTestContext.xml");
        factory = context.getBean("PortalDbEntityManagerFactory", EntityManagerFactory.class);
        pool = context.getBean("PortalDb", DataSource.class);
        jdbc = new JdbcTemplate(pool);
        // A new handler chain for each connection, so none may be left from the start
        pool.setJdbcInterceptors(FailingCalls.class.getName());
        pool.purge();

        PersistenceUnits.deleteAll(factory);
        final IPortletType type =
                context.getBean(IPortletTypeDao.class).createPortletType("Portlet", "/type.xml");
        final IPortletDefinitionDao definitions = context.getBean(IPortletDefinitionDao.class);
        for (final String fname : new String[] {"weather", "calendar"}) {
            definitions.savePortletDefinition(
                    new PortletDefinitionImpl(
                            type, fname, fname, fname, "/" + fname, fname + "-portlet", false));
        }
    }

    @AfterClass
    public static void closeContext() {
        PersistenceUnits.deleteAll(factory);
        context.close();
    }

    @Before
    public void openEntityManager() {
        entityManager = factory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                factory, new EntityManagerHolder(entityManager));
    }

    @After
    public void closeEntityManager() {
        TransactionSynchronizationManager.unbindResource(factory);
        entityManager.close();
        assertEquals(0, pool.getActive());
    }

    private static TransactionTemplate transaction(int isolation) {
        final TransactionTemplate template =
                new TransactionTemplate(
                        context.getBean("transactionManager", PlatformTransactionManager.class));
        template.setIsolationLevel(isolation);
        return template;
    }

    private static int isolationOfJdbc() {
        final Integer isolation =
                jdbc.execute((ConnectionCallback<Integer>) Connection::getTransactionIsolation);
        return isolation;
    }

    @Test
    public void aReadGivesItsConnectionBack() {
        entityManager.createQuery(QUERY, Long.class).getSingleResult();
        assertEquals("Connections of the open EntityManager", 0, pool.getActive());
    }

    /**
     * Hibernate gives the connection back after a find or a query by itself, but not after these.
     * This context has no second-level cache, so each of them reads the database.
     */
    @Test
    public void aLoadByNaturalIdGivesItsConnectionBack() {
        final IPortletDefinitionDao definitions = context.getBean(IPortletDefinitionDao.class);
        assertNotNull(definitions.getPortletDefinitionByFname("weather"));
        assertEquals("After a load", 0, pool.getActive());
        assertNull(definitions.getPortletDefinitionByFname("nobody"));
        assertEquals("After a load of nothing", 0, pool.getActive());

        assertNotNull(context.getBean(IPortletTypeDao.class).getPortletType("Portlet"));
        assertEquals("After a portlet type", 0, pool.getActive());
        assertNull(
                context.getBean(IStylesheetDescriptorDao.class)
                        .getStylesheetDescriptorByName("nobody"));
        assertEquals("After a stylesheet", 0, pool.getActive());
        assertNull(context.getBean(IPermissionOwnerDao.class).getPermissionOwner("nobody"));
        assertEquals("After a permission owner", 0, pool.getActive());
        assertNull(
                context.getBean(IProfileSelectionDao.class).readProfileSelectionForUser("nobody"));
        assertEquals("After a profile", 0, pool.getActive());
    }

    /**
     * If a portlet definition is found, its collections are read next, and that gives the
     * connection back. So the case to check is that none is left.
     */
    @Test
    public void aLoadOfManyIdsGivesItsConnectionBack() {
        assertEquals(
                2, context.getBean(IPortletDefinitionDao.class).getPortletDefinitions().size());
        assertEquals("After the definitions", 0, pool.getActive());

        // Hibernate 7.4 does it by itself, so the DAO doesn't
        assertEquals(
                Arrays.asList(null, null),
                entityManager
                        .unwrap(Session.class)
                        .findMultiple(PortletDefinitionImpl.class, List.of(-1L, -2L)));
        assertEquals("After definitions that are gone", 0, pool.getActive());
    }

    /** Each row has an association that the query doesn't fetch. */
    @Test
    public void queriesOfADaoReadAllTheirRows() {
        final IStylesheetDescriptorDao descriptors =
                context.getBean(IStylesheetDescriptorDao.class);
        final IStylesheetUserPreferencesDao preferences =
                context.getBean(IStylesheetUserPreferencesDao.class);
        final IPortletEntityDao entities = context.getBean(IPortletEntityDao.class);
        final IStylesheetDescriptor[] sheets = {
            descriptors.createStylesheetDescriptor("One", "classpath:/one.xsl"),
            descriptors.createStylesheetDescriptor("Two", "classpath:/two.xsl")
        };
        for (final IStylesheetDescriptor sheet : sheets) {
            preferences.createStylesheetUserPreferences(sheet, 7, 1);
        }
        for (final IPortletDefinition definition :
                context.getBean(IPortletDefinitionDao.class).getPortletDefinitions()) {
            final IPortletEntity entity =
                    entities.createPortletEntity(
                            definition.getPortletDefinitionId(), "n" + definition.getFName(), 7);
            entity.setWindowState(sheets[0], WindowState.MAXIMIZED);
            entity.setWindowState(sheets[1], WindowState.MINIMIZED);
            entities.updatePortletEntity(entity);
        }

        entityManager.clear();
        assertEquals(2, preferences.getStylesheetUserPreferences().size());
        assertEquals("After the preferences", 0, pool.getActive());

        entityManager.clear();
        final Set<String> fnames = new TreeSet<>();
        for (final IPortletEntity entity : entities.getPortletEntitiesForUser(7)) {
            fnames.add(entity.getPortletDefinition().getFName());
            assertEquals(2, entity.getWindowStates().size());
        }
        assertEquals(Set.of("calendar", "weather"), fnames);
        assertEquals("After the portlet entities", 0, pool.getActive());
    }

    /** The last row is read after the loads, and the connection is given back after the query. */
    @Test
    public void aLoadWhileAQueryReadsItsRowsKeepsTheConnection() {
        final List<Integer> types =
                entityManager
                        .createQuery("SELECT t.internalId FROM PortletTypeImpl t", Integer.class)
                        .getResultList();
        final IPortletType proxy = entityManager.getReference(PortletTypeImpl.class, types.get(0));
        final IPortletDefinitionDao definitions = context.getBean(IPortletDefinitionDao.class);
        int rows = 0;
        try (Stream<String> names =
                entityManager
                        .createQuery("SELECT d.fname FROM PortletDefinitionImpl d", String.class)
                        .getResultStream()) {
            for (final String name : (Iterable<String>) names::iterator) {
                assertFalse(name.isEmpty());
                // A proxy, a find by natural id, a query with its collections
                assertEquals("Portlet", proxy.getName());
                assertNotNull(definitions.getPortletDefinitionByFname("weather"));
                assertEquals(2, definitions.getPortletDefinitions().size());
                assertEquals("While the rows are read", 1, pool.getActive());
                rows++;
            }
        }
        assertEquals(2, rows);
        entityManager.createQuery(QUERY, Long.class).getSingleResult();
        assertEquals("After the next query", 0, pool.getActive());
    }

    /** Neither of these loads may give the connection of a transaction back. */
    @Test
    public void theseLoadsKeepTheConnectionOfATransaction() {
        final IPortletDefinitionDao definitions = context.getBean(IPortletDefinitionDao.class);
        transaction(TransactionDefinition.ISOLATION_SERIALIZABLE)
                .executeWithoutResult(
                        status -> {
                            definitions.getPortletDefinitionByFname("weather");
                            definitions.getPortletDefinitions();
                            assertEquals(1, pool.getActive());
                            assertEquals(Connection.TRANSACTION_SERIALIZABLE, isolationOfJdbc());
                        });
    }

    /** JPA and JDBC share the connection of a transaction, and see each other's changes. */
    @Test
    public void aTransactionKeepsItsConnection() {
        final TransactionTemplate template = transaction(TransactionDefinition.ISOLATION_DEFAULT);
        template.executeWithoutResult(
                status -> {
                    final long before =
                            entityManager.createQuery(QUERY, Long.class).getSingleResult();
                    assertEquals(1, pool.getActive());
                    jdbc.update(
                            "INSERT INTO UP_PORTLET_TYPE (TYPE_ID, ENTITY_VERSION, TYPE_NAME,"
                                    + " TYPE_DEF_URI) VALUES (987654, 0, 'x', 'x')");
                    assertEquals(
                            Long.valueOf(before + 1),
                            entityManager.createQuery(QUERY, Long.class).getSingleResult());
                    assertEquals(1, pool.getActive());
                    status.setRollbackOnly();
                });
        assertEquals(0, pool.getActive());
        assertEquals(
                Integer.valueOf(0),
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM UP_PORTLET_TYPE WHERE TYPE_ID=987654",
                        Integer.class));
    }

    /** Spring's own dialect refuses an isolation level when connections aren't held. */
    @Test
    public void aTransactionHasTheIsolationLevelItAsksFor() {
        final int usual = isolationOfJdbc();
        assertNotEquals(Connection.TRANSACTION_SERIALIZABLE, usual);
        for (final boolean rollback : new boolean[] {false, true}) {
            transaction(TransactionDefinition.ISOLATION_SERIALIZABLE)
                    .executeWithoutResult(
                            status -> {
                                assertEquals(
                                        Connection.TRANSACTION_SERIALIZABLE, isolationOfJdbc());
                                assertEquals(1, pool.getActive());
                                if (rollback) {
                                    status.setRollbackOnly();
                                }
                            });
            assertEquals("The next one to get the connection", usual, isolationOfJdbc());
        }
    }

    /** What the driver says of a connection that is set to read-only, which some ignore. */
    @Test
    public void aReadOnlyTransactionMarksItsConnection() throws SQLException {
        final boolean marked;
        try (Connection connection = pool.getConnection()) {
            connection.setReadOnly(true);
            marked = connection.isReadOnly();
            connection.setReadOnly(false);
        }
        for (final int isolation :
                new int[] {
                    TransactionDefinition.ISOLATION_DEFAULT,
                    TransactionDefinition.ISOLATION_READ_COMMITTED
                }) {
            final TransactionTemplate template = transaction(isolation);
            template.setReadOnly(true);
            template.executeWithoutResult(status -> assertEquals(marked, isReadOnlyJdbc()));
            assertFalse("The next one to get the connection", isReadOnlyJdbc());
        }
    }

    private static boolean isReadOnlyJdbc() {
        final Boolean readOnly = jdbc.execute((ConnectionCallback<Boolean>) Connection::isReadOnly);
        return readOnly;
    }

    /** Spring tells Hibernate not to track the changes of entities, in a session of its own. */
    @Test
    public void aReadOnlyTransactionWithALevelHasAReadOnlySession() {
        for (final int isolation :
                new int[] {
                    TransactionDefinition.ISOLATION_DEFAULT,
                    TransactionDefinition.ISOLATION_SERIALIZABLE
                }) {
            final TransactionTemplate outer = transaction(TransactionDefinition.ISOLATION_DEFAULT);
            final TransactionTemplate own = transaction(isolation);
            own.setReadOnly(true);
            own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            outer.executeWithoutResult(
                    status ->
                            own.executeWithoutResult(
                                    inner ->
                                            assertTrue(
                                                    "Isolation " + isolation,
                                                    boundEntityManager()
                                                            .unwrap(Session.class)
                                                            .isDefaultReadOnly())));
        }
    }

    private static EntityManager boundEntityManager() {
        return ((EntityManagerHolder) TransactionSynchronizationManager.getResource(factory))
                .getEntityManager();
    }

    /** As the counter does. The two transactions have a connection each. */
    @Test
    public void aTransactionWithinAnotherHasItsOwnLevel() {
        final int usual = isolationOfJdbc();
        final TransactionTemplate inner = transaction(TransactionDefinition.ISOLATION_SERIALIZABLE);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction(TransactionDefinition.ISOLATION_DEFAULT)
                .executeWithoutResult(
                        status -> {
                            jdbc.queryForObject(COUNT_TYPES, Integer.class);
                            inner.executeWithoutResult(
                                    innerStatus -> {
                                        assertEquals(
                                                Connection.TRANSACTION_SERIALIZABLE,
                                                isolationOfJdbc());
                                        assertEquals(2, pool.getActive());
                                    });
                            assertEquals(1, pool.getActive());
                            assertEquals(usual, isolationOfJdbc());
                        });
        assertEquals(0, pool.getActive());
        assertEquals(usual, isolationOfJdbc());
    }

    @Test
    public void aFailedCommitLeavesNothingBehind() throws SQLException {
        final int usual = isolationOfJdbc();
        final Integer before = jdbc.queryForObject(COUNT_TYPES, Integer.class);
        final TransactionTemplate template =
                transaction(TransactionDefinition.ISOLATION_SERIALIZABLE);
        FailingCalls.failing = "commit";
        try {
            template.executeWithoutResult(
                    status ->
                            jdbc.update(
                                    "INSERT INTO UP_PORTLET_TYPE (TYPE_ID, ENTITY_VERSION,"
                                            + " TYPE_NAME, TYPE_DEF_URI)"
                                            + " VALUES (987655, 0, 'y', 'y')"));
            fail("The commit had to fail");
        } catch (TransactionException | DataAccessException e) {
            // As it should
        } finally {
            FailingCalls.failing = null;
        }
        assertEquals("Connections of the open EntityManager", 0, pool.getActive());
        try (Connection connection = pool.getConnection()) {
            assertTrue("Auto-commit", connection.getAutoCommit());
            assertEquals(usual, connection.getTransactionIsolation());
        }
        assertEquals(before, jdbc.queryForObject(COUNT_TYPES, Integer.class));
    }

    /** Makes the commit fail, or the start of a transaction, while it is told to. */
    public static class FailingCalls extends JdbcInterceptor {
        static volatile String failing;

        @Override
        public void reset(ConnectionPool parent, PooledConnection connection) {}

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            final boolean ends = "setAutoCommit".equals(method.getName()) && (Boolean) args[0];
            if (method.getName().equals(failing) && !ends) {
                throw new SQLException("This call fails");
            }
            return super.invoke(proxy, method, args);
        }
    }

    private Iterator<String> readOneOfTwo(EntityManager reader) {
        final Iterator<String> names =
                reader.createQuery("SELECT d.fname FROM PortletDefinitionImpl d", String.class)
                        .getResultStream()
                        .iterator();
        names.next();
        assertEquals("While the rows are read", 1, pool.getActive());
        return names;
    }

    @Test
    public void aStreamLeftOpenEndsWithItsSession() {
        final EntityManager reader = factory.createEntityManager();
        readOneOfTwo(reader);
        reader.close();
        assertEquals(0, pool.getActive());
    }

    /**
     * The end of a transaction gives the connection back, and with it the results of a query from
     * before the transaction. If this fails after an update, Hibernate keeps them.
     */
    @Test
    public void aTransactionEndsAQueryFromBeforeIt() {
        final Iterator<String> names = readOneOfTwo(entityManager);
        transaction(TransactionDefinition.ISOLATION_DEFAULT)
                .executeWithoutResult(status -> assertEquals(1, pool.getActive()));
        assertEquals(0, pool.getActive());
        // The driver of MariaDB has all rows in memory, and still returns them
        if (DatabaseVendor.of(pool) != DatabaseVendor.MARIADB) {
            assertThrows(PersistenceException.class, names::next);
        }
    }

    @Test
    public void aTransactionThatCannotStartLeavesNothingBehindDuringAQuery() {
        // So that the last line gets the connection of the transaction, and no other idle one
        pool.purge();
        final int usual = isolationOfJdbc();
        readOneOfTwo(entityManager);
        FailingCalls.failing = "setAutoCommit";
        try {
            assertThrows(
                    TransactionException.class,
                    () ->
                            transaction(TransactionDefinition.ISOLATION_SERIALIZABLE)
                                    .executeWithoutResult(status -> fail("It had to fail")));
        } finally {
            FailingCalls.failing = null;
        }
        assertEquals(0, pool.getActive());
        assertEquals(usual, isolationOfJdbc());
    }

    /** The database is still read through the session's connection then. */
    @Test
    public void aReadAfterTheCommitGivesItsConnectionBack() {
        final List<Integer> read = new ArrayList<>();
        transaction(TransactionDefinition.ISOLATION_DEFAULT)
                .executeWithoutResult(
                        status ->
                                TransactionSynchronizationManager.registerSynchronization(
                                        new TransactionSynchronization() {
                                            @Override
                                            public void afterCommit() {
                                                read.add(
                                                        jdbc.queryForObject(
                                                                COUNT_TYPES, Integer.class));
                                            }
                                        }));
        assertEquals(1, read.size());
        assertEquals(0, pool.getActive());
    }

    /** This context has the portal's settings as a copy. */
    @Test
    public void thePortalHasTheSettingsOfThisTest() {
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beans)
                .loadBeanDefinitions("classpath:/properties/contexts/persistenceContext.xml");

        final PropertyValues portal =
                beans.getBeanDefinition("PortalDbEntityManagerFactory").getPropertyValues();
        assertEquals(
                ReleasingHibernateJpaDialect.class.getName(),
                className(portal.getPropertyValue("jpaDialect").getValue()));
        final Map<String, Object> properties = new HashMap<>();
        ((Map<?, ?>) portal.getPropertyValue("jpaPropertyMap").getValue())
                .forEach(
                        (key, value) -> properties.put(((TypedStringValue) key).getValue(), value));
        assertEquals(
                new TypedStringValue("DELAYED_ACQUISITION_AND_RELEASE_AFTER_TRANSACTION"),
                properties.get("hibernate.connection.handling_mode"));
        assertEquals(
                IsolationRestoringDataSource.class.getName(),
                className(properties.get("jakarta.persistence.nonJtaDataSource")));
        assertEquals(
                ReadingTransactionCoordinatorBuilder.class.getName(),
                className(properties.get("hibernate.transaction.coordinator_class")));
    }

    private static String className(Object innerBean) {
        return ((BeanDefinitionHolder) innerBean).getBeanDefinition().getBeanClassName();
    }
}
