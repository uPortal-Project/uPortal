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
package org.apereo.portal.events.aggr.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.concurrent.Callable;
import javax.naming.CompositeName;
import javax.naming.InvalidNameException;
import org.apereo.portal.events.aggr.AggregationInterval;
import org.apereo.portal.events.aggr.UniqueStrings;
import org.apereo.portal.events.aggr.UniqueStringsSegment;
import org.apereo.portal.events.aggr.dao.DateDimensionDao;
import org.apereo.portal.events.aggr.dao.TimeDimensionDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupLookupDao;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * The names of the people who signed in during an interval come from the second-level cache, also
 * after one was added. The aggregation asks for the names of every open interval each time it runs,
 * and a campus has thousands of them.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaAggrEventsCacheTestContext.xml")
public class LoginAggregationCacheTest extends BaseAggrEventsJpaDaoTest {

    private static final LocalDate DATE = LocalDate.of(2026, 10, 1);
    private static final LocalTime TIME = LocalTime.of(10, 0);

    @Autowired private LoginAggregationPrivateDao loginAggregationDao;
    @Autowired private DateDimensionDao dateDimensionDao;
    @Autowired private TimeDimensionDao timeDimensionDao;
    @Autowired private AggregatedGroupLookupDao aggregatedGroupLookupDao;
    @Autowired private ICompositeGroupService compositeGroupService;

    /**
     * Deletes the names as the portal does, or the cache would have the ids of rows that are gone.
     */
    @AfterEach
    public void closeTheInterval() {
        inTransaction(() -> aggregations().forEach(a -> a.intervalComplete(60)));
    }

    @Test
    public void namesAreCachedAgainAfterAChange() {
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getName()).thenReturn("Everyone");
        when(compositeGroupService.findGroup("local.0")).thenReturn(group);
        inTransaction(
                () -> {
                    when(group.getServiceName()).thenReturn(serviceName());
                    loginAggregationDao
                            .createAggregation(
                                    new LoginAggregationKeyImpl(
                                            dateDimensionDao.createDateDimension(DATE, 3, null),
                                            timeDimensionDao.createTimeDimension(TIME),
                                            AggregationInterval.HOUR,
                                            aggregatedGroupLookupDao.getGroupMapping("local.0")))
                            .countUser("amy");
                });
        assertCachedAfterOneRead("after the insert", 1);

        inTransaction(() -> aggregations().forEach(a -> a.countUser("ben")));
        assertCachedAfterOneRead("after the change", 2);
    }

    private void assertCachedAfterOneRead(String when, int people) {
        execute((Callable<Object>) this::aggregations);
        final Statistics statistics =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactory.class)
                        .getStatistics();
        statistics.clear();
        final Collection<LoginAggregationImpl> read =
                execute((Callable<Collection<LoginAggregationImpl>>) this::aggregations);
        assertEquals(1, read.size(), "Aggregations " + when);
        assertEquals(people, read.iterator().next().getUniqueLoginCount(), "People " + when);
        assertEquals(
                0,
                statistics
                        .getCollectionStatistics(
                                UniqueStrings.class.getName() + ".uniqueStringSegments")
                        .getLoadCount(),
                "Reads of the segments " + when);
        assertEquals(
                0,
                statistics
                        .getCollectionStatistics(
                                UniqueStringsSegment.class.getName() + ".uniqueStrings")
                        .getLoadCount(),
                "Reads of the names " + when);
    }

    private Collection<LoginAggregationImpl> aggregations() {
        return loginAggregationDao
                .getAggregationsForInterval(
                        dateDimensionDao.getDateDimensionByDate(DATE),
                        timeDimensionDao.getTimeDimensionByTime(TIME),
                        AggregationInterval.HOUR)
                .values();
    }

    private void inTransaction(Runnable work) {
        executeInTransaction(
                (Callable<Object>)
                        () -> {
                            work.run();
                            return null;
                        });
    }

    private static CompositeName serviceName() {
        try {
            return new CompositeName("local");
        } catch (InvalidNameException e) {
            throw new AssertionError(e);
        }
    }
}
