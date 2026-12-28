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
package org.apereo.portal.io.xml.portlet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityNotFoundException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.hibernate.StaleCollectionReloadIntegrator;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.jpa.OutputPropertyDescriptorImpl;
import org.apereo.portal.layout.dao.jpa.StylesheetDescriptorImpl;
import org.apereo.portal.layout.om.IStylesheetData.Scope;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.Session;
import org.hibernate.cache.spi.access.CollectionDataAccess;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.event.service.spi.EventListenerGroup;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.LoadEventListener;
import org.hibernate.event.spi.PreLoadEventListener;
import org.hibernate.persister.collection.CollectionPersister;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A re-import of a portlet whose lifecycle didn't change must leave its lifecycle rows in place.
 *
 * <p>uPortal-start's cluster test splits the nodes and re-imports a portlet on node A. Node B can
 * then have the portlet's list of lifecycle entry ids in its cache (the collection region) but not
 * the entries, which an earlier replicated removal took out. It reads them from the database by
 * these ids, so the rows have to keep them.
 *
 * <p>This test puts one node's caches in node B's state: it keeps the collection entry from before
 * the re-import, and evicts the entries. The next load must still see the portlet as published.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class PortletLifecycleReimportCacheTest extends BasePortalJpaDaoTest {

    private static final int PUBLISHER_ID = 7;
    private static final String PUBLISHER = "publisher";

    @Autowired private IPortletTypeDao portletTypeDao;
    @Autowired private IPortletDefinitionDao portletDefinitionDao;
    @Autowired private IStylesheetDescriptorDao stylesheetDescriptorDao;

    private final List<Runnable> cleanups = new ArrayList<>();
    private EntityManagerFactory emf;
    private SessionFactoryImplementor sessionFactory;
    private ExternalPortletDefinitionUnmarshaller unmarshaller;
    private Date published;

    @Before
    public void setUp() {
        emf = getEntityManager().getEntityManagerFactory();
        sessionFactory = emf.unwrap(SessionFactoryImplementor.class);
        final IPerson publisher = mock(IPerson.class);
        when(publisher.getID()).thenReturn(PUBLISHER_ID);
        final IUserIdentityStore users = mock(IUserIdentityStore.class);
        when(users.getPerson(PUBLISHER, true)).thenReturn(publisher);
        unmarshaller = new ExternalPortletDefinitionUnmarshaller();
        unmarshaller.setUserIdentityStore(users);
        // Whole seconds, so the date reads back from the database unchanged
        published = new Date((System.currentTimeMillis() / 1000 - 86_400) * 1000);
    }

    @After
    public void evictCache() {
        cleanups.forEach(Runnable::run);
        sessionFactory.getCache().evictAllRegions();
    }

    private long createPublishedDefinition() {
        return execute(
                () -> {
                    final IPortletType type = portletTypeDao.createPortletType("CMS", "/cms.xml");
                    final PortletDefinitionImpl definition =
                            new PortletDefinitionImpl(
                                    type,
                                    "lifecycle-reimport",
                                    "Lifecycle re-import",
                                    "Title",
                                    "/SimpleContentPortlet",
                                    "cms",
                                    false);
                    final IPerson publisher = mock(IPerson.class);
                    when(publisher.getID()).thenReturn(PUBLISHER_ID);
                    definition.updateLifecycleState(
                            PortletLifecycleState.PUBLISHED, publisher, published);
                    portletDefinitionDao.savePortletDefinition(definition);
                    return definition.getPortletDefinitionId().getLongId();
                });
    }

    /** The document's lifecycle, as an export of the portlet writes it. */
    private Lifecycle exportedLifecycle() {
        final Calendar when = Calendar.getInstance();
        when.setTime(published);
        final LifecycleEntry entry = new LifecycleEntry();
        entry.setName(PortletLifecycleState.PUBLISHED.toString());
        entry.setUser(PUBLISHER);
        entry.setValue(when);
        final Lifecycle lifecycle = new Lifecycle();
        lifecycle.getEntries().add(entry);
        return lifecycle;
    }

    private List<Long> lifecycleRowIds(long definitionId) {
        final EntityManager em = emf.createEntityManager();
        try {
            final List<?> ids =
                    em.createNativeQuery(
                                    "select ENTRY_ID from UP_PORTLET_LIFECYCLE"
                                            + " where PORTLET_DEF_ID = ? order by ENTRY_ID")
                            .setParameter(1, definitionId)
                            .getResultList();
            return ids.stream().map(id -> ((Number) id).longValue()).collect(Collectors.toList());
        } finally {
            em.close();
        }
    }

    private PortletLifecycleState stateOnThisNode(long id) {
        final EntityManager em = emf.createEntityManager();
        try {
            final PortletDefinitionImpl definition = em.find(PortletDefinitionImpl.class, id);
            // Loading the definition also loads its lifecycle, by the ids in the cache
            assertNotNull("this node finds the portlet definition", definition);
            return definition.getLifecycleState();
        } finally {
            em.close();
        }
    }

    @Test
    public void aNodeThatCachedTheOldIdsStillSeesThePortletPublished() {
        final long id = createPublishedDefinition();
        sessionFactory.getCache().evictAllRegions();
        assertEquals(PortletLifecycleState.PUBLISHED, stateOnThisNode(id));
        final List<Long> rowsBefore = lifecycleRowIds(id);

        // What node B keeps through the split: the collection entry from before the import
        final Object staleCollection = cachedLifecycle(id);

        // Node A re-imports the portlet with its lifecycle unchanged
        final EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            final PortletDefinitionImpl definition = em.find(PortletDefinitionImpl.class, id);
            definition.setTitle("Changed title");
            unmarshaller.unmarshallLifecycle(exportedLifecycle(), definition);
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        assertEquals("the lifecycle rows were kept", rowsBefore, lifecycleRowIds(id));

        restoreOnThisNode(id, staleCollection);

        assertEquals(PortletLifecycleState.PUBLISHED, stateOnThisNode(id));
    }

    private CollectionPersister lifecyclePersister() {
        return sessionFactory
                .getMappingMetamodel()
                .getCollectionDescriptor(
                        PortletDefinitionImpl.class.getName() + ".lifecycleEntries");
    }

    private Object cachedLifecycle(long definitionId) {
        return cachedCollection(lifecyclePersister(), definitionId);
    }

    private Object cachedCollection(CollectionPersister collection, long ownerId) {
        final CollectionDataAccess access = collection.getCacheAccessStrategy();
        final Object key = access.generateCacheKey(ownerId, collection, sessionFactory, null);
        try (Session session = sessionFactory.openSession()) {
            final Object cached = access.get((SharedSessionContractImplementor) session, key);
            assertNotNull("the collection region holds the ids", cached);
            return cached;
        }
    }

    /** Node B's caches: the old collection entry, and no lifecycle entries */
    private void restoreOnThisNode(long definitionId, Object staleCollection) {
        cacheCollection(lifecyclePersister(), definitionId, staleCollection);
        sessionFactory.getCache().evictEntityData(PortletLifecycleEntryImpl.class);
    }

    private void cacheCollection(CollectionPersister collection, long ownerId, Object entry) {
        final CollectionDataAccess access = collection.getCacheAccessStrategy();
        final Object key = access.generateCacheKey(ownerId, collection, sessionFactory, null);
        // The change on this node left an entry that refuses an older one
        sessionFactory.getCache().evictCollectionData(collection.getRole(), ownerId);
        try (Session session = sessionFactory.openSession()) {
            assertTrue(
                    "the old entry is in the cache",
                    access.putFromLoad(
                            (SharedSessionContractImplementor) session, key, entry, null));
        }
    }

    /** Caches the lifecycle as published, and then changes it without this node noticing. */
    private long createDefinitionWithAStaleLifecycle() {
        final long id = createPublishedDefinition();
        sessionFactory.getCache().evictAllRegions();
        assertEquals(PortletLifecycleState.PUBLISHED, stateOnThisNode(id));
        final Object staleCollection = cachedLifecycle(id);
        final List<Long> rowsBefore = lifecycleRowIds(id);

        final Lifecycle changed = exportedLifecycle();
        changed.getEntries().get(0).setName(PortletLifecycleState.APPROVED.toString());
        final EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            unmarshaller.unmarshallLifecycle(changed, em.find(PortletDefinitionImpl.class, id));
            em.getTransaction().commit();
        } finally {
            em.close();
        }
        assertTrue("the cached row is gone", Collections.disjoint(rowsBefore, lifecycleRowIds(id)));
        restoreOnThisNode(id, staleCollection);
        return id;
    }

    /**
     * A changed lifecycle deletes rows. A node that missed the removal of its collection entry must
     * read the lifecycle again, whichever way it loads the definition, and say so in the log once.
     */
    @Test
    public void aNodeThatCachedTheIdOfADeletedRowReadsTheLifecycleAgain() {
        final long id = createDefinitionWithAStaleLifecycle();
        final List<String> log = startLog();
        assertEquals(PortletLifecycleState.APPROVED, stateOnThisNode(id));
        assertEquals(PortletLifecycleState.APPROVED, stateOnThisNode(id));
        assertEquals(log.toString(), 1, log.size());
        assertTrue(log.get(0), log.get(0).contains(".lifecycleEntries of " + id + " "));
    }

    /** Another request, or a replicated removal, evicts the entry after this one has read it. */
    @Test
    public void anEntryEvictedWhileItIsReadIsReadAgainToo() {
        final long id = createDefinitionWithAStaleLifecycle();
        final AtomicInteger loads = new AtomicInteger();
        // Loading the row comes after reading its id from the cache, and before the failure
        final LoadEventListener evictOnLoad =
                (event, type) -> {
                    if (PortletLifecycleEntryImpl.class
                            .getName()
                            .equals(event.getEntityClassName())) {
                        loads.incrementAndGet();
                        sessionFactory
                                .getCache()
                                .evictCollectionData(lifecyclePersister().getRole(), id);
                    }
                };
        prependListener(EventType.LOAD, evictOnLoad);

        assertEquals(PortletLifecycleState.APPROVED, stateOnThisNode(id));
        assertTrue("evicted during the read", loads.get() > 0);
    }

    /** A row that can't be read from the database either. */
    @Test
    public void aLastingFaultIsLoggedOnceForEachRequest() {
        final long id = createDefinitionWithAStaleLifecycle();
        final AtomicInteger reads = new AtomicInteger();
        final PreLoadEventListener fault =
                event -> {
                    if (event.getEntity() instanceof PortletLifecycleEntryImpl) {
                        reads.incrementAndGet();
                        throw new EntityNotFoundException("from the test");
                    }
                };
        prependListener(EventType.PRE_LOAD, fault);
        final List<String> log = startLog();

        // The first request finds the stale entry, and the second one no entry at all
        for (int request = 1; request <= 2; request++) {
            final EntityManager em = emf.createEntityManager();
            try {
                assertNull(em.find(PortletDefinitionImpl.class, id));
            } finally {
                em.close();
            }
            assertEquals("log lines after request " + request, request, log.size());
        }
        assertEquals("reads from the database", 2, reads.get());
    }

    /** Another node deleted the portlet, and this one still has it in its cache. */
    @Test
    public void aDeletedDefinitionIsNotFound() {
        final long id = createPublishedDefinition();
        sessionFactory.getCache().evictAllRegions();
        assertEquals(PortletLifecycleState.PUBLISHED, stateOnThisNode(id));
        execute(
                () -> {
                    // Plain JDBC, so this node's cache doesn't notice
                    getEntityManager()
                            .unwrap(Session.class)
                            .doWork(
                                    connection -> {
                                        try (Statement statement = connection.createStatement()) {
                                            for (final String table :
                                                    new String[] {
                                                        "UP_PORTLET_LIFECYCLE", "UP_PORTLET_DEF"
                                                    }) {
                                                statement.executeUpdate(
                                                        "delete from "
                                                                + table
                                                                + " where PORTLET_DEF_ID = "
                                                                + id);
                                            }
                                        }
                                    });
                    return null;
                });
        sessionFactory.getCache().evictEntityData(PortletLifecycleEntryImpl.class);

        for (int request = 1; request <= 2; request++) {
            final EntityManager em = emf.createEntityManager();
            try {
                assertNull("request " + request, em.find(PortletDefinitionImpl.class, id));
            } finally {
                em.close();
            }
        }
    }

    /** The reread is only for the lifecycle. Other collections fail as they do in Hibernate. */
    @Test
    public void aStaleCollectionOfAnotherEntityFailsAsBefore() {
        final long id =
                execute(
                        () -> {
                            final IStylesheetDescriptor descriptor =
                                    stylesheetDescriptorDao.createStylesheetDescriptor(
                                            "stale", "classpath:/stale.xsl");
                            descriptor.setOutputPropertyDescriptors(
                                    Arrays.asList(
                                            new OutputPropertyDescriptorImpl("kept", Scope.SESSION),
                                            new OutputPropertyDescriptorImpl(
                                                    "deleted", Scope.SESSION)));
                            stylesheetDescriptorDao.updateStylesheetDescriptor(descriptor);
                            return descriptor.getId();
                        });
        final CollectionPersister properties =
                sessionFactory
                        .getMappingMetamodel()
                        .getCollectionDescriptor(
                                StylesheetDescriptorImpl.class.getName() + ".outputProperties");
        sessionFactory.getCache().evictAllRegions();
        assertNotNull(findDescriptor(id));
        final Object staleCollection = cachedCollection(properties, id);
        execute(
                () -> {
                    final IStylesheetDescriptor descriptor =
                            stylesheetDescriptorDao.getStylesheetDescriptor(id);
                    descriptor.setOutputPropertyDescriptors(
                            Collections.singletonList(
                                    new OutputPropertyDescriptorImpl("kept", Scope.SESSION)));
                    stylesheetDescriptorDao.updateStylesheetDescriptor(descriptor);
                    return null;
                });
        assertNotNull(findDescriptor(id));
        cacheCollection(properties, id, staleCollection);
        sessionFactory.getCache().evictEntityData(OutputPropertyDescriptorImpl.class);
        final List<String> log = startLog();

        assertNull(findDescriptor(id));
        assertNull(findDescriptor(id));
        assertEquals(Collections.emptyList(), log);
        assertNotNull("the entry is still cached", cachedCollection(properties, id));
    }

    private StylesheetDescriptorImpl findDescriptor(long id) {
        final EntityManager em = emf.createEntityManager();
        try {
            return em.find(StylesheetDescriptorImpl.class, id);
        } finally {
            em.close();
        }
    }

    /** The messages that the reload logs until the end of the test. */
    private List<String> startLog() {
        final List<String> messages = new ArrayList<>();
        final AppenderBase<ILoggingEvent> appender =
                new AppenderBase<ILoggingEvent>() {
                    @Override
                    protected void append(ILoggingEvent event) {
                        messages.add(event.getFormattedMessage());
                    }
                };
        final Logger logger =
                (Logger) LoggerFactory.getLogger(StaleCollectionReloadIntegrator.class);
        appender.start();
        logger.addAppender(appender);
        cleanups.add(() -> logger.detachAppender(appender));
        return messages;
    }

    /** Adds the listener in front of Hibernate's own until the end of the test. */
    private <T> void prependListener(EventType<T> type, T listener) {
        final EventListenerGroup<T> group =
                sessionFactory
                        .getServiceRegistry()
                        .getService(EventListenerRegistry.class)
                        .getEventListenerGroup(type);
        final List<T> before = new ArrayList<>();
        group.listeners().forEach(before::add);
        cleanups.add(
                () -> {
                    group.clearListeners();
                    before.forEach(group::appendListener);
                });
        group.prependListener(listener);
    }

    @Test
    public void theDefinitionIsFoundByFunctionalNameToo() {
        createDefinitionWithAStaleLifecycle();
        // One EntityManager for the whole request, as in the portal
        final EntityManager em = emf.createEntityManager();
        TransactionSynchronizationManager.bindResource(emf, new EntityManagerHolder(em));
        try {
            final IPortletDefinition definition =
                    portletDefinitionDao.getPortletDefinitionByFname("lifecycle-reimport");
            assertNotNull("this node finds the portlet definition", definition);
            assertEquals(PortletLifecycleState.APPROVED, definition.getLifecycleState());
        } finally {
            TransactionSynchronizationManager.unbindResource(emf);
            em.close();
        }
    }

    @Test
    public void theDefinitionIsInTheListOfAllDefinitions() {
        createDefinitionWithAStaleLifecycle();
        final List<IPortletDefinition> definitions = portletDefinitionDao.getPortletDefinitions();
        assertEquals(1, definitions.size());
        assertEquals(PortletLifecycleState.APPROVED, definitions.get(0).getLifecycleState());
    }

    /** A changed lifecycle still replaces the entries, as the document says. */
    @Test
    public void aChangedLifecycleIsImported() {
        final long id = createPublishedDefinition();
        final Lifecycle changed = exportedLifecycle();
        changed.getEntries().get(0).setName(PortletLifecycleState.APPROVED.toString());

        final EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            unmarshaller.unmarshallLifecycle(changed, em.find(PortletDefinitionImpl.class, id));
            em.getTransaction().commit();
        } finally {
            em.close();
        }

        sessionFactory.getCache().evictAllRegions();
        final EntityManager check = emf.createEntityManager();
        try {
            final List<IPortletLifecycleEntry> entries =
                    check.find(PortletDefinitionImpl.class, id).getLifecycle();
            assertEquals(1, entries.size());
            assertEquals(PortletLifecycleState.APPROVED, entries.get(0).getLifecycleState());
        } finally {
            check.close();
        }
    }
}
