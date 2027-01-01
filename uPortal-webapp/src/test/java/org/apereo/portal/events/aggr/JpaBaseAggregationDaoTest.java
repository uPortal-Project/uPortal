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
package org.apereo.portal.events.aggr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.common.base.Function;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Random;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import javax.naming.CompositeName;
import org.apache.commons.lang3.mutable.MutableInt;
import org.apache.commons.lang3.mutable.MutableObject;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.concurrency.FunctionWithoutResult;
import org.apereo.portal.events.aggr.dao.DateDimensionDao;
import org.apereo.portal.events.aggr.dao.TimeDimensionDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupLookupDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupMapping;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.apereo.portal.utils.Tuple;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** */
public abstract class JpaBaseAggregationDaoTest<
                T extends BaseAggregationImpl<K, D>,
                K extends BaseAggregationKey,
                D extends BaseGroupedAggregationDiscriminator>
        extends BaseAggrEventsJpaDaoTest {

    @Autowired protected TimeDimensionDao timeDimensionDao;
    @Autowired protected DateDimensionDao dateDimensionDao;
    @Autowired protected AggregatedGroupLookupDao aggregatedGroupLookupDao;
    @Autowired protected ICompositeGroupService compositeGroupService;
    @Autowired protected AggregationIntervalHelper aggregationIntervalHelper;

    /**
     * @return The private aggregation DAO to use
     */
    protected abstract BaseAggregationPrivateDao<T, K> getAggregationDao();

    /**
     * Populate some data in the aggregation, use the Random source if needed for the population (it
     * will be consistent across test runs)
     */
    protected abstract void updateAggregation(
            AggregationIntervalInfo intervalInfo, T aggregation, Random r);

    /** Create an aggregation key */
    protected abstract K createAggregationKey(
            AggregationIntervalInfo intervalInfo, AggregatedGroupMapping aggregatedGroup);

    /** Create an aggregation key */
    protected abstract K createAggregationKey(
            AggregationInterval interval, AggregatedGroupMapping aggregatedGroup);

    /** Create a list of aggregations for use in the lifecycle test */
    protected abstract Map<K, T> createAggregations(
            AggregationIntervalInfo intervalInfo, AggregatedGroupMapping aggregatedGroup);

    @Test
    public final void testBaseAggregationLifecycle() throws Exception {
        final IEntityGroup entityGroupA = mock(IEntityGroup.class);
        when(entityGroupA.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupA.getName()).thenReturn("Group A");
        when(compositeGroupService.findGroup("local.0")).thenReturn(entityGroupA);

        final IEntityGroup entityGroupB = mock(IEntityGroup.class);
        when(entityGroupB.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupB.getName()).thenReturn("Group B");
        when(compositeGroupService.findGroup("local.1")).thenReturn(entityGroupB);

        final ZonedDateTime instant =
                java.time.Instant.ofEpochMilli(1326734644000L)
                        .atZone(ZoneOffset.UTC); // just a random time

        // Create required date and time dimensions
        populateDateTimeDimensions(instant.minusHours(2), instant.plusHours(2), null);

        // Create aggregations
        final Map<K, T> createdAggrs =
                this.executeInTransaction(
                        new Callable<Map<K, T>>() {
                            @Override
                            public Map<K, T> call() throws Exception {
                                final AggregatedGroupMapping groupA =
                                        aggregatedGroupLookupDao.getGroupMapping("local.0");
                                final AggregatedGroupMapping groupB =
                                        aggregatedGroupLookupDao.getGroupMapping("local.1");

                                final AggregationIntervalInfo fiveMinuteInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.FIVE_MINUTE, instant);
                                final AggregationIntervalInfo hourInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.HOUR, instant);

                                final Map<K, T> fiveMinGroupA =
                                        createAggregations(fiveMinuteInfo, groupA);
                                final Map<K, T> fiveMinGroupB =
                                        createAggregations(fiveMinuteInfo, groupB);
                                final Map<K, T> hourGroupA = createAggregations(hourInfo, groupA);

                                final Map<K, T> aggrs = new HashMap<K, T>(fiveMinGroupA);
                                aggrs.putAll(fiveMinGroupB);
                                aggrs.putAll(hourGroupA);

                                return aggrs;
                            }
                        });

        // Verify aggregations were created
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregationIntervalInfo fiveMinuteInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.FIVE_MINUTE, instant);
                        final AggregationIntervalInfo hourInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.HOUR, instant);

                        final Map<K, T> fiveMinGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                fiveMinuteInfo.getDateDimension(),
                                                fiveMinuteInfo.getTimeDimension(),
                                                fiveMinuteInfo.getAggregationInterval());

                        final Map<K, T> hourGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                hourInfo.getDateDimension(),
                                                hourInfo.getTimeDimension(),
                                                hourInfo.getAggregationInterval());

                        final Map<K, T> foundAggrs = new HashMap<K, T>(fiveMinGroup);
                        foundAggrs.putAll(hourGroup);

                        assertEquals(
                                createdAggrs, foundAggrs, "Aggregations not created as expected");
                    }
                });

        // Update Aggregations
        final Map<K, T> updatedAggrs =
                this.executeInTransaction(
                        new Callable<Map<K, T>>() {
                            @Override
                            public Map<K, T> call() throws Exception {
                                final Random r = new Random(0);

                                final AggregationIntervalInfo fiveMinuteInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.FIVE_MINUTE, instant);
                                final AggregationIntervalInfo hourInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.HOUR, instant);

                                final Map<K, T> fiveMinGroup =
                                        getAggregationDao()
                                                .getAggregationsForInterval(
                                                        fiveMinuteInfo.getDateDimension(),
                                                        fiveMinuteInfo.getTimeDimension(),
                                                        fiveMinuteInfo.getAggregationInterval());

                                final Map<K, T> hourGroup =
                                        getAggregationDao()
                                                .getAggregationsForInterval(
                                                        hourInfo.getDateDimension(),
                                                        hourInfo.getTimeDimension(),
                                                        hourInfo.getAggregationInterval());

                                final Map<K, T> updatedAggrs = new HashMap<K, T>();

                                for (final Entry<K, T> aggrEntry : fiveMinGroup.entrySet()) {
                                    final T aggr = aggrEntry.getValue();
                                    updateAggregation(fiveMinuteInfo, aggr, r);
                                    getAggregationDao().updateAggregation(aggr);
                                    updatedAggrs.put(aggrEntry.getKey(), aggr);
                                }
                                for (final Entry<K, T> aggrEntry : hourGroup.entrySet()) {
                                    final T aggr = aggrEntry.getValue();
                                    updateAggregation(hourInfo, aggr, r);
                                    getAggregationDao().updateAggregation(aggr);
                                    updatedAggrs.put(aggrEntry.getKey(), aggr);
                                }

                                return updatedAggrs;
                            }
                        });

        // Verify aggregations were updated
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregationIntervalInfo fiveMinuteInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.FIVE_MINUTE, instant);
                        final AggregationIntervalInfo hourInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.HOUR, instant);

                        final Map<K, T> fiveMinGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                fiveMinuteInfo.getDateDimension(),
                                                fiveMinuteInfo.getTimeDimension(),
                                                fiveMinuteInfo.getAggregationInterval());

                        final Map<K, T> hourGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                hourInfo.getDateDimension(),
                                                hourInfo.getTimeDimension(),
                                                hourInfo.getAggregationInterval());

                        final Map<K, T> foundAggrs = new HashMap<K, T>(fiveMinGroup);
                        foundAggrs.putAll(hourGroup);

                        assertEquals(
                                updatedAggrs, foundAggrs, "Aggregations not updated as expected");
                    }
                });

        // Complete intervals
        final Map<K, T> completeAggrs =
                this.executeInTransaction(
                        new Callable<Map<K, T>>() {
                            @Override
                            public Map<K, T> call() throws Exception {
                                final AggregationIntervalInfo fiveMinuteInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.FIVE_MINUTE, instant);
                                final AggregationIntervalInfo hourInfo =
                                        aggregationIntervalHelper.getIntervalInfo(
                                                AggregationInterval.HOUR, instant);

                                final Map<K, T> fiveMinGroup =
                                        getAggregationDao()
                                                .getAggregationsForInterval(
                                                        fiveMinuteInfo.getDateDimension(),
                                                        fiveMinuteInfo.getTimeDimension(),
                                                        fiveMinuteInfo.getAggregationInterval());

                                final Map<K, T> hourGroup =
                                        getAggregationDao()
                                                .getAggregationsForInterval(
                                                        hourInfo.getDateDimension(),
                                                        hourInfo.getTimeDimension(),
                                                        hourInfo.getAggregationInterval());

                                final Map<K, T> completeAggrs = new HashMap<K, T>();

                                for (final Entry<K, T> aggrEntry : fiveMinGroup.entrySet()) {
                                    final T aggr = aggrEntry.getValue();
                                    aggr.intervalComplete(5);
                                    getAggregationDao().updateAggregation(aggr);
                                    completeAggrs.put(aggrEntry.getKey(), aggr);
                                }
                                for (final Entry<K, T> aggrEntry : hourGroup.entrySet()) {
                                    final T aggr = aggrEntry.getValue();
                                    aggr.intervalComplete(60);
                                    getAggregationDao().updateAggregation(aggr);
                                    completeAggrs.put(aggrEntry.getKey(), aggr);
                                }

                                return completeAggrs;
                            }
                        });

        // Verify aggregations were completed
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregationIntervalInfo fiveMinuteInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.FIVE_MINUTE, instant);
                        final AggregationIntervalInfo hourInfo =
                                aggregationIntervalHelper.getIntervalInfo(
                                        AggregationInterval.HOUR, instant);

                        final Map<K, T> fiveMinGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                fiveMinuteInfo.getDateDimension(),
                                                fiveMinuteInfo.getTimeDimension(),
                                                fiveMinuteInfo.getAggregationInterval());

                        final Map<K, T> hourGroup =
                                getAggregationDao()
                                        .getAggregationsForInterval(
                                                hourInfo.getDateDimension(),
                                                hourInfo.getTimeDimension(),
                                                hourInfo.getAggregationInterval());

                        final Map<K, T> foundAggrs = new HashMap<K, T>(fiveMinGroup);
                        foundAggrs.putAll(hourGroup);

                        assertEquals(
                                completeAggrs,
                                foundAggrs,
                                "Aggregations not completed as expected");
                    }
                });
    }

    @Test
    public final void testBaseAggregationRangeQuery() throws Exception {
        final IEntityGroup entityGroupA = mock(IEntityGroup.class);
        when(entityGroupA.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupA.getName()).thenReturn("Group A");
        when(compositeGroupService.findGroup("local.0")).thenReturn(entityGroupA);

        final IEntityGroup entityGroupB = mock(IEntityGroup.class);
        when(entityGroupB.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupB.getName()).thenReturn("Group B");
        when(compositeGroupService.findGroup("local.1")).thenReturn(entityGroupB);

        final MutableInt aggrs = new MutableInt();

        // Create 2 days of login aggregates ... every 5 minutes
        final ZonedDateTime start =
                java.time.Instant.ofEpochMilli(1326734644000L)
                        .atZone(ZoneOffset.UTC)
                        .truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        final ZonedDateTime end = start.plusDays(2);
        final AggregationInterval interval = AggregationInterval.FIVE_MINUTE;

        final MutableObject<ZonedDateTime> startObj = new MutableObject<>();
        final MutableObject<ZonedDateTime> endObj = new MutableObject<>();

        this.executeInTransaction(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Random r = new Random(0);

                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        populateDateTimeDimensions(
                                start,
                                end,
                                new FunctionWithoutResult<Tuple<DateDimension, TimeDimension>>() {
                                    @Override
                                    protected void applyWithoutResult(
                                            Tuple<DateDimension, TimeDimension> input) {
                                        final TimeDimension td = input.second;
                                        final DateDimension dd = input.first;
                                        final ZonedDateTime instant =
                                                ZonedDateTime.of(
                                                        dd.getDate(),
                                                        td.getTime(),
                                                        ZoneId.systemDefault());

                                        if (startObj.getValue() == null) {
                                            startObj.setValue(instant);
                                        }
                                        endObj.setValue(instant);

                                        if (instant.equals(interval.determineStart(instant))) {
                                            final AggregationIntervalInfo intervalInfo =
                                                    aggregationIntervalHelper.getIntervalInfo(
                                                            interval, instant);

                                            final T baseAggregationA =
                                                    getAggregationDao()
                                                            .createAggregation(
                                                                    createAggregationKey(
                                                                            intervalInfo, groupA));
                                            final T baseAggregationB =
                                                    getAggregationDao()
                                                            .createAggregation(
                                                                    createAggregationKey(
                                                                            intervalInfo, groupB));

                                            for (int u = 0; u < r.nextInt(50); u++) {
                                                updateAggregation(
                                                        intervalInfo, baseAggregationA, r);
                                                updateAggregation(
                                                        intervalInfo, baseAggregationB, r);
                                            }

                                            baseAggregationA.intervalComplete(5);
                                            baseAggregationB.intervalComplete(5);

                                            getAggregationDao().updateAggregation(baseAggregationA);
                                            getAggregationDao().updateAggregation(baseAggregationB);

                                            aggrs.add(2);
                                        }
                                    }
                                });
                    }
                });

        // Verify all aggrs created
        assertEquals(1152, aggrs.intValue());

        // Find aggrs for one day
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final ZonedDateTime queryStart =
                                start.truncatedTo(java.time.temporal.ChronoUnit.DAYS);
                        final ZonedDateTime queryEnd = queryStart.plusDays(1).minusSeconds(1);

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                queryStart,
                                                queryEnd,
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(158, baseAggregations.size());
                    }
                });

        // Find aggrs for second day
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final ZonedDateTime queryStart =
                                start.truncatedTo(java.time.temporal.ChronoUnit.DAYS).minusDays(1);
                        final ZonedDateTime queryEnd = queryStart.plusDays(2).minusSeconds(1);

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                queryStart,
                                                queryEnd,
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(158, baseAggregations.size());
                    }
                });

        // Find all aggrs
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start,
                                                end.plusDays(1),
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(1152, baseAggregations.size());
                    }
                });

        // Find first days worth
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start,
                                                end,
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(1152, baseAggregations.size());
                    }
                });

        // Find second days worth
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start.plusDays(1),
                                                end.plusDays(1),
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(576, baseAggregations.size());
                    }
                });

        // Find first 12 hours worth
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start,
                                                start.plusHours(12),
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(288, baseAggregations.size());
                    }
                });

        // Find middle 24 hours worth
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start.plusHours(12),
                                                end.plusHours(12),
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(864, baseAggregations.size());
                    }
                });

        // Find middle 24 hours worth for one group
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start.plusHours(12),
                                                end.plusHours(12),
                                                createAggregationKey(interval, groupA));

                        assertEquals(432, baseAggregations.size());
                    }
                });

        // Find last 12 hours worth
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        final List<T> baseAggregations =
                                getAggregationDao()
                                        .getAggregations(
                                                start.plusHours(36),
                                                end.plusDays(1),
                                                createAggregationKey(interval, groupA),
                                                groupB);

                        assertEquals(288, baseAggregations.size());
                    }
                });

        // TODO Query for intervals that are stored
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Set<AggregatedGroupMapping> aggregatedGroupMappings =
                                getAggregationDao().getAggregatedGroupMappings();
                        assertEquals(2, aggregatedGroupMappings.size());

                        final Set<AggregationInterval> aggregationIntervals =
                                getAggregationDao().getAggregationIntervals();
                        assertEquals(1, aggregationIntervals.size());
                    }
                });
    }

    @Test
    public final void testModifyingClosedAggregationRangeQuery() throws Exception {
        final IEntityGroup entityGroupA = mock(IEntityGroup.class);
        when(entityGroupA.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupA.getName()).thenReturn("Group A");
        when(compositeGroupService.findGroup("local.0")).thenReturn(entityGroupA);

        final MutableInt aggrs = new MutableInt();

        // Create 10 minutes of aggregations
        final ZonedDateTime start =
                java.time.Instant.ofEpochMilli(1326734644000L)
                        .atZone(ZoneOffset.UTC)
                        .truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        final ZonedDateTime end = start.plusMinutes(10);
        final AggregationInterval interval = AggregationInterval.FIVE_MINUTE;

        final MutableObject<ZonedDateTime> startObj = new MutableObject<>();
        final MutableObject<ZonedDateTime> endObj = new MutableObject<>();

        this.executeInTransaction(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Random r = new Random(0);

                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");

                        populateDateTimeDimensions(
                                start,
                                end,
                                new FunctionWithoutResult<Tuple<DateDimension, TimeDimension>>() {
                                    @Override
                                    protected void applyWithoutResult(
                                            Tuple<DateDimension, TimeDimension> input) {
                                        final TimeDimension td = input.second;
                                        final DateDimension dd = input.first;
                                        final ZonedDateTime instant =
                                                ZonedDateTime.of(
                                                        dd.getDate(),
                                                        td.getTime(),
                                                        ZoneId.systemDefault());

                                        if (startObj.getValue() == null) {
                                            startObj.setValue(instant);
                                        }
                                        endObj.setValue(instant);

                                        if (instant.equals(interval.determineStart(instant))) {
                                            final AggregationIntervalInfo intervalInfo =
                                                    aggregationIntervalHelper.getIntervalInfo(
                                                            interval, instant);

                                            final T baseAggregationA =
                                                    getAggregationDao()
                                                            .createAggregation(
                                                                    createAggregationKey(
                                                                            intervalInfo, groupA));

                                            for (int u = 0; u < r.nextInt(50); u++) {
                                                updateAggregation(
                                                        intervalInfo, baseAggregationA, r);
                                            }

                                            baseAggregationA.intervalComplete(5);

                                            getAggregationDao().updateAggregation(baseAggregationA);

                                            aggrs.add(1);
                                        }
                                    }
                                });
                    }
                });

        // Verify all aggrs created
        assertEquals(2, aggrs.intValue());

        // Find unclosed 1 aggr
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Random r = new Random(0);

                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");

                        final K key = createAggregationKey(interval, groupA);
                        final List<T> aggregations =
                                getAggregationDao()
                                        .getAggregations(start.minusDays(1), end.plusDays(1), key);

                        assertEquals(2, aggregations.size());

                        for (final T baseAggregationImpl : aggregations) {
                            final ZonedDateTime instant = baseAggregationImpl.getDateTime();
                            final AggregationIntervalInfo intervalInfo =
                                    aggregationIntervalHelper.getIntervalInfo(interval, instant);
                            updateAggregation(intervalInfo, baseAggregationImpl, r);

                            // TODO verify unchanged
                        }
                    }
                });
    }

    @Test
    public final void testUnclosedBaseAggregationRangeQuery() throws Exception {
        final IEntityGroup entityGroupA = mock(IEntityGroup.class);
        when(entityGroupA.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupA.getName()).thenReturn("Group A");
        when(compositeGroupService.findGroup("local.0")).thenReturn(entityGroupA);

        final IEntityGroup entityGroupB = mock(IEntityGroup.class);
        when(entityGroupB.getServiceName()).thenReturn(new CompositeName("local"));
        when(entityGroupB.getName()).thenReturn("Group B");
        when(compositeGroupService.findGroup("local.1")).thenReturn(entityGroupB);

        final MutableInt aggrs = new MutableInt();

        // Create 10 minutes of aggregations
        final ZonedDateTime start =
                java.time.Instant.ofEpochMilli(1326734644000L)
                        .atZone(ZoneOffset.UTC)
                        .truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        final ZonedDateTime end = start.plusMinutes(10);
        final AggregationInterval interval = AggregationInterval.FIVE_MINUTE;

        final MutableObject<ZonedDateTime> startObj = new MutableObject<>();
        final MutableObject<ZonedDateTime> endObj = new MutableObject<>();

        this.executeInTransaction(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Random r = new Random(0);

                        final AggregatedGroupMapping groupA =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");
                        final AggregatedGroupMapping groupB =
                                aggregatedGroupLookupDao.getGroupMapping("local.1");

                        populateDateTimeDimensions(
                                start,
                                end,
                                new FunctionWithoutResult<Tuple<DateDimension, TimeDimension>>() {
                                    @Override
                                    protected void applyWithoutResult(
                                            Tuple<DateDimension, TimeDimension> input) {
                                        final TimeDimension td = input.second;
                                        final DateDimension dd = input.first;
                                        final ZonedDateTime instant =
                                                ZonedDateTime.of(
                                                        dd.getDate(),
                                                        td.getTime(),
                                                        ZoneId.systemDefault());

                                        if (startObj.getValue() == null) {
                                            startObj.setValue(instant);
                                        }
                                        endObj.setValue(instant);

                                        if (instant.equals(interval.determineStart(instant))) {
                                            final AggregationIntervalInfo intervalInfo =
                                                    aggregationIntervalHelper.getIntervalInfo(
                                                            interval, instant);

                                            final T baseAggregationA =
                                                    getAggregationDao()
                                                            .createAggregation(
                                                                    createAggregationKey(
                                                                            intervalInfo, groupA));
                                            final T baseAggregationB =
                                                    getAggregationDao()
                                                            .createAggregation(
                                                                    createAggregationKey(
                                                                            intervalInfo, groupB));

                                            for (int u = 0; u < r.nextInt(50); u++) {
                                                updateAggregation(
                                                        intervalInfo, baseAggregationA, r);
                                                updateAggregation(
                                                        intervalInfo, baseAggregationB, r);
                                            }

                                            if (aggrs.intValue() % 4 == 0) {
                                                baseAggregationA.intervalComplete(5);
                                            }
                                            baseAggregationB.intervalComplete(5);

                                            getAggregationDao().updateAggregation(baseAggregationA);
                                            getAggregationDao().updateAggregation(baseAggregationB);

                                            aggrs.add(2);
                                        }
                                    }
                                });
                    }
                });

        // Verify all aggrs created
        assertEquals(4, aggrs.intValue());

        // Find unclosed 1 aggr
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Collection<T> baseAggregations =
                                getAggregationDao()
                                        .getUnclosedAggregations(
                                                start.minusDays(1), end.plusDays(1), interval);

                        assertEquals(1, baseAggregations.size());

                        for (final T baseAggregationImpl : baseAggregations) {
                            baseAggregationImpl.intervalComplete(5);
                            getAggregationDao().updateAggregation(baseAggregationImpl);
                        }
                    }
                });

        // Find unclosed 0 aggr
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Collection<T> baseAggregations =
                                getAggregationDao()
                                        .getUnclosedAggregations(
                                                start.minusDays(1), end.plusDays(1), interval);

                        assertEquals(0, baseAggregations.size());
                    }
                });
    }

    /** The portal closes one interval at a time, and most of them start and end on the same day */
    @Test
    public final void unclosedAggregationIsFoundByTheBoundsOfItsOwnInterval() throws Exception {
        final ZonedDateTime start =
                ZonedDateTime.of(
                        LocalDate.of(2026, 3, 10), LocalTime.of(10, 0), ZoneId.systemDefault());
        populateDateTimeDimensions(start, start.plusHours(1), null);
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getServiceName()).thenReturn(new CompositeName("local"));
        when(group.getName()).thenReturn("Group A");
        when(compositeGroupService.findGroup("local.0")).thenReturn(group);

        for (final AggregationInterval interval :
                new AggregationInterval[] {AggregationInterval.MINUTE, AggregationInterval.HOUR}) {
            final AggregationIntervalInfo info =
                    this.executeInTransaction(
                            new Callable<AggregationIntervalInfo>() {
                                @Override
                                public AggregationIntervalInfo call() {
                                    final AggregationIntervalInfo info =
                                            aggregationIntervalHelper.getIntervalInfo(
                                                    interval, start.plusMinutes(7));
                                    final AggregatedGroupMapping group =
                                            aggregatedGroupLookupDao.getGroupMapping("local.0");
                                    final T aggregation =
                                            getAggregationDao()
                                                    .createAggregation(
                                                            createAggregationKey(info, group));
                                    updateAggregation(info, aggregation, new Random(0));
                                    getAggregationDao().updateAggregation(aggregation);
                                    return info;
                                }
                            });
            assertEquals(info.getStart().toLocalDate(), info.getEnd().toLocalDate());

            final Duration length = Duration.between(info.getStart(), info.getEnd());
            assertEquals(0, closeFrom(info.getStart().minus(length), info), interval + " before");
            assertEquals(0, closeFrom(info.getEnd(), info), interval + " after");
            assertEquals(1, closeFrom(info.getStart(), info), interval + " itself");
            assertEquals(0, closeFrom(info.getStart(), info), interval + " once closed");
        }
    }

    /** Closes what is unclosed in an interval as long as this one, and returns how many */
    private int closeFrom(final ZonedDateTime from, final AggregationIntervalInfo info) {
        final Duration length = Duration.between(info.getStart(), info.getEnd());
        return this.executeInTransaction(
                new Callable<Integer>() {
                    @Override
                    public Integer call() {
                        final Collection<T> unclosed =
                                getAggregationDao()
                                        .getUnclosedAggregations(
                                                from,
                                                from.plus(length),
                                                info.getAggregationInterval());
                        for (final T aggregation : unclosed) {
                            aggregation.intervalComplete(info.getTotalDuration());
                            getAggregationDao().updateAggregation(aggregation);
                        }
                        return unclosed.size();
                    }
                });
    }

    /** Populate date & time dimensions in an interval range executing a callback for each pair */
    public final <RT> List<RT> populateDateTimeDimensions(
            final ZonedDateTime start,
            final ZonedDateTime end,
            final Function<Tuple<DateDimension, TimeDimension>, RT> newDimensionHandler) {

        return this.executeInTransaction(
                new Callable<List<RT>>() {
                    @Override
                    public List<RT> call() throws Exception {
                        final List<RT> results = new LinkedList<RT>();
                        final SortedMap<LocalTime, TimeDimension> times =
                                new TreeMap<LocalTime, TimeDimension>();
                        final SortedMap<LocalDate, DateDimension> dates =
                                new TreeMap<LocalDate, DateDimension>();

                        ZonedDateTime nextDateTime =
                                start.truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
                        while (nextDateTime.isBefore(end)) {

                            // get/create TimeDimension
                            final LocalTime localTime = nextDateTime.toLocalTime();
                            TimeDimension td = times.get(localTime);
                            if (td == null) {
                                td = timeDimensionDao.createTimeDimension(localTime);
                                times.put(localTime, td);
                            }

                            // get/create DateDimension
                            final LocalDate dateMidnight = nextDateTime.toLocalDate();
                            DateDimension dd = dates.get(dateMidnight);
                            if (dd == null) {
                                dd = dateDimensionDao.createDateDimension(dateMidnight, 0, null);
                                dates.put(dateMidnight, dd);
                            }

                            // Let callback do work
                            if (newDimensionHandler != null) {
                                final RT result =
                                        newDimensionHandler.apply(
                                                new Tuple<DateDimension, TimeDimension>(dd, td));
                                if (result != null) {
                                    results.add(result);
                                }
                            }

                            nextDateTime = nextDateTime.plusMinutes(1);
                        }

                        return results;
                    }
                });
    }
}
