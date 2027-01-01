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
package org.apereo.portal.events.handlers.db;

import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.TaskScheduler;

/**
 * Flushes the portal event queue on its own scheduler from the moment uPortal starts. The
 * aggregator reads only events newer than the last one it aggregated, so on a cluster an event
 * stored after another node's aggregator passed its time is never aggregated: the flush must not
 * wait like the other scheduled tasks. The period and scheduler come from schedulerContext.xml, and
 * the first-run delay from {@code ...PortalEventDaoQueuingEventHandler.flushInitialDelay} (default
 * PT0S).
 *
 * <p>This schedules the flush directly on its scheduler rather than with {@code @Scheduled},
 * because {@code task:annotation-driven} pins one scheduler for every annotated method, so the
 * annotation's {@code scheduler} attribute would not send the flush to its own scheduler.
 */
public class ScheduledEventFlusher {

    private static final Duration PERIOD = Duration.ofMillis(997); // ~1 second

    private final TaskScheduler scheduler;
    private final PortalEventDaoQueuingEventHandler handler;
    private final Duration initialDelay;

    /**
     * @param initialDelay an ISO-8601 duration, e.g. {@code PT0S}, from {@code
     *     ...PortalEventDaoQueuingEventHandler.flushInitialDelay}
     */
    public ScheduledEventFlusher(
            TaskScheduler scheduler,
            PortalEventDaoQueuingEventHandler handler,
            String initialDelay) {
        this.scheduler = scheduler;
        this.handler = handler;
        this.initialDelay = Duration.parse(initialDelay);
    }

    /** Called once, as the bean's init method, to start the repeating flush. */
    public void schedule() {
        scheduler.scheduleWithFixedDelay(handler::flush, Instant.now().plus(initialDelay), PERIOD);
    }
}
