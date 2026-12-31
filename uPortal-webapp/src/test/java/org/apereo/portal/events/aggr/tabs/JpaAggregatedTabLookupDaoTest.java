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
package org.apereo.portal.events.aggr.tabs;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.jpa.cache.EntityManagerCache;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaAggrEventsTestContext.xml")
public class JpaAggregatedTabLookupDaoTest extends BaseAggrEventsJpaDaoTest {
    @Autowired private AggregatedTabLookupDao aggregatedTabLookupDao;

    @Autowired
    @Qualifier(BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
    private JdbcOperations portalJdbcOperations;

    /** An aggregation run looks up the tabs of all users in one session. */
    @Test
    public void tabsWithTheSameNameInTwoFragmentsStayApart() {
        final Map<Serializable, Object> cached = new HashMap<>();
        final EntityManagerCache cache = mock(EntityManagerCache.class);
        when(cache.get(any(), any())).thenAnswer(call -> cached.get(call.getArgument(1)));
        doAnswer(call -> cached.put(call.getArgument(1), call.getArgument(2)))
                .when(cache)
                .put(any(), any(), any());
        final JpaAggregatedTabLookupDao dao = new JpaAggregatedTabLookupDao();
        dao.setEntityManager(getEntityManager());
        dao.setTransactionOperations(transactionOperations);
        dao.setEntityManagerCache(cache);

        execute(
                () -> {
                    final AggregatedTabMapping first = dao.getTabMapping("fragment1", "Same Name");
                    final AggregatedTabMapping second = dao.getTabMapping("fragment2", "Same Name");

                    assertEquals("fragment1", first.getFragmentName());
                    assertEquals("fragment2", second.getFragmentName());
                    assertNotEquals(first.getId(), second.getId());
                    return null;
                });
    }

    @Test
    public void testLoginAggregationLifecycle() throws Exception {
        when(portalJdbcOperations.queryForList(
                        "SELECT NAME FROM UP_LAYOUT_STRUCT where USER_ID = ? AND LAYOUT_ID = ? AND STRUCT_ID = ?",
                        String.class,
                        1,
                        1,
                        1))
                .thenReturn(Collections.singletonList("TabName"));

        when(portalJdbcOperations.queryForList(
                        "SELECT NAME FROM UP_LAYOUT_STRUCT where USER_ID = ? AND LAYOUT_ID = ? AND STRUCT_ID = ?",
                        String.class,
                        1,
                        1,
                        2))
                .thenReturn(Collections.<String>emptyList());

        when(portalJdbcOperations.queryForList(
                        "SELECT USER_NAME FROM UP_USER WHERE USER_ID=?", String.class, 1))
                .thenReturn(Collections.singletonList("FragmentName"));

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("u1l1s1");

                        assertNotNull(tabMappings);
                        assertEquals("FragmentName", tabMappings.getFragmentName());
                        assertEquals("TabName", tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("u1l1s2");

                        assertNotNull(tabMappings);
                        assertEquals("FragmentName", tabMappings.getFragmentName());
                        assertEquals("u1l1s2", tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId(null);

                        assertNotNull(tabMappings);
                        assertEquals(
                                AggregatedTabMapping.MISSING_TAB_FRAGMENT_NAME,
                                tabMappings.getFragmentName());
                        assertEquals(
                                AggregatedTabMapping.MISSING_TAB_NAME, tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("s1");

                        assertNotNull(tabMappings);
                        assertEquals(
                                AggregatedTabMapping.PERSONAL_TAB_FRAGMENT_NAME,
                                tabMappings.getFragmentName());
                        assertEquals(
                                AggregatedTabMapping.PERSONAL_TAB_NAME, tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("u1l1s1");

                        assertNotNull(tabMappings);
                        assertEquals("FragmentName", tabMappings.getFragmentName());
                        assertEquals("TabName", tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("u1l1s2");

                        assertNotNull(tabMappings);
                        assertEquals("FragmentName", tabMappings.getFragmentName());
                        assertEquals("u1l1s2", tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId(null);

                        assertNotNull(tabMappings);
                        assertEquals(
                                AggregatedTabMapping.MISSING_TAB_FRAGMENT_NAME,
                                tabMappings.getFragmentName());
                        assertEquals(
                                AggregatedTabMapping.MISSING_TAB_NAME, tabMappings.getTabName());
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedTabMapping tabMappings =
                                aggregatedTabLookupDao.getMappedTabForLayoutId("s1");

                        assertNotNull(tabMappings);
                        assertEquals(
                                AggregatedTabMapping.PERSONAL_TAB_FRAGMENT_NAME,
                                tabMappings.getFragmentName());
                        assertEquals(
                                AggregatedTabMapping.PERSONAL_TAB_NAME, tabMappings.getTabName());
                    }
                });
    }
}
