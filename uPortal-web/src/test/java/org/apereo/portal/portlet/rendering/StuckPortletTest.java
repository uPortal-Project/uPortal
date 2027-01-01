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
package org.apereo.portal.portlet.rendering;

import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.PATIENCE_SECONDS;
import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.stuckUntil;
import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.until;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * A portlet that never answers and ignores interrupts keeps its thread. The portal has to go on
 * without that thread, count it, and keep the others for everybody else.
 */
public class StuckPortletTest {

    @Test
    public void thePageIsDoneAndTheStuckPortletIsCounted() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(100)) {
            final CountDownLatch end = portal.latch();
            final IPortletWindowId stuck =
                    portal.portletThatIsLate("stuck", (request, response) -> stuckUntil(end));
            final IPortletWindowId news = portal.portlet("news", (request, response) -> "the news");

            final PortletExecutionFixture.Page page = portal.new Page(stuck, news);
            assertEquals("failed: TimeoutException", page.content(stuck));
            assertEquals("the news", page.content(news));
            page.end();

            assertEquals(1, portal.hungWorkers.getHungPortletCountTotal());
            assertEquals(
                    Collections.singletonMap("stuck", 1),
                    portal.hungWorkers.getHungPortletCounts());

            // It goes on to count as hung while it is
            portal.manager.cleanupHungWorkers();
            assertEquals(1, portal.hungWorkers.getHungPortletCountTotal());

            // Nobody restarts the portal: the count goes back when the portlet ends
            end.countDown();
            until(
                    "the stuck portlet is forgotten",
                    () -> {
                        portal.manager.cleanupHungWorkers();
                        return portal.hungWorkers.getHungPortletCountTotal() == 0;
                    });
            assertEquals(
                    Collections.singletonMap("stuck", 0),
                    portal.hungWorkers.getHungPortletCounts());
            portal.bePatient(stuck);
            assertEquals("came late", portal.new Page(stuck).content(stuck));
        }
    }

    /** Some code swallows one interrupt, and ends with the next. */
    @Test
    public void thePortalKeepsInterruptingAStuckPortlet() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(100)) {
            final CountDownLatch never = portal.latch();
            final AtomicInteger interrupts = new AtomicInteger();
            final CountDownLatch done = new CountDownLatch(1);
            final IPortletWindowId stuck =
                    portal.portletThatIsLate(
                            "stuck",
                            (request, response) -> {
                                while (interrupts.get() < 4) {
                                    try {
                                        never.await();
                                        return "the end of the test";
                                    } catch (InterruptedException e) {
                                        interrupts.incrementAndGet();
                                    }
                                }
                                done.countDown();
                                return "gave up";
                            });

            final PortletExecutionFixture.Page page = portal.new Page(stuck);
            page.content(stuck);
            page.end();

            until(
                    "the portlet gives up",
                    () -> {
                        portal.manager.cleanupHungWorkers();
                        return done.getCount() == 0;
                    });
        }
    }

    @Test
    public void aLatePortletCantTouchTheRequestOrTheResponse() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(100)) {
            final CountDownLatch late = portal.latch();
            final AtomicReference<Throwable> onRequest = new AtomicReference<>();
            final AtomicReference<Throwable> onResponse = new AtomicReference<>();
            final CountDownLatch done = new CountDownLatch(1);
            final IPortletWindowId stuck =
                    portal.portletThatIsLate(
                            "stuck",
                            (request, response) -> {
                                stuckUntil(late);
                                onRequest.set(
                                        failure(() -> request.setAttribute("late", "portlet")));
                                onResponse.set(
                                        failure(() -> response.addHeader("X-Late", "portlet")));
                                done.countDown();
                                return "the late content";
                            });

            final PortletExecutionFixture.Page page = portal.new Page(stuck);
            assertEquals("failed: TimeoutException", page.content(stuck));
            page.end();
            late.countDown();
            assertTrue(done.await(PATIENCE_SECONDS, TimeUnit.SECONDS));

            assertSame(IllegalStateException.class, onRequest.get().getClass());
            assertSame(IllegalStateException.class, onResponse.get().getClass());
            assertNull(page.request.getAttribute("late"));
            assertNull(page.response.getHeader("X-Late"));
        }
    }

    @Test
    public void aLateResourceCantChangeTheAnswer() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(100)) {
            final CountDownLatch late = portal.latch();
            final AtomicReference<Throwable> onWriter = new AtomicReference<>();
            final CountDownLatch done = new CountDownLatch(1);
            final IPortletWindowId stuck =
                    portal.portletThatIsLate(
                            "stuck",
                            (request, response) -> {
                                stuckUntil(late);
                                onWriter.set(failure(response::getWriter));
                                done.countDown();
                                return null;
                            });
            final MockHttpServletResponse response = new MockHttpServletResponse();

            portal.manager.doPortletServeResource(stuck, new MockHttpServletRequest(), response);
            late.countDown();
            assertTrue(done.await(PATIENCE_SECONDS, TimeUnit.SECONDS));

            assertSame(IllegalStateException.class, onWriter.get().getClass());
            assertEquals(503, response.getStatus());
            assertEquals("", response.getContentAsString());
        }
    }

    /** With 20 threads and a limit of 10 percent of the free ones, two may hang. */
    @Test
    public void aStuckPortletCantTakeAllThreads() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(20)) {
            final CountDownLatch end = portal.latch();
            final AtomicInteger started = new AtomicInteger();
            final IPortletWindowId stuck =
                    portal.portletThatIsLate(
                            "stuck",
                            (request, response) -> {
                                started.incrementAndGet();
                                return stuckUntil(end);
                            });
            final IPortletWindowId news = portal.portlet("news", (request, response) -> "the news");

            for (int user = 0; user < 30; user++) {
                final PortletExecutionFixture.Page page = portal.new Page(stuck, news);
                assertTrue(page.content(stuck).startsWith("failed: "));
                assertEquals("the news", page.content(news));
                page.end();
            }

            assertEquals(2, started.get());
            assertEquals(2, portal.hungWorkers.getHungPortletCountTotal());

            // It gets its chance again when its threads are free
            end.countDown();
            until(
                    "the stuck portlets are forgotten",
                    () -> {
                        portal.manager.cleanupHungWorkers();
                        return portal.hungWorkers.getHungPortletCountTotal() == 0;
                    });
            portal.bePatient(stuck);
            assertEquals("came late", portal.new Page(stuck).content(stuck));
        }
    }

    /** A site can switch the limit off. Then the pool can run out, and the portal must not wait. */
    @Test
    public void aFullPoolIsAnErrorAndNotAWait() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(2)) {
            portal.hungWorkers.setPercentPermittedErrantByFname(0);
            final CountDownLatch end = portal.latch();
            final IPortletWindowId stuck =
                    portal.portletThatIsLate("stuck", (request, response) -> stuckUntil(end));
            final IPortletWindowId news = portal.portlet("news", (request, response) -> "the news");
            for (int user = 0; user < 2; user++) {
                final PortletExecutionFixture.Page page = portal.new Page(stuck);
                assertEquals("failed: TimeoutException", page.content(stuck));
                page.end();
            }

            assertEquals("failed: ExecutionException", portal.new Page(news).content(news));

            end.countDown();
            until(
                    "the pool has a free thread",
                    () -> "the news".equals(portal.new Page(news).content(news)));
        }
    }

    /** A user who goes to another page leaves workers behind that nobody asks for output. */
    @Test
    public void aPortletThatNobodyWaitsForIsCanceled() throws Exception {
        try (PortletExecutionFixture portal = new PortletExecutionFixture(100)) {
            final CountDownLatch end = portal.latch();
            final CountDownLatch started = new CountDownLatch(1);
            final IPortletWindowId stuck =
                    portal.portletThatIsLate(
                            "stuck",
                            (request, response) -> {
                                started.countDown();
                                return stuckUntil(end);
                            });
            final PortletExecutionFixture.Page page = portal.new Page(stuck);
            assertTrue(started.await(PATIENCE_SECONDS, TimeUnit.SECONDS));

            page.end();

            assertEquals(1, portal.hungWorkers.getHungPortletCountTotal());
        }
    }

    private interface Attempt {
        void run() throws Exception;
    }

    private static Throwable failure(Attempt attempt) {
        try {
            attempt.run();
            return null;
        } catch (Throwable t) {
            return t;
        }
    }
}
