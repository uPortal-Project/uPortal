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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.dao.jpa.PortletLifecycleEntryImpl;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.Session;
import org.hibernate.cache.spi.access.CollectionDataAccess;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.persister.collection.CollectionPersister;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

/**
 * A re-import of a portlet whose lifecycle didn't change must leave its lifecycle rows in place.
 *
 * <p>uPortal-start's cluster test split the nodes, re-imported a portlet on node A, and node B
 * denied the portlet to the administrator. Node B still cached the portlet's list of lifecycle
 * entry ids (the collection region) but not the entries, which an earlier replicated removal had
 * taken out. The import had deleted those rows and inserted new ones, so node B found no lifecycle,
 * and with no lifecycle state no one may subscribe.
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
            // With the old import, Hibernate found no definition at all here: the portlet API
            // then answers 403 with an empty body, as node B did in the cluster test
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
        final CollectionPersister lifecycle =
                sessionFactory
                        .getMetamodel()
                        .collectionPersister(
                                PortletDefinitionImpl.class.getName() + ".lifecycleEntries");
        final CollectionDataAccess access = lifecycle.getCacheAccessStrategy();
        final Object key = access.generateCacheKey(id, lifecycle, sessionFactory, null);
        final Object staleCollection;
        try (Session session = sessionFactory.openSession()) {
            staleCollection = access.get((SharedSessionContractImplementor) session, key);
        }
        assertNotNull("the collection region holds the lifecycle ids", staleCollection);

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

        // Node B's caches: the old collection entry, and no lifecycle entries
        try (Session session = sessionFactory.openSession()) {
            access.putFromLoad(
                    (SharedSessionContractImplementor) session, key, staleCollection, null);
        }
        sessionFactory.getCache().evictEntityData(PortletLifecycleEntryImpl.class);

        assertEquals(PortletLifecycleState.PUBLISHED, stateOnThisNode(id));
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
