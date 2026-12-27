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
package org.apereo.portal.events.aggr.dao.jpa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.naming.CompositeName;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.events.aggr.AcademicTermDetail;
import org.apereo.portal.events.aggr.AggregatedGroupConfig;
import org.apereo.portal.events.aggr.AggregatedIntervalConfig;
import org.apereo.portal.events.aggr.AggregationInterval;
import org.apereo.portal.events.aggr.EventDateTimeUtils;
import org.apereo.portal.events.aggr.IPortalEventAggregator;
import org.apereo.portal.events.aggr.QuarterDetail;
import org.apereo.portal.events.aggr.concuser.ConcurrentUserAggregator;
import org.apereo.portal.events.aggr.dao.IEventAggregationManagementDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupLookupDao;
import org.apereo.portal.events.aggr.groups.AggregatedGroupMapping;
import org.apereo.portal.events.aggr.login.LoginPortalEventAggregator;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.transaction.UnexpectedRollbackException;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaAggrEventsTestContext.xml")
public class JpaEventAggregationManagementDaoTest extends BaseAggrEventsJpaDaoTest {

    @Autowired private IEventAggregationManagementDao eventAggregationManagementDao;
    @Autowired private AggregatedGroupLookupDao aggregatedGroupLookupDao;
    @Autowired private ICompositeGroupService compositeGroupService;

    @Test
    public void testAggregatedGroupConfig() throws Exception {
        final IEntityGroup everyoneGroup = mock(IEntityGroup.class);
        when(everyoneGroup.getServiceName()).thenReturn(new CompositeName("local"));
        when(everyoneGroup.getName()).thenReturn("Everyone");
        when(compositeGroupService.findGroup("local.0")).thenReturn(everyoneGroup);

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupConfig defaultAggregatedGroupConfig =
                                eventAggregationManagementDao.getDefaultAggregatedGroupConfig();
                        assertNotNull(defaultAggregatedGroupConfig);
                        assertEquals(0, defaultAggregatedGroupConfig.getExcluded().size());
                        assertEquals(0, defaultAggregatedGroupConfig.getIncluded().size());

                        AggregatedGroupConfig loginAggregatedGroupConfig =
                                eventAggregationManagementDao.getAggregatedGroupConfig(
                                        LoginPortalEventAggregator.class);
                        assertNull(loginAggregatedGroupConfig);
                        loginAggregatedGroupConfig =
                                eventAggregationManagementDao.createAggregatedGroupConfig(
                                        LoginPortalEventAggregator.class);
                        assertNotNull(loginAggregatedGroupConfig);
                        assertEquals(0, loginAggregatedGroupConfig.getExcluded().size());
                        assertEquals(0, loginAggregatedGroupConfig.getIncluded().size());

                        final AggregatedGroupMapping group =
                                aggregatedGroupLookupDao.getGroupMapping("local.0");

                        defaultAggregatedGroupConfig.getIncluded().add(group);
                        loginAggregatedGroupConfig.getExcluded().add(group);

                        eventAggregationManagementDao.updateAggregatedGroupConfig(
                                defaultAggregatedGroupConfig);
                        eventAggregationManagementDao.updateAggregatedGroupConfig(
                                loginAggregatedGroupConfig);
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupConfig defaultAggregatedGroupConfig =
                                eventAggregationManagementDao.getDefaultAggregatedGroupConfig();
                        assertNotNull(defaultAggregatedGroupConfig);
                        assertEquals(0, defaultAggregatedGroupConfig.getExcluded().size());
                        assertEquals(1, defaultAggregatedGroupConfig.getIncluded().size());

                        AggregatedGroupConfig loginAggregatedGroupConfig =
                                eventAggregationManagementDao.getAggregatedGroupConfig(
                                        LoginPortalEventAggregator.class);
                        assertNotNull(loginAggregatedGroupConfig);
                        assertEquals(1, loginAggregatedGroupConfig.getExcluded().size());
                        assertEquals(0, loginAggregatedGroupConfig.getIncluded().size());

                        eventAggregationManagementDao.deleteAggregatedGroupConfig(
                                defaultAggregatedGroupConfig);
                        eventAggregationManagementDao.deleteAggregatedGroupConfig(
                                loginAggregatedGroupConfig);
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedGroupConfig defaultAggregatedGroupConfig =
                                eventAggregationManagementDao.getDefaultAggregatedGroupConfig();
                        assertNotNull(defaultAggregatedGroupConfig);
                        assertEquals(0, defaultAggregatedGroupConfig.getExcluded().size());
                        assertEquals(0, defaultAggregatedGroupConfig.getIncluded().size());

                        AggregatedGroupConfig loginAggregatedGroupConfig =
                                eventAggregationManagementDao.getAggregatedGroupConfig(
                                        LoginPortalEventAggregator.class);
                        assertNull(loginAggregatedGroupConfig);
                    }
                });
    }

    @Test
    public void aGroupCanBeInTheConfigurationsOfTwoAggregators() throws Exception {
        final IEntityGroup everyoneGroup = mock(IEntityGroup.class);
        when(everyoneGroup.getServiceName()).thenReturn(new CompositeName("local"));
        when(everyoneGroup.getName()).thenReturn("Everyone");
        when(compositeGroupService.findGroup("local.0")).thenReturn(everyoneGroup);
        final List<Class<? extends IPortalEventAggregator>> aggregators =
                List.of(LoginPortalEventAggregator.class, ConcurrentUserAggregator.class);

        for (final Class<? extends IPortalEventAggregator> aggregator : aggregators) {
            this.execute(
                    new CallableWithoutResult() {
                        @Override
                        protected void callWithoutResult() {
                            final AggregatedGroupConfig config =
                                    eventAggregationManagementDao.createAggregatedGroupConfig(
                                            aggregator);
                            final AggregatedGroupMapping group =
                                    aggregatedGroupLookupDao.getGroupMapping("local.0");
                            config.getIncluded().add(group);
                            config.getExcluded().add(group);
                            eventAggregationManagementDao.updateAggregatedGroupConfig(config);
                        }
                    });
        }

        for (final Class<? extends IPortalEventAggregator> aggregator : aggregators) {
            this.execute(
                    new CallableWithoutResult() {
                        @Override
                        protected void callWithoutResult() {
                            final AggregatedGroupConfig config =
                                    eventAggregationManagementDao.getAggregatedGroupConfig(
                                            aggregator);
                            assertEquals(1, config.getIncluded().size());
                            assertEquals(1, config.getExcluded().size());
                            eventAggregationManagementDao.deleteAggregatedGroupConfig(config);
                        }
                    });
        }
    }

    @Test
    public void testAggregatedIntervalConfig() throws Exception {
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedIntervalConfig defaultAggregatedIntervalConfig =
                                eventAggregationManagementDao.getDefaultAggregatedIntervalConfig();
                        assertNotNull(defaultAggregatedIntervalConfig);
                        assertEquals(0, defaultAggregatedIntervalConfig.getExcluded().size());
                        assertEquals(0, defaultAggregatedIntervalConfig.getIncluded().size());

                        AggregatedIntervalConfig loginAggregatedIntervalConfig =
                                eventAggregationManagementDao.getAggregatedIntervalConfig(
                                        LoginPortalEventAggregator.class);
                        assertNull(loginAggregatedIntervalConfig);
                        loginAggregatedIntervalConfig =
                                eventAggregationManagementDao.createAggregatedIntervalConfig(
                                        LoginPortalEventAggregator.class);
                        assertNotNull(loginAggregatedIntervalConfig);
                        assertEquals(0, loginAggregatedIntervalConfig.getExcluded().size());
                        assertEquals(0, loginAggregatedIntervalConfig.getIncluded().size());

                        defaultAggregatedIntervalConfig
                                .getIncluded()
                                .add(AggregationInterval.MINUTE);
                        loginAggregatedIntervalConfig.getExcluded().add(AggregationInterval.MINUTE);

                        eventAggregationManagementDao.updateAggregatedIntervalConfig(
                                defaultAggregatedIntervalConfig);
                        eventAggregationManagementDao.updateAggregatedIntervalConfig(
                                loginAggregatedIntervalConfig);
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedIntervalConfig defaultAggregatedIntervalConfig =
                                eventAggregationManagementDao.getDefaultAggregatedIntervalConfig();
                        assertNotNull(defaultAggregatedIntervalConfig);
                        assertEquals(0, defaultAggregatedIntervalConfig.getExcluded().size());
                        assertEquals(1, defaultAggregatedIntervalConfig.getIncluded().size());

                        AggregatedIntervalConfig loginAggregatedIntervalConfig =
                                eventAggregationManagementDao.getAggregatedIntervalConfig(
                                        LoginPortalEventAggregator.class);
                        assertNotNull(loginAggregatedIntervalConfig);
                        assertEquals(1, loginAggregatedIntervalConfig.getExcluded().size());
                        assertEquals(0, loginAggregatedIntervalConfig.getIncluded().size());

                        eventAggregationManagementDao.deleteAggregatedIntervalConfig(
                                defaultAggregatedIntervalConfig);
                        eventAggregationManagementDao.deleteAggregatedIntervalConfig(
                                loginAggregatedIntervalConfig);
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final AggregatedIntervalConfig defaultAggregatedIntervalConfig =
                                eventAggregationManagementDao.getDefaultAggregatedIntervalConfig();
                        assertNotNull(defaultAggregatedIntervalConfig);
                        assertEquals(0, defaultAggregatedIntervalConfig.getExcluded().size());
                        assertEquals(0, defaultAggregatedIntervalConfig.getIncluded().size());

                        AggregatedIntervalConfig loginAggregatedIntervalConfig =
                                eventAggregationManagementDao.getAggregatedIntervalConfig(
                                        LoginPortalEventAggregator.class);
                        assertNull(loginAggregatedIntervalConfig);
                    }
                });
    }

    @Test
    public void testQuarterDetails() throws Exception {
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final List<QuarterDetail> quartersDetails =
                                eventAggregationManagementDao.getQuartersDetails();
                        EventDateTimeUtils.validateQuarters(quartersDetails);

                        eventAggregationManagementDao.setQuarterDetails(
                                Arrays.<QuarterDetail>asList(
                                        new QuarterDetailImpl(
                                                MonthDay.of(5, 1), MonthDay.of(8, 1), 0),
                                        new QuarterDetailImpl(
                                                MonthDay.of(8, 1), MonthDay.of(11, 1), 1),
                                        new QuarterDetailImpl(
                                                MonthDay.of(11, 1), MonthDay.of(2, 1), 2),
                                        new QuarterDetailImpl(
                                                MonthDay.of(2, 1), MonthDay.of(5, 1), 3)));
                    }
                });
    }

    @Test
    public void testAcademicTermDetails() throws Exception {
        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final List<AcademicTermDetail> academicTermDetail =
                                eventAggregationManagementDao.getAcademicTermDetails();
                        assertEquals(0, academicTermDetail.size());

                        List<AcademicTermDetail> academicTermDetails =
                                new ArrayList<AcademicTermDetail>();

                        academicTermDetails.add(
                                new AcademicTermDetailImpl(
                                        LocalDate.of(2012, 1, 1),
                                        LocalDate.of(2012, 6, 1),
                                        "Spring 2012"));
                        academicTermDetails.add(
                                new AcademicTermDetailImpl(
                                        LocalDate.of(2012, 6, 1),
                                        LocalDate.of(2012, 9, 1),
                                        "Summer 2012"));
                        academicTermDetails.add(
                                new AcademicTermDetailImpl(
                                        LocalDate.of(2012, 9, 1),
                                        LocalDate.of(2013, 1, 1),
                                        "Fall 2012"));

                        eventAggregationManagementDao.setAcademicTermDetails(academicTermDetails);
                    }
                });

        try {
            this.executeInTransaction(
                    new CallableWithoutResult() {
                        @Override
                        protected void callWithoutResult() {
                            final List<AcademicTermDetail> academicTermDetail =
                                    eventAggregationManagementDao.getAcademicTermDetails();
                            assertEquals(3, academicTermDetail.size());

                            academicTermDetail.add(
                                    new AcademicTermDetailImpl(
                                            LocalDate.of(2012, 1, 1),
                                            LocalDate.of(2013, 6, 1),
                                            "Spring 2013"));

                            try {
                                eventAggregationManagementDao.setAcademicTermDetails(
                                        academicTermDetail);
                                fail();
                            } catch (IllegalArgumentException e) {
                                // expected
                            }
                        }
                    });

            fail();
        } catch (UnexpectedRollbackException e) {
            // Expected: the transaction was marked rollback-only. Hibernate 5.6 rolls such a
            // transaction back on commit without an exception of its own, and Spring reports the
            // rollback. Hibernate 5.2 threw from the commit (JpaSystemException).
        }

        this.executeInTransaction(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final List<AcademicTermDetail> academicTermDetail =
                                eventAggregationManagementDao.getAcademicTermDetails();
                        assertEquals(3, academicTermDetail.size());

                        academicTermDetail.get(0).setTermName("New Term");
                        academicTermDetail.remove(2);

                        eventAggregationManagementDao.setAcademicTermDetails(academicTermDetail);
                    }
                });

        this.execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final List<AcademicTermDetail> academicTermDetail =
                                eventAggregationManagementDao.getAcademicTermDetails();
                        assertEquals(2, academicTermDetail.size());
                    }
                });
    }
}
