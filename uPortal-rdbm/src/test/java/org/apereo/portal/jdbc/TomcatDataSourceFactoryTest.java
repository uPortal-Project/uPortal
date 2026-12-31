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
package org.apereo.portal.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolExhaustedException;
import org.hsqldb.server.Server;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.GenericBeanDefinition;
import org.springframework.context.support.GenericApplicationContext;

/** The pool that Spring makes from the properties of the bean. */
public class TomcatDataSourceFactoryTest {

    private final MBeanServer mBeans = MBeanServerFactory.newMBeanServer();
    private GenericApplicationContext context;

    @BeforeEach
    public void setUp() {
        context = new GenericApplicationContext();
    }

    @AfterEach
    public void tearDown() {
        context.close();
    }

    @Test
    public void theBeanIsThePoolWithTheSettingsOfTheFactory() throws Exception {
        final DataSource pool =
                start(TomcatDataSourceFactory.class, Map.of("maxActive", "7", "maxWait", "250"));

        assertEquals("TestDb", pool.getName());
        assertEquals(7, pool.getMaxActive());
        assertEquals(250, pool.getMaxWait());
        assertSame(pool, context.getBean(DataSource.class));
        try (Connection connection = pool.getConnection()) {
            assertTrue(connection.isValid(1));
        }
    }

    @Test
    public void thePoolIsInJmxUntilTheContextCloses() throws Exception {
        start(TomcatDataSourceFactory.class, Map.of("maxActive", "7"));
        final ObjectName name = new ObjectName("uPortal:section=DataSource,name=TestDb");

        assertEquals(7, mBeans.getAttribute(name, "MaxActive"));

        context.close();

        assertFalse(mBeans.isRegistered(name));
    }

    @Test
    public void thePoolClosesWithTheContext() throws Exception {
        final DataSource pool = start(TomcatDataSourceFactory.class, Map.of());

        context.close();

        assertThrows(SQLException.class, pool::getConnection);
    }

    @Test
    public void aPoolOpensOnceItsDatabaseIsThere() throws Exception {
        final int port;
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }
        final DataSource pool =
                start(
                        TomcatDataSourceFactory.class,
                        Map.of("url", "jdbc:hsqldb:hsql://localhost:" + port + "/late"));
        assertThrows(SQLException.class, pool::getConnection);

        final Server database = new Server();
        database.setSilent(true);
        database.setLogWriter(null);
        database.setErrWriter(null);
        database.setPort(port);
        database.setDatabaseName(0, "late");
        database.setDatabasePath(0, "mem:late" + port);
        database.start();
        try (Connection connection = pool.getConnection()) {
            assertTrue(connection.isValid(1));
        } finally {
            database.stop();
        }
    }

    @Test
    public void aSecondPoolWithTheSameNameLeavesTheFirstOneInJmx() throws Exception {
        start(TomcatDataSourceFactory.class, Map.of("maxActive", "7"));
        final ObjectName name = new ObjectName("uPortal:section=DataSource,name=TestDb");
        final GenericApplicationContext first = context;
        try {
            context = new GenericApplicationContext();
            final DataSource second =
                    start(TomcatDataSourceFactory.class, Map.of("maxActive", "8"));
            try (Connection connection = second.getConnection()) {
                assertTrue(connection.isValid(1));
            }

            context.close();

            assertEquals(7, mBeans.getAttribute(name, "MaxActive"));
        } finally {
            first.close();
        }
    }

    @Test
    public void aUsedUpPoolSaysSo() throws Exception {
        final DataSource pool =
                start(TomcatDataSourceFactory.class, Map.of("maxActive", "1", "maxWait", "50"));

        try (Connection connection = pool.getConnection()) {
            assertThrows(PoolExhaustedException.class, pool::getConnection);
        }
    }

    /** The next user of a connection doesn't get the open transaction of the one before. */
    @Test
    public void aReturnedConnectionStartsAgain() throws Exception {
        final DataSource pool =
                start(
                        TomcatDataSourceFactory.class,
                        Map.of("maxActive", "1", "jdbcInterceptors", "ConnectionState"));
        try (Connection connection = pool.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE T (ID INT)");
            connection.setAutoCommit(false);
            statement.execute("INSERT INTO T VALUES (1)");
        }

        try (Connection connection = pool.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM T")) {
            assertTrue(connection.getAutoCommit());
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1));
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void theOldClassNameStillWorks() throws Exception {
        final DataSource pool =
                start(
                        org.jasig.portlet.utils.jdbc.TomcatDataSourceFactory.class,
                        Map.of("maxActive", "7"));

        assertEquals(7, pool.getMaxActive());
    }

    private DataSource start(Class<?> factory, Map<String, String> settings) {
        final GenericBeanDefinition bean = new GenericBeanDefinition();
        bean.setBeanClass(factory);
        bean.getPropertyValues()
                .add("driverClassName", "org.hsqldb.jdbc.JDBCDriver")
                .add("url", "jdbc:hsqldb:mem:" + System.identityHashCode(this))
                .add("username", "sa")
                .add("password", "")
                .add("baseObjectName", "uPortal:section=DataSource,name=")
                .add("mBeanServer", mBeans);
        settings.forEach(bean.getPropertyValues()::add);
        context.registerBeanDefinition("TestDb", bean);
        context.refresh();
        return context.getBean("TestDb", DataSource.class);
    }
}
