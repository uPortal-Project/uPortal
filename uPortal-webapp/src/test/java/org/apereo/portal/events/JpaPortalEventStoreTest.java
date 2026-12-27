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
package org.apereo.portal.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import com.google.common.base.Function;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import javax.portlet.PortletMode;
import javax.portlet.WindowState;
import javax.sql.DataSource;
import javax.xml.namespace.QName;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.concurrency.FunctionWithoutResult;
import org.apereo.portal.events.handlers.db.IPortalEventDao;
import org.apereo.portal.mock.portlet.om.MockPortletWindowId;
import org.apereo.portal.security.SystemPerson;
import org.apereo.portal.test.BaseRawEventsJpaDaoTest;
import org.apereo.portal.test.golden.DatabaseVendor;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

/** */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaRawEventsTestApplicationContext.xml")
public class JpaPortalEventStoreTest extends BaseRawEventsJpaDaoTest {
    @Autowired private IPortalEventDao portalEventDao;

    @Autowired private DataSource dataSource;

    /**
     * Twelve events with a flush and clear of the session after every fifth: a stop, an event whose
     * handler fails and the end of the results each leave the right events for the next run.
     */
    @Test
    public void readsStoredEventsOnce() throws Exception {
        final List<PortalEvent> stored = generateEvents();
        // MariaDB and MySQL store the time of an event in whole seconds
        final Instant start = Instant.ofEpochMilli(stored.get(0).getTimestamp()).minusSeconds(1);
        final Instant end = Instant.now().plus(1, ChronoUnit.DAYS);
        final List<Long> times =
                stored.stream().map(PortalEvent::getTimestamp).collect(Collectors.toList());
        executeInTransaction(
                () -> {
                    portalEventDao.storePortalEvents(stored);
                    return null;
                });
        try {
            final List<Long> read = new ArrayList<>();
            execute(
                    () -> {
                        portalEventDao.getPortalEvents(
                                start,
                                end,
                                new FunctionWithoutResult<PortalEvent>() {
                                    @Override
                                    protected void applyWithoutResult(PortalEvent event) {
                                        read.add(event.getTimestamp());
                                    }
                                });
                        return null;
                    });
            assertEquals(times, read);

            final List<Long> first = new ArrayList<>();
            assertFalse(
                    execute(
                            () ->
                                    portalEventDao.aggregatePortalEvents(
                                            start,
                                            end,
                                            -1,
                                            event -> {
                                                if (first.size() == 7) {
                                                    return false;
                                                }
                                                first.add(event.getTimestamp());
                                                return true;
                                            })));
            assertEquals(times.subList(0, 7), first);

            final List<Long> second = new ArrayList<>();
            assertTrue(
                    execute(
                            () ->
                                    portalEventDao.aggregatePortalEvents(
                                            start,
                                            end,
                                            -1,
                                            event -> {
                                                second.add(event.getTimestamp());
                                                if (second.size() == 2) {
                                                    throw new IllegalStateException("expected");
                                                }
                                                return true;
                                            })));
            assertEquals(times.subList(7, 12), second);

            assertTrue(
                    execute(
                            () ->
                                    portalEventDao.aggregatePortalEvents(
                                            start,
                                            end,
                                            -1,
                                            event -> {
                                                throw new AssertionError("read again: " + event);
                                            })));
        } finally {
            execute(() -> portalEventDao.deletePortalEventsBefore(end));
        }
    }

    /**
     * Oracle's driver sends a long string in chunks of 32,768 characters. A character outside the
     * basic plane is two of them, and must not break when it lies across the end of a chunk.
     */
    @Test
    public void keepsEveryCharacterOfALongEvent() throws Exception {
        assumeTrue(
                "varchar(max) can't store these characters",
                DatabaseVendor.of(dataSource) != DatabaseVendor.SQLSERVER);
        final PortalEvent.PortalEventBuilder builder =
                new PortalEvent.PortalEventBuilder(
                        this,
                        "example.com",
                        "1234567890123_system_AAAAAAAAAAA",
                        SystemPerson.INSTANCE,
                        null);
        final String even = "\ud83c\udf93".repeat(40_000);
        final List<PortalEvent> stored =
                List.of(
                        new SearchRequestEvent(builder, even),
                        new SearchRequestEvent(builder, "x" + even));
        final Instant start = Instant.ofEpochMilli(stored.get(0).getTimestamp()).minusSeconds(1);
        final Instant end = Instant.now().plus(1, ChronoUnit.DAYS);
        executeInTransaction(
                () -> {
                    portalEventDao.storePortalEvents(stored);
                    return null;
                });
        try {
            final Set<String> read = new HashSet<>();
            execute(
                    () -> {
                        portalEventDao.getPortalEvents(
                                start,
                                end,
                                new FunctionWithoutResult<PortalEvent>() {
                                    @Override
                                    protected void applyWithoutResult(PortalEvent event) {
                                        read.add(((SearchRequestEvent) event).getSearchTerms());
                                    }
                                });
                        return null;
                    });
            assertTrue("The even text changed", read.contains(even));
            assertTrue("The odd text changed", read.contains("x" + even));
        } finally {
            execute(() -> portalEventDao.deletePortalEventsBefore(end));
        }
    }

    @Ignore // Breaks on move to Gradle
    @Test
    public void testStoreSingleEvents() throws Exception {
        final Instant startDate = Instant.now().minus(1, ChronoUnit.DAYS);
        final Instant endDate = Instant.now().plus(1, ChronoUnit.DAYS);

        final List<PortalEvent> originalEvents = generateEvents();

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        for (final PortalEvent event : originalEvents) {
                            portalEventDao.storePortalEvent(event);
                        }
                    }
                });

        verifyGetEvents(originalEvents, startDate, endDate);
        verifyAggregateEvents(originalEvents, startDate, endDate);
        verifyAggregateEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
        deleteEvents(originalEvents, startDate, endDate);
        verifyGetEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
        verifyAggregateEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
    }

    @Ignore // Breaks on move to Gradle
    @Test
    public void testStoreBatchEvents() throws Exception {
        final Instant startDate = Instant.now().minus(1, ChronoUnit.DAYS);
        final Instant endDate = Instant.now().plus(1, ChronoUnit.DAYS);

        final List<PortalEvent> originalEvents = generateEvents();

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Instant oldestPortalEventTimestamp =
                                portalEventDao.getOldestPortalEventTimestamp();
                        assertNull(oldestPortalEventTimestamp);

                        final Instant newestPortalEventTimestamp =
                                portalEventDao.getNewestPortalEventTimestamp();
                        assertNull(newestPortalEventTimestamp);
                    }
                });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        portalEventDao.storePortalEvents(originalEvents);
                    }
                });

        Collections.sort(
                originalEvents,
                new Comparator<PortalEvent>() {
                    @Override
                    public int compare(PortalEvent o1, PortalEvent o2) {
                        return Long.compare(o1.getTimestamp(), o2.getTimestamp());
                    }
                });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final Instant oldestPortalEventTimestamp =
                                portalEventDao.getOldestPortalEventTimestamp();
                        final Instant newestPortalEventTimestamp =
                                portalEventDao.getNewestPortalEventTimestamp();

                        assertNotNull(oldestPortalEventTimestamp);
                        assertNotNull(newestPortalEventTimestamp);

                        assertEquals(
                                originalEvents.get(0).getTimestamp(),
                                oldestPortalEventTimestamp.toEpochMilli());
                        assertEquals(
                                originalEvents.get(originalEvents.size() - 1).getTimestamp(),
                                newestPortalEventTimestamp.toEpochMilli());
                    }
                });

        verifyGetEvents(originalEvents, startDate, endDate);
        verifyAggregateEvents(originalEvents, startDate, endDate);
        verifyAggregateEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
        deleteEvents(originalEvents, startDate, endDate);
        verifyGetEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
        verifyAggregateEvents(Collections.<PortalEvent>emptyList(), startDate, endDate);
    }

    protected void verifyGetEvents(
            final List<PortalEvent> originalEvents,
            final Instant startDate,
            final Instant endDate) {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        // Get all events
                        final List<PortalEvent> portalEvents = new LinkedList<PortalEvent>();
                        portalEventDao.getPortalEvents(
                                startDate,
                                endDate,
                                new FunctionWithoutResult<PortalEvent>() {
                                    @Override
                                    protected void applyWithoutResult(PortalEvent input) {
                                        portalEvents.add(input);
                                    }
                                });

                        assertEquals(originalEvents.size(), portalEvents.size());

                        final Iterator<PortalEvent> originalEventItr = originalEvents.iterator();
                        final Iterator<PortalEvent> eventItr = portalEvents.iterator();

                        while (originalEventItr.hasNext()) {
                            assertEquals(
                                    originalEventItr.next().getClass(), eventItr.next().getClass());
                        }
                    }
                });
    }

    protected void verifyAggregateEvents(
            final List<PortalEvent> originalEvents,
            final Instant startDate,
            final Instant endDate) {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        // Get all events
                        final List<PortalEvent> portalEvents = new LinkedList<PortalEvent>();

                        final AtomicReference<Instant> nextStart =
                                new AtomicReference<Instant>(startDate);

                        // aggregate all events, 5 at a time.
                        final int loadSize = 10;
                        int startSize;
                        do {
                            startSize = portalEvents.size();
                            portalEventDao.aggregatePortalEvents(
                                    nextStart.get(),
                                    endDate,
                                    loadSize,
                                    new Function<PortalEvent, Boolean>() {
                                        @Override
                                        public Boolean apply(PortalEvent input) {
                                            portalEvents.add(input);
                                            nextStart.set(
                                                    Instant.ofEpochMilli(input.getTimestamp()));
                                            return Boolean.TRUE;
                                        }
                                    });
                        } while (loadSize + startSize == portalEvents.size());

                        assertEquals(originalEvents.size(), portalEvents.size());

                        final Iterator<PortalEvent> originalEventItr = originalEvents.iterator();
                        final Iterator<PortalEvent> eventItr = portalEvents.iterator();

                        while (originalEventItr.hasNext()) {
                            assertEquals(
                                    originalEventItr.next().getClass(), eventItr.next().getClass());
                        }
                    }
                });
    }

    protected void deleteEvents(
            final List<PortalEvent> originalEvents,
            final Instant startDate,
            final Instant endDate) {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {

                        // Delete the events
                        portalEventDao.deletePortalEventsBefore(endDate);
                    }
                });
    }

    private static final long EVENT_DELAY = 100;

    protected List<PortalEvent> generateEvents() throws Exception {
        final String sessionId = "1234567890123_system_AAAAAAAAAAA";
        final PortalEvent.PortalEventBuilder eventBuilder =
                new PortalEvent.PortalEventBuilder(
                        this, "example.com", sessionId, SystemPerson.INSTANCE, null);

        final Set<String> groups = ImmutableSet.of("Student", "Employee");
        final Map<String, List<String>> attributes =
                ImmutableMap.of(
                        "username",
                        (List<String>) ImmutableList.of("system"),
                        "roles",
                        (List<String>) ImmutableList.of("student", "employee"));

        final List<PortalEvent> events = new LinkedList<PortalEvent>();

        events.add(new LoginEvent(eventBuilder, groups, attributes));

        Thread.sleep(EVENT_DELAY);
        events.add(
                new FolderAddedToLayoutPortalEvent(eventBuilder, SystemPerson.INSTANCE, 1, "n32"));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new FolderMovedInLayoutPortalEvent(
                        eventBuilder, SystemPerson.INSTANCE, 1, "n12", "n32"));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new FolderDeletedFromLayoutPortalEvent(
                        eventBuilder, SystemPerson.INSTANCE, 1, "n24", "n32", "My Tab"));

        Thread.sleep(EVENT_DELAY);
        events.add(
                new PortletAddedToLayoutPortalEvent(
                        eventBuilder, SystemPerson.INSTANCE, 1, "n32", "portletA"));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new PortletMovedInLayoutPortalEvent(
                        eventBuilder, SystemPerson.INSTANCE, 1, "n32", "n24", "portletA"));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new PortletDeletedFromLayoutPortalEvent(
                        eventBuilder, SystemPerson.INSTANCE, 1, "n24", "portletA"));

        final PortletExecutionEvent.PortletExecutionEventBuilder portletExecutionEventBuilder =
                new PortletExecutionEvent.PortletExecutionEventBuilder(
                        eventBuilder,
                        new MockPortletWindowId("pw1"),
                        "fname",
                        12345,
                        Collections.EMPTY_MAP,
                        WindowState.NORMAL,
                        PortletMode.VIEW);

        Thread.sleep(EVENT_DELAY);
        events.add(new PortletActionExecutionEvent(portletExecutionEventBuilder));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new PortletEventExecutionEvent(
                        portletExecutionEventBuilder,
                        new QName("http://www.jasig.org/foo", "event", "e")));
        Thread.sleep(EVENT_DELAY);
        events.add(new PortletRenderExecutionEvent(portletExecutionEventBuilder, true, false));
        Thread.sleep(EVENT_DELAY);
        events.add(
                new PortletResourceExecutionEvent(
                        portletExecutionEventBuilder, "someImage.jpg", false, false));

        Thread.sleep(EVENT_DELAY);
        events.add(new LogoutEvent(eventBuilder));

        return events;
    }
}
