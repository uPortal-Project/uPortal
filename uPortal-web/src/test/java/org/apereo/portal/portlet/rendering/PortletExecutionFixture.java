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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.apereo.portal.events.IPortletExecutionEventFactory;
import org.apereo.portal.events.PortletHungCompleteEvent;
import org.apereo.portal.events.PortletHungEvent;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDescriptorKey;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletEntityRegistry;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.portlet.rendering.worker.HungWorkerAnalyzer;
import org.apereo.portal.portlet.rendering.worker.IPortletExecutionInterceptor;
import org.apereo.portal.portlet.rendering.worker.IPortletExecutionWorker;
import org.apereo.portal.portlet.rendering.worker.PortletWorkerFactoryImpl;
import org.apereo.portal.portlets.error.PortletErrorController;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.personalize.IPersonalizer;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The portal's own execution of portlets, with threads: the execution manager, the worker factory,
 * the workers, the analyzer of hung workers and a pool. Only the portlets are scripted, in place of
 * the portlet container.
 */
final class PortletExecutionFixture implements AutoCloseable {

    /** What a portlet does with a request. */
    interface Portlet {
        /**
         * @return the markup of a render request, ignored for other requests
         */
        String run(HttpServletRequest request, HttpServletResponse response) throws Exception;
    }

    /** Long enough for a loaded build server. No test waits this long unless it fails. */
    static final long PATIENCE_SECONDS = 30;

    /** The time a portlet gets that won't answer, in milliseconds. */
    static final int TIMEOUT = 100;

    final PortletExecutionManager manager = new PortletExecutionManager();
    final HungWorkerAnalyzer hungWorkers = new HungWorkerAnalyzer();
    final IPortletRenderer renderer = mock(IPortletRenderer.class);
    final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    final IPortletEventCoordinationService eventCoordination =
            mock(IPortletEventCoordinationService.class);
    final ThreadPoolExecutor pool;
    private final List<CountDownLatch> latches = new ArrayList<>();
    // The mocks look here. Changing a mock while a portlet thread uses it can break it
    private final Map<IPortletWindowId, IPortletWindow> windows = new ConcurrentHashMap<>();
    private final Map<IPortletWindowId, Portlet> portlets = new ConcurrentHashMap<>();
    private final Map<IPortletWindowId, Integer> timeouts = new ConcurrentHashMap<>();

    PortletExecutionFixture(int threads, IPortletExecutionInterceptor... interceptors)
            throws Exception {
        this(
                new ThreadPoolExecutor(
                        0, threads, 60, TimeUnit.SECONDS, new SynchronousQueue<Runnable>()),
                interceptors);
    }

    PortletExecutionFixture(ThreadPoolExecutor pool, IPortletExecutionInterceptor... interceptors)
            throws Exception {
        this.pool = pool;
        when(windowRegistry.getPortletWindow(any(), any(IPortletWindowId.class)))
                .thenAnswer(invocation -> windows.get(invocation.<IPortletWindowId>getArgument(1)));
        renderPortlets();
        hungWorkers.setPortletThreadPool(pool);
        hungWorkers.afterPropertiesSet();

        final List<IPortletExecutionInterceptor> allInterceptors = new ArrayList<>();
        allInterceptors.add(hungWorkers);
        Collections.addAll(allInterceptors, interceptors);
        allInterceptors.add(manager);

        final PortletWorkerFactoryImpl workerFactory = new PortletWorkerFactoryImpl();
        workerFactory.setPortletWindowRegistry(windowRegistry);
        workerFactory.setPortletEntityRegistry(errorPortlet());
        workerFactory.setUserInstanceManager(mock(IUserInstanceManager.class));
        workerFactory.setChannelRenderers(Collections.emptyList());
        workerFactory.setPortletThreadPool(pool);
        workerFactory.setPortletRenderer(renderer);
        workerFactory.setExecutionInterceptors(allInterceptors);

        final IPersonalizer personalizer = mock(IPersonalizer.class);
        when(personalizer.personalize(any(), any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));

        manager.setPortletWindowRegistry(windowRegistry);
        manager.setPortletWorkerFactory(workerFactory);
        manager.setPersonalizer(personalizer);
        manager.setPersonManager(mock(IPersonManager.class));
        manager.setEventCoordinationService(eventCoordination);
        manager.setPortletExecutionEventFactory(eventsToAnalyzer());
        // No extra time for the first executions
        manager.setExtendedTimeoutExecutions(-1);
    }

    /** The error portlet writes the class of the failure, and the window that failed. */
    private IPortletEntityRegistry errorPortlet() throws Exception {
        final IPortletWindowId errorWindowId =
                portlet(
                        "error",
                        (request, response) ->
                                "failed: "
                                        + request.getAttribute(
                                                        PortletErrorController
                                                                .REQUEST_ATTRIBUTE__CURRENT_EXCEPTION_CAUSE)
                                                .getClass()
                                                .getSimpleName());
        final IPortletWindow errorWindow = windowRegistry.getPortletWindow(null, errorWindowId);
        final IPortletEntity errorEntity = errorWindow.getPortletEntity();
        final IPortletEntityRegistry entityRegistry = mock(IPortletEntityRegistry.class);
        when(entityRegistry.getOrCreatePortletEntityByFname(any(), any(), any(String.class)))
                .thenReturn(errorEntity);
        when(windowRegistry.getOrCreateDefaultPortletWindow(any(), any(IPortletEntityId.class)))
                .thenReturn(errorWindow);
        return entityRegistry;
    }

    private IPortletExecutionEventFactory eventsToAnalyzer() {
        final IPortletExecutionEventFactory events = mock(IPortletExecutionEventFactory.class);
        doAnswer(
                        invocation -> {
                            final PortletHungEvent event = mock(PortletHungEvent.class);
                            final IPortletExecutionWorker<?> worker = invocation.getArgument(2);
                            doAnswer(getWorker -> worker).when(event).getWorker();
                            hungWorkers.onApplicationEvent(event);
                            return null;
                        })
                .when(events)
                .publishPortletHungEvent(any(), any(), any());
        doAnswer(
                        invocation -> {
                            final PortletHungCompleteEvent event =
                                    mock(PortletHungCompleteEvent.class);
                            final IPortletExecutionWorker<?> worker = invocation.getArgument(1);
                            doAnswer(getWorker -> worker).when(event).getWorker();
                            hungWorkers.onApplicationEvent(event);
                            return null;
                        })
                .when(events)
                .publishPortletHungCompleteEvent(any(), any());
        return events;
    }

    /**
     * Publishes a portlet that does the same with every kind of request, in a window of its own.
     */
    IPortletWindowId portlet(String fname, Portlet portlet) throws Exception {
        final IPortletDescriptorKey descriptorKey = mock(IPortletDescriptorKey.class);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getFName()).thenReturn(fname);
        when(definition.getTitle(any(String.class))).thenReturn("Title of " + fname);
        when(definition.getActionTimeout()).thenReturn(null);
        when(definition.getEventTimeout()).thenReturn(null);
        when(definition.getRenderTimeout()).thenReturn(null);
        when(definition.getResourceTimeout()).thenReturn(null);
        when(definition.getLifecycleState()).thenReturn(PortletLifecycleState.PUBLISHED);
        when(definition.getPortletDescriptorKey()).thenReturn(descriptorKey);
        final IPortletEntityId entityId = mock(IPortletEntityId.class);
        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getPortletEntityId()).thenReturn(entityId);
        when(entity.getPortletDefinition()).thenReturn(definition);
        final IPortletWindowId windowId = mock(IPortletWindowId.class, "window of " + fname);
        final IPortletWindow window = mock(IPortletWindow.class);
        when(window.getPortletWindowId()).thenReturn(windowId);
        when(window.getPortletEntity()).thenReturn(entity);
        when(definition.getTimeout()).thenAnswer(invocation -> timeouts.get(windowId));
        bePatient(windowId);
        script(windowId, portlet);
        windows.put(windowId, window);
        return windowId;
    }

    /** Publishes a portlet that won't answer in the short time it gets. */
    IPortletWindowId portletThatIsLate(String fname, Portlet portlet) throws Exception {
        final IPortletWindowId windowId = portlet(fname, portlet);
        timeouts.put(windowId, TIMEOUT);
        return windowId;
    }

    /** Gives the portlet all the time it needs from now on. */
    void bePatient(IPortletWindowId windowId) {
        timeouts.put(windowId, (int) TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
    }

    /** Changes what the portlet of a window does. */
    void script(IPortletWindowId windowId, Portlet portlet) {
        portlets.put(windowId, portlet);
    }

    private void renderPortlets() throws Exception {
        doAnswer(
                        invocation -> {
                            final String markup =
                                    portlets.get(invocation.<IPortletWindowId>getArgument(0))
                                            .run(
                                                    invocation.getArgument(1),
                                                    invocation.getArgument(2));
                            final PortletOutputHandler output = invocation.getArgument(3);
                            output.getPrintWriter().write(markup);
                            return new PortletRenderResult("Dynamic title", null, 0, 1);
                        })
                .when(renderer)
                .doRenderMarkup(any(), any(), any(), any());
        doAnswer(this::run).when(renderer).doAction(any(), any(), any());
        doAnswer(this::run).when(renderer).doEvent(any(), any(), any(), any());
        doAnswer(this::run).when(renderer).doServeResource(any(), any(), any(), any());
    }

    private long run(InvocationOnMock invocation) throws Exception {
        portlets.get(invocation.<IPortletWindowId>getArgument(0))
                .run(invocation.getArgument(1), invocation.getArgument(2));
        return 1L;
    }

    IPortletDefinition definition(IPortletWindowId windowId) {
        return windowRegistry
                .getPortletWindow(null, windowId)
                .getPortletEntity()
                .getPortletDefinition();
    }

    /** A latch that opens at the end of the test at the latest, so no portlet outlives it. */
    CountDownLatch latch() {
        final CountDownLatch latch = new CountDownLatch(1);
        latches.add(latch);
        return latch;
    }

    /** Waits for the latch as a well-behaved portlet does: an interrupt ends it. */
    static String waitFor(CountDownLatch latch) throws InterruptedException {
        latch.await();
        return "waited";
    }

    /** Waits for the latch as a stuck portlet does: it ignores interrupts. */
    static String stuckUntil(CountDownLatch latch) {
        while (latch.getCount() > 0) {
            try {
                latch.await();
            } catch (InterruptedException e) {
                // Ignored, as a portlet does that swallows the exception and goes on
            }
        }
        return "came late";
    }

    /** Waits until something is true, without a fixed time. */
    static void until(String what, Callable<Boolean> condition) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
        while (!condition.call()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("Not in time: " + what);
            }
            Thread.sleep(1);
        }
    }

    /** One request of a user, for a page with some portlets on it. */
    final class Page {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();

        Page(IPortletWindowId... windowIds) {
            response.setLocale(Locale.US);
            // The portal starts all portlets of a page before it asks for the first output
            for (IPortletWindowId windowId : windowIds) {
                manager.startPortletRender(windowId, request, response);
            }
        }

        String title(IPortletWindowId windowId) {
            return manager.getPortletTitle(windowId, request, response);
        }

        String content(IPortletWindowId windowId) {
            return manager.getPortletOutput(windowId, request, response);
        }

        /** The request ends. */
        void end() throws Exception {
            manager.afterCompletion(request, response, null, null);
        }
    }

    @Override
    public void close() throws Exception {
        latches.forEach(CountDownLatch::countDown);
        pool.shutdownNow();
        if (!pool.awaitTermination(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
            throw new AssertionError("A portlet is still running");
        }
    }
}
