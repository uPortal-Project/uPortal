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
import static org.junit.Assert.assertNotEquals;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;
import org.apache.tomcat.jdbc.pool.DataSource;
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
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A request has an open EntityManager from its start to its end, as here, and must not keep a
 * database connection for that long: its portlets and its JDBC code need connections meanwhile.
 */
public class ConnectionHandlingTest {
    private static final String QUERY = "SELECT COUNT(t) FROM PortletTypeImpl t";

    private static GenericXmlApplicationContext context;
    private static EntityManagerFactory factory;
    private static DataSource pool;
    private static JdbcTemplate jdbc;

    private EntityManager entityManager;

    @BeforeClass
    public static void createContext() {
        context = new GenericXmlApplicationContext("classpath:goldenPersistenceTestContext.xml");
        factory = context.getBean("PortalDbEntityManagerFactory", EntityManagerFactory.class);
        pool = context.getBean("PortalDb", DataSource.class);
        jdbc = new JdbcTemplate(pool);
    }

    @AfterClass
    public static void closeContext() {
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
    }

    private static String className(Object innerBean) {
        return ((BeanDefinitionHolder) innerBean).getBeanDefinition().getBeanClassName();
    }
}
