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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.base.Function;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.apereo.portal.IPortalInfoProvider;
import org.apereo.portal.concurrency.locking.IClusterLockService;
import org.apereo.portal.events.PortalEvent;
import org.apereo.portal.events.aggr.IEventAggregatorStatus.ProcessingType;
import org.apereo.portal.events.aggr.dao.IEventAggregationManagementDao;
import org.apereo.portal.events.aggr.session.EventSession;
import org.apereo.portal.events.aggr.session.EventSessionDao;
import org.apereo.portal.events.handlers.db.IPortalEventDao;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

@ExtendWith(MockitoExtension.class)
public class PortalRawEventsAggregatorImplTest {
    @InjectMocks
    private PortalRawEventsAggregatorImpl portalEventAggregator =
            new PortalRawEventsAggregatorImpl();

    @Mock private TransactionOperations transactionOperations;
    @Mock private IClusterLockService clusterLockService;
    @Mock private PortalEventDimensionPopulator portalEventDimensionPopulator;
    @Mock private EntityManager entityManager;
    @Mock private IEventAggregationManagementDao eventAggregationManagementDao;
    @Mock private IPortalInfoProvider portalInfoProvider;
    @Mock private IPortalEventDao portalEventDao;
    @Mock private EventSessionDao eventSessionDao;

    @Mock private IEventAggregatorStatus eventAggregatorStatus;
    @Mock private IPerson person;
    @Mock private EventSession eventSession;

    @Test
    public void aggregateRawEventsComplete() throws Exception {
        when(transactionOperations.execute(any(TransactionCallback.class)))
                .then(
                        new Answer<EventProcessingResult>() {
                            @Override
                            public EventProcessingResult answer(InvocationOnMock invocation)
                                    throws Throwable {
                                final TransactionStatus status = mock(TransactionStatus.class);
                                return ((TransactionCallback<EventProcessingResult>)
                                                invocation.getArguments()[0])
                                        .doInTransaction(status);
                            }
                        });
        when(clusterLockService.isLockOwner(PortalRawEventsAggregator.AGGREGATION_LOCK_NAME))
                .thenReturn(true);
        when(portalEventDimensionPopulator.isCheckedDimensions()).thenReturn(true);
        when(eventAggregationManagementDao.getEventAggregatorStatus(
                        ProcessingType.AGGREGATION, true))
                .thenReturn(eventAggregatorStatus);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("serverName_abcd");
        when(eventAggregatorStatus.getLastEventDate())
                .thenReturn(Instant.ofEpochMilli(1325881376117l));
        when(portalEventDao.aggregatePortalEvents(
                        any(Instant.class),
                        any(Instant.class),
                        (int) any(Integer.TYPE),
                        (Function<PortalEvent, Boolean>) any(Function.class)))
                .then(
                        new Answer<Boolean>() {
                            @Override
                            public Boolean answer(InvocationOnMock invocation) throws Throwable {
                                return true;
                            }
                        });

        final EventProcessingResult result = portalEventAggregator.doAggregateRawEvents();
        assertNotNull(result);
        assertEquals(0, result.getProcessed());
        assertEquals(true, result.isComplete());
    }

    @Test
    public void aggregateRawEventsIncompleteByReturn() throws Exception {
        when(transactionOperations.execute(any(TransactionCallback.class)))
                .then(
                        new Answer<EventProcessingResult>() {
                            @Override
                            public EventProcessingResult answer(InvocationOnMock invocation)
                                    throws Throwable {
                                final TransactionStatus status = mock(TransactionStatus.class);
                                return ((TransactionCallback<EventProcessingResult>)
                                                invocation.getArguments()[0])
                                        .doInTransaction(status);
                            }
                        });
        when(clusterLockService.isLockOwner(PortalRawEventsAggregator.AGGREGATION_LOCK_NAME))
                .thenReturn(true);
        when(portalEventDimensionPopulator.isCheckedDimensions()).thenReturn(true);
        when(eventAggregationManagementDao.getEventAggregatorStatus(
                        ProcessingType.AGGREGATION, true))
                .thenReturn(eventAggregatorStatus);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("serverName_abcd");
        when(eventAggregatorStatus.getLastEventDate())
                .thenReturn(Instant.ofEpochMilli(1325881376117l));
        when(portalEventDao.aggregatePortalEvents(
                        any(Instant.class),
                        any(Instant.class),
                        (int) any(Integer.TYPE),
                        (Function<PortalEvent, Boolean>) any(Function.class)))
                .then(
                        new Answer<Boolean>() {
                            @Override
                            public Boolean answer(InvocationOnMock invocation) throws Throwable {
                                return false;
                            }
                        });

        final EventProcessingResult result = portalEventAggregator.doAggregateRawEvents();
        assertNotNull(result);
        assertEquals(0, result.getProcessed());
        assertEquals(false, result.isComplete());
    }

    @Test
    public void aggregateRawEventsIncompleteByProcessCount() throws Exception {
        when(transactionOperations.execute(any(TransactionCallback.class)))
                .then(
                        new Answer<EventProcessingResult>() {
                            @Override
                            public EventProcessingResult answer(InvocationOnMock invocation)
                                    throws Throwable {
                                final TransactionStatus status = mock(TransactionStatus.class);
                                return ((TransactionCallback<EventProcessingResult>)
                                                invocation.getArguments()[0])
                                        .doInTransaction(status);
                            }
                        });
        when(clusterLockService.isLockOwner(PortalRawEventsAggregator.AGGREGATION_LOCK_NAME))
                .thenReturn(true);
        when(portalEventDimensionPopulator.isCheckedDimensions()).thenReturn(true);
        when(eventAggregationManagementDao.getEventAggregatorStatus(
                        ProcessingType.AGGREGATION, true))
                .thenReturn(eventAggregatorStatus);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("serverName_abcd");
        when(eventAggregatorStatus.getLastEventDate())
                .thenReturn(Instant.ofEpochMilli(1325881376117l));
        when(portalEventDao.aggregatePortalEvents(
                        any(Instant.class),
                        any(Instant.class),
                        (int) any(Integer.TYPE),
                        (Function<PortalEvent, Boolean>) any(Function.class)))
                .then(
                        new Answer<Boolean>() {
                            @Override
                            public Boolean answer(InvocationOnMock invocation) throws Throwable {
                                Boolean ignored =
                                        ((Function<PortalEvent, Boolean>)
                                                        invocation.getArguments()[3])
                                                .apply(
                                                        new MockPortalEvent(
                                                                this,
                                                                "serverName",
                                                                "eventSessionId",
                                                                person));

                                return false;
                            }
                        });
        when(eventSessionDao.getEventSession(any(PortalEvent.class))).thenReturn(eventSession);

        this.portalEventAggregator.setEventAggregationBatchSize(1);
        final EventProcessingResult result = portalEventAggregator.doAggregateRawEvents();
        assertNotNull(result);
        assertEquals(1, result.getProcessed());
        assertEquals(false, result.isComplete());

        this.portalEventAggregator.setEventAggregationBatchSize(1000);
    }

    /**
     * The status times hold whole milliseconds and the aggregation ends on a whole second, as with
     * Joda-Time: the status columns keep 5.17's precision, and the cluster settings in
     * UPGRADING-6.0 count on the second.
     */
    @Test
    public void storesMillisecondStatusTimesAndEndsOnAWholeSecond() throws Exception {
        when(transactionOperations.execute(any(TransactionCallback.class)))
                .then(
                        invocation ->
                                ((TransactionCallback<EventProcessingResult>)
                                                invocation.getArguments()[0])
                                        .doInTransaction(mock(TransactionStatus.class)));
        when(clusterLockService.isLockOwner(PortalRawEventsAggregator.AGGREGATION_LOCK_NAME))
                .thenReturn(true);
        when(portalEventDimensionPopulator.isCheckedDimensions()).thenReturn(true);
        when(eventAggregationManagementDao.getEventAggregatorStatus(
                        ProcessingType.AGGREGATION, true))
                .thenReturn(eventAggregatorStatus);
        when(portalInfoProvider.getUniqueServerName()).thenReturn("serverName_abcd");
        when(eventAggregatorStatus.getLastEventDate())
                .thenReturn(Instant.ofEpochMilli(1325881376117l));
        when(portalEventDao.aggregatePortalEvents(
                        any(Instant.class),
                        any(Instant.class),
                        (int) any(Integer.TYPE),
                        (Function<PortalEvent, Boolean>) any(Function.class)))
                .thenReturn(true);

        portalEventAggregator.doAggregateRawEvents();

        final ArgumentCaptor<Instant> end = ArgumentCaptor.forClass(Instant.class);
        verify(portalEventDao)
                .aggregatePortalEvents(
                        eq(Instant.ofEpochMilli(1325881376117l)),
                        end.capture(),
                        anyInt(),
                        any(Function.class));
        assertEquals(0, end.getValue().getNano(), "aggregation end " + end.getValue());

        final ArgumentCaptor<Instant> lastStart = ArgumentCaptor.forClass(Instant.class);
        final ArgumentCaptor<Instant> lastEnd = ArgumentCaptor.forClass(Instant.class);
        verify(eventAggregatorStatus).setLastStart(lastStart.capture());
        verify(eventAggregatorStatus).setLastEnd(lastEnd.capture());
        assertEquals(
                0,
                lastStart.getValue().getNano() % 1_000_000,
                "last start " + lastStart.getValue());
        assertEquals(0, lastEnd.getValue().getNano() % 1_000_000, "last end " + lastEnd.getValue());
    }

    private static class MockPortalEvent extends PortalEvent {
        public MockPortalEvent(
                Object source, String serverName, String eventSessionId, IPerson person) {
            super(new MockPortalEventBuilder(source, serverName, eventSessionId, person));
        }

        private static class MockPortalEventBuilder extends PortalEventBuilder {
            public MockPortalEventBuilder(
                    Object source, String serverName, String eventSessionId, IPerson person) {
                super(source, serverName, eventSessionId, person, null);
            }
        }
    }
}
