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
package org.apereo.portal.portlet.dao.jpa;

import static org.hamcrest.CoreMatchers.anyOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PreLoadEvent;
import org.hibernate.event.spi.PreLoadEventListener;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Reading all portlet definitions while one of them is deleted gives the others. The delete can
 * commit after the reader has the list of definitions and before it has read each of them, or on
 * another server, which leaves this server's cached list as it was.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalQueryCacheTestContext.xml")
public class PortletDefinitionDeleteRaceTest extends BasePortalJpaDaoTest {

    private static final long WAIT_SECONDS = 30;
    private static final int BATCH_SIZE = JpaPortletDefinitionDao.DEFINITIONS_PER_STATEMENT;

    /** Holds one chosen thread at its first pre-load, until released. */
    private static final class HoldBeforeCachePut implements PreLoadEventListener {
        private static final long serialVersionUID = 1L;

        private final AtomicReference<Thread> holdThread = new AtomicReference<>();
        private volatile CountDownLatch read = new CountDownLatch(1);
        private volatile CountDownLatch release = new CountDownLatch(1);

        void holdNextLoadOf(Thread thread) {
            read = new CountDownLatch(1);
            release = new CountDownLatch(1);
            holdThread.set(thread);
        }

        @Override
        public void onPreLoad(PreLoadEvent event) {
            if (holdThread.compareAndSet(Thread.currentThread(), null)) {
                read.countDown();
                try {
                    release.await(WAIT_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static final HoldBeforeCachePut HOLD = new HoldBeforeCachePut();

    @Autowired private IPortletTypeDao portletTypeDao;
    @Autowired private IPortletDefinitionDao portletDefinitionDao;

    private EntityManagerFactory emf;
    private SessionFactoryImplementor sessionFactory;

    @BeforeEach
    public void registerHold() {
        emf = getEntityManager().getEntityManagerFactory();
        sessionFactory = emf.unwrap(SessionFactoryImplementor.class);
        final EventListenerRegistry registry =
                sessionFactory.getServiceRegistry().getService(EventListenerRegistry.class);
        boolean registered = false;
        for (PreLoadEventListener listener :
                registry.getEventListenerGroup(EventType.PRE_LOAD).listeners()) {
            registered |= listener == HOLD;
        }
        if (!registered) {
            registry.appendListeners(EventType.PRE_LOAD, HOLD);
        }
    }

    /**
     * Runs before the base class deletes every entity: a stale cached definition would fail that
     * delete with an optimistic-lock error and leave rows for the next test class.
     */
    @AfterEach
    public void evictCache() {
        sessionFactory.getCache().evictAllRegions();
    }

    private long createDefinition(String fname) {
        return execute(
                () -> {
                    IPortletType type = portletTypeDao.getPortletType("CMS");
                    if (type == null) {
                        type = portletTypeDao.createPortletType("CMS", "/cms.xml");
                    }
                    final PortletDefinitionImpl definition =
                            new PortletDefinitionImpl(
                                    type, fname, fname, fname, "/cms", "cms", false);
                    portletDefinitionDao.savePortletDefinition(definition);
                    return definition.getPortletDefinitionId().getLongId();
                });
    }

    private void delete(long id) {
        final EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            em.remove(em.find(PortletDefinitionImpl.class, id));
            em.getTransaction().commit();
        } finally {
            em.close();
        }
    }

    private String list() {
        return portletDefinitionDao.getPortletDefinitions().stream()
                .map(IPortletDefinition::getFName)
                .sorted()
                .collect(Collectors.joining(","));
    }

    @Test
    public void listsTheOthersWhenOneIsDeletedDuringTheRead() throws Exception {
        // The definitions are read in batches, and the last one has to come after the delete. Its
        // name is the last one too, because SQL Server reads them by name
        createDefinition("first");
        for (int i = 0; i < BATCH_SIZE; i++) {
            createDefinition("other" + i);
        }
        final long last = createDefinition("the-last");
        sessionFactory.getCache().evictAllRegions();

        final AtomicReference<Object> result = new AtomicReference<>();
        final Thread reader =
                new Thread(
                        () -> {
                            try {
                                result.set(list());
                            } catch (RuntimeException e) {
                                result.set(e);
                            }
                        },
                        "delete-race-reader");
        HOLD.holdNextLoadOf(reader);
        reader.start();
        assertTrue(HOLD.read.await(WAIT_SECONDS, TimeUnit.SECONDS), "the reader has begun");
        delete(last);
        HOLD.release.countDown();
        reader.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        final String others =
                "first,"
                        + IntStream.range(0, BATCH_SIZE)
                                .mapToObj(i -> "other" + i)
                                .sorted()
                                .collect(Collectors.joining(","));
        // Where the database takes an array, Hibernate 6 reads all definitions with one statement.
        // The last one was then read before the delete. Elsewhere it is in a later statement.
        assertThat(String.valueOf(result.get()), anyOf(is(others), is(others + ",the-last")));
    }

    @Test
    public void listsTheOthersWhenOneWasDeletedOnAnotherServer() {
        createDefinition("first");
        final long second = createDefinition("second");
        assertEquals("first,second", list());

        // The other server's delete changes the database, and then this server's entity cache
        execute(
                () -> {
                    final EntityManager em = getEntityManager();
                    for (final String sql :
                            new String[] {
                                "delete from UP_PORTLET_LIFECYCLE where PORTLET_DEF_ID = ",
                                "delete from UP_PORTLET_DEF where PORTLET_DEF_ID = "
                            }) {
                        em.unwrap(org.hibernate.Session.class)
                                .doWork(
                                        connection -> {
                                            try (Statement statement =
                                                    connection.createStatement()) {
                                                statement.executeUpdate(sql + second);
                                            }
                                        });
                    }
                    return null;
                });
        sessionFactory.getCache().evictEntityData();

        assertEquals("first", list());
    }

    @Test
    public void readsSeveralDefinitionsWithAStatement() {
        final int count = 40;
        for (int i = 0; i < count; i++) {
            createDefinition("portlet" + i);
        }
        sessionFactory.getCache().evictAllRegions();
        final Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        assertEquals(count, portletDefinitionDao.getPortletDefinitions().size());
        final long cold = statistics.getPrepareStatementCount();
        assertTrue(cold < count / 2, cold + " statements");

        statistics.clear();
        assertEquals(count, portletDefinitionDao.getPortletDefinitions().size());
        assertEquals(0, statistics.getPrepareStatementCount());
    }

    /** A second object for the same row breaks the next flush of the request. */
    @Test
    public void givesTheDefinitionThatTheRequestHasAlready() {
        final String first = Long.toString(createDefinition("first"));
        createDefinition("second");
        list();

        execute(
                () -> {
                    final IPortletDefinition known =
                            portletDefinitionDao.getPortletDefinition(first);
                    final List<IPortletDefinition> all =
                            portletDefinitionDao.getPortletDefinitions();
                    assertEquals(2, all.size());
                    assertTrue(all.stream().anyMatch(definition -> definition == known));
                    assertSame(all.get(0), portletDefinitionDao.getPortletDefinitions().get(0));
                    return null;
                });
    }
}
