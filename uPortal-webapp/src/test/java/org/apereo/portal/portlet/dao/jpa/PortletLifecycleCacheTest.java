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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.Cache;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * A portlet definition's lifecycle with the portal's second-level cache turned on. The entries are
 * immutable and cached read-only: a change of state adds an entry and removes the scheduled ones it
 * overtakes, and never updates one.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortletPreferencesCacheTestContext.xml")
public class PortletLifecycleCacheTest extends BasePortalJpaDaoTest {
    private static final long HOUR = 3600_000L;

    @Autowired private IPortletTypeDao jpaChannelTypeDao;
    @Autowired private IPortletDefinitionDao jpaPortletDefinitionDao;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @AfterEach
    public void deleteDefinitions() {
        execute(
                () -> {
                    for (final IPortletDefinition definition :
                            jpaPortletDefinitionDao.getPortletDefinitions()) {
                        jpaPortletDefinitionDao.deletePortletDefinition(definition);
                    }
                    for (final IPortletType type : jpaChannelTypeDao.getPortletTypes()) {
                        jpaChannelTypeDao.deletePortletType(type);
                    }
                    return null;
                });
        this.entityManagerFactory
                .unwrap(SessionFactoryImplementor.class)
                .getCache()
                .evictAllRegions();
    }

    @Test
    public void aChangeOfStateReplacesTheScheduledEntries() {
        final IPerson user = mock(IPerson.class);
        when(user.getID()).thenReturn(7);
        final long now = System.currentTimeMillis();

        final IPortletDefinitionId id = createDefinition(user, now);

        final List<PortletLifecycleState> scheduled =
                Arrays.asList(PortletLifecycleState.PUBLISHED, PortletLifecycleState.EXPIRED);
        assertEquals(scheduled, lifecycle(id));
        assertEquals(scheduled, lifecycle(id), "Read again, from the cache");

        // Maintenance from now on, which cancels the expiry scheduled for later
        executeInTransaction(
                () -> {
                    final IPortletDefinition definition =
                            jpaPortletDefinitionDao.getPortletDefinition(id);
                    definition.updateLifecycleState(
                            PortletLifecycleState.MAINTENANCE, user, new Date(now - HOUR));
                    jpaPortletDefinitionDao.savePortletDefinition(definition);
                    return null;
                });

        final List<PortletLifecycleState> changed =
                Arrays.asList(PortletLifecycleState.PUBLISHED, PortletLifecycleState.MAINTENANCE);
        assertEquals(changed, lifecycle(id));
        assertEquals(changed, lifecycle(id), "Read again, from the cache");
    }

    /**
     * The listener that looks for deleted rows reads the entries itself. It must not cost a
     * statement that Hibernate doesn't need.
     */
    @Test
    public void theLifecycleIsReadWithoutAdditionalStatements() {
        final IPerson user = mock(IPerson.class);
        when(user.getID()).thenReturn(7);
        final IPortletDefinitionId id = createDefinition(user, System.currentTimeMillis());
        final Cache cache =
                this.entityManagerFactory.unwrap(SessionFactoryImplementor.class).getCache();
        lifecycle(id);

        assertEquals(0, statements(id), "everything is cached");
        cache.evictEntityData(PortletLifecycleEntryImpl.class);
        assertEquals(2, statements(id), "one for each entry that isn't cached");
        cache.evictCollectionData(PortletDefinitionImpl.class.getName() + ".lifecycleEntries");
        assertEquals(1, statements(id), "one for the collection");
        assertEquals(0, statements(id), "everything is cached again");
    }

    private long statements(IPortletDefinitionId id) {
        final Statistics statistics =
                this.entityManagerFactory.unwrap(SessionFactoryImplementor.class).getStatistics();
        final boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            final long before = statistics.getPrepareStatementCount();
            lifecycle(id);
            return statistics.getPrepareStatementCount() - before;
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }

    /** A definition that is published and expires later. */
    private IPortletDefinitionId createDefinition(IPerson user, long now) {
        return executeInTransaction(
                () -> {
                    final IPortletType type =
                            jpaChannelTypeDao.createPortletType("BaseType", "foobar");
                    final IPortletDefinition created =
                            new PortletDefinitionImpl(
                                    type,
                                    "lifecycle-cache",
                                    "Lifecycle Cache",
                                    "Lifecycle Cache",
                                    "/uPortal",
                                    "lifecycleCache",
                                    true);
                    created.clearLifecycle();
                    created.updateLifecycleState(
                            PortletLifecycleState.PUBLISHED, user, new Date(now - 2 * HOUR));
                    created.updateLifecycleState(
                            PortletLifecycleState.EXPIRED, user, new Date(now + 2 * HOUR));
                    jpaPortletDefinitionDao.savePortletDefinition(created);
                    return created.getPortletDefinitionId();
                });
    }

    /** The states of the definition's lifecycle entries, as a new session loads them. */
    private List<PortletLifecycleState> lifecycle(IPortletDefinitionId id) {
        return executeInTransaction(
                () -> {
                    final List<PortletLifecycleState> states = new ArrayList<>();
                    for (final IPortletLifecycleEntry entry :
                            jpaPortletDefinitionDao.getPortletDefinition(id).getLifecycle()) {
                        states.add(entry.getLifecycleState());
                    }
                    return states;
                });
    }
}
