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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ImportResource;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.MethodMetadata;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * The portal event queue is flushed from the moment uPortal starts, so a node's first events are
 * aggregated rather than lost (see {@link ScheduledEventFlusher}); and uPortalTaskScheduler must
 * have a thread for every task that runs on it, so one slow task does not hold up the others.
 */
public class EventFlushScheduleTest {

    private static final String FLUSH_SCHEDULER = "uPortalEventFlushScheduler";
    private static final long FLUSH_PERIOD_MILLIS = 997L;

    /** ScheduledEventFlusher starts the flush at once, on its own ~1s period. */
    @Test
    public void flushStartsAtOnce() {
        final Instant start = scheduledStart("PT0S");
        assertTrue(withinSeconds(start, Instant.now(), 5), "the flush must start at once");
    }

    /** A non-zero flushInitialDelay delays the first flush by that much. */
    @Test
    public void flushHonorsItsInitialDelay() {
        final Instant start = scheduledStart("PT120S");
        assertTrue(
                withinSeconds(start, Instant.now().plusSeconds(120), 5),
                "a 120s flushInitialDelay must delay the first flush");
    }

    /**
     * Runs ScheduledEventFlusher against a mock scheduler and returns the first-run time it asked.
     */
    private Instant scheduledStart(String initialDelay) {
        final TaskScheduler scheduler = mock(TaskScheduler.class);
        final PortalEventDaoQueuingEventHandler handler =
                mock(PortalEventDaoQueuingEventHandler.class);
        new ScheduledEventFlusher(scheduler, handler, initialDelay).schedule();
        final ArgumentCaptor<Instant> startTime = ArgumentCaptor.forClass(Instant.class);
        final ArgumentCaptor<Duration> period = ArgumentCaptor.forClass(Duration.class);
        verify(scheduler)
                .scheduleWithFixedDelay(any(Runnable.class), startTime.capture(), period.capture());
        assertEquals(FLUSH_PERIOD_MILLIS, period.getValue().toMillis());
        return startTime.getValue();
    }

    private static boolean withinSeconds(Instant actual, Instant expected, long tolerance) {
        return Math.abs(Duration.between(expected, actual).toSeconds()) <= tolerance;
    }

    /**
     * Every task that runs on uPortalTaskScheduler needs a thread of its own, so the default pool
     * size must be at least their number: the task:scheduled on that scheduler, plus the @Scheduled
     * methods that do not name the flush scheduler. The flush is left out, on its own scheduler.
     */
    @Test
    public void poolSizeCoversEveryTaskOnTheMainScheduler() throws Exception {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext(Config.class)) {
            int onMainScheduler = 0;
            for (String name : context.getBeanNamesForType(ScheduledTaskHolder.class)) {
                for (ScheduledTask scheduled :
                        context.getBean(name, ScheduledTaskHolder.class).getScheduledTasks()) {
                    if (scheduled.getTask() instanceof IntervalTask) {
                        onMainScheduler++; // the task:scheduled entries on uPortalTaskScheduler
                    }
                }
            }
            onMainScheduler += annotatedOnMainScheduler(); // @Scheduled methods, the flush aside

            final int poolSize =
                    context.getBean("uPortalTaskScheduler", ThreadPoolTaskScheduler.class)
                            .getScheduledThreadPoolExecutor()
                            .getCorePoolSize();
            assertTrue(
                    poolSize >= onMainScheduler,
                    "uPortalTaskScheduler poolSize "
                            + poolSize
                            + " is below the "
                            + onMainScheduler
                            + " tasks that run on it; raise the default in portal.properties");
        }
    }

    /**
     * @Scheduled methods in the portal whose scheduler is not the flush scheduler.
     */
    private int annotatedOnMainScheduler() throws Exception {
        final PathMatchingResourcePatternResolver resolver =
                new PathMatchingResourcePatternResolver();
        final MetadataReaderFactory readers = new CachingMetadataReaderFactory(resolver);
        int count = 0;
        for (Resource resource : resolver.getResources("classpath*:org/apereo/portal/**/*.class")) {
            if (!resource.isReadable()) {
                continue;
            }
            final Set<MethodMetadata> methods =
                    readers.getMetadataReader(resource)
                            .getAnnotationMetadata()
                            .getAnnotatedMethods(Scheduled.class.getName());
            for (MethodMetadata method : methods) {
                final Map<String, Object> attributes =
                        method.getAnnotationAttributes(Scheduled.class.getName());
                final Object scheduler = attributes == null ? null : attributes.get("scheduler");
                if (!FLUSH_SCHEDULER.equals(scheduler)) {
                    count++;
                }
            }
        }
        return count;
    }

    // No @Configuration: the component scan in applicationContext.xml would find this class in the
    // other tests, and load schedulerContext.xml twice
    @ImportResource("classpath:properties/contexts/schedulerContext.xml")
    static class Config {
        @Bean
        static PropertySourcesPlaceholderConfigurer properties() {
            final PropertySourcesPlaceholderConfigurer configurer =
                    new PropertySourcesPlaceholderConfigurer();
            configurer.setLocation(new ClassPathResource("properties/portal.properties"));
            return configurer;
        }

        // The ten task:scheduled targets, by the names schedulerContext.xml refers to
        @Bean
        Targets cacheManager() {
            return new Targets();
        }

        @Bean
        Targets cacheHealthReporterService() {
            return new Targets();
        }

        @Bean
        Targets portalSearchIndexer() {
            return new Targets();
        }

        @Bean
        Targets portletCookieService() {
            return new Targets();
        }

        @Bean
        Targets portletRatingAggregator() {
            return new Targets();
        }

        @Bean
        Targets portalEventAggregationManager() {
            return new Targets();
        }

        @Bean
        Targets portletMaintenanceScheduler() {
            return new Targets();
        }

        @Bean
        IPortalEventDao portalEventDao() {
            return mock(IPortalEventDao.class);
        }

        // The real handler, which ScheduledEventFlusher (defined in schedulerContext.xml) flushes
        @Bean
        PortalEventDaoQueuingEventHandler portalEventDaoQueuingEventHandler() {
            return new PortalEventDaoQueuingEventHandler();
        }
    }

    /** A bean that answers every method schedulerContext.xml calls on a task target. */
    public static class Targets {
        public void cleanUp() {}

        public void generateReports() {}

        public void updateIndex() {}

        public void purgeExpiredCookies() {}

        public void aggregatePortletRatings() {}

        public void aggregateRawEvents() {}

        public void populateDimensions() {}

        public void purgeEventSessions() {}

        public void purgeRawEvents() {}

        public void updateLifecycleStatus() {}
    }
}
