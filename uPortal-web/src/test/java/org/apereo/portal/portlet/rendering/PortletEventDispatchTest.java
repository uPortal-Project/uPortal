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

import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.TIMEOUT;
import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.stuckUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.portlet.Event;
import javax.xml.namespace.QName;
import org.apereo.portal.portlet.container.EventImpl;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The events that portlets send each other during an action. */
public class PortletEventDispatchTest {

    private interface Receiver {
        void receive(String event) throws Exception;
    }

    private final PortletEventQueue queue = new PortletEventQueue();

    /** Which windows get an event, by its name. The part of the name up to the dot counts. */
    private final Map<String, List<IPortletWindowId>> routes = new HashMap<>();

    /** What the portlets did, in order. */
    private final List<String> log = new CopyOnWriteArrayList<>();

    private PortletExecutionFixture portal;

    @BeforeEach
    public void setUp() throws Exception {
        portal = new PortletExecutionFixture(100);
        when(portal.eventCoordination.getPortletEventQueue(any())).thenReturn(queue);
        doAnswer(
                        invocation -> {
                            QueuedEvent event;
                            while ((event = queue.getUnresolvedEvents().poll()) != null) {
                                final String name = event.getEvent().getName();
                                for (IPortletWindowId target :
                                        routes.get(name.substring(0, name.indexOf('.')))) {
                                    queue.offerEvent(target, event);
                                }
                            }
                            return null;
                        })
                .when(portal.eventCoordination)
                .resolvePortletEvents(any(), any());
    }

    @AfterEach
    public void tearDown() throws Exception {
        portal.close();
    }

    @Test
    public void anEventCanCauseAnother() throws Exception {
        receiver("to", event -> send("sent.on"));
        receiver("sent", event -> {});

        action("to.first");

        assertEquals(Arrays.asList("to.first", "sent.on"), log);
    }

    @Test
    public void allReceiversGetTheEvent() throws Exception {
        final IPortletWindowId one = receiver("one", event -> {});
        final IPortletWindowId other = receiver("other", event -> {});
        routes.put("all", Arrays.asList(one, other));

        action("all.receivers");

        assertEquals(Arrays.asList("all.receivers", "all.receivers"), log);
    }

    @Test
    public void aWindowGetsItsEventsInOrder() throws Exception {
        receiver("to", event -> {});

        action("to.1", "to.2", "to.3", "to.4", "to.5");

        assertEquals(Arrays.asList("to.1", "to.2", "to.3", "to.4", "to.5"), log);
    }

    /** PLT.15.2.5: the events of a window wait for each other, and not for other windows. */
    @Test
    public void aWindowGetsItsNextEventWhenItIsDoneWithTheFirst() throws Exception {
        final CountDownLatch second = new CountDownLatch(1);
        final AtomicBoolean twoAtATime = new AtomicBoolean();
        receiver(
                "to",
                event -> {
                    if (event.equals("to.2")) {
                        second.countDown();
                    } else {
                        // The others are done in this time, so the portal looks for more to do
                        twoAtATime.set(second.await(TIMEOUT / 2, TimeUnit.MILLISECONDS));
                    }
                });
        for (int i = 0; i < 10; i++) {
            receiver("other" + i, event -> {});
            send("other" + i + ".1");
        }

        action("to.1", "to.2");

        assertFalse(twoAtATime.get());
        assertEquals(12, log.size());
    }

    @Test
    public void aReceiverThatFailsDoesntStopTheOthers() throws Exception {
        final IPortletWindowId broken =
                receiver(
                        "broken",
                        event -> {
                            throw new IllegalArgumentException("broken");
                        });
        final IPortletWindowId other = receiver("other", event -> {});
        routes.put("all", Arrays.asList(broken, other));

        action("all.1", "broken.2", "other.3");

        assertEquals(4, log.size());
        assertEquals(2, Collections.frequency(log, "all.1"));
        assertEquals(1, Collections.frequency(log, "broken.2"));
        assertEquals(1, Collections.frequency(log, "other.3"));
    }

    @Test
    public void aReceiverThatIsStuckDoesntStopTheOthers() throws Exception {
        final CountDownLatch end = portal.latch();
        final IPortletWindowId stuck = receiver("stuck", event -> stuckUntil(end));
        when(portal.definition(stuck).getTimeout()).thenReturn(TIMEOUT);
        final IPortletWindowId other = receiver("other", event -> {});
        routes.put("all", Arrays.asList(stuck, other));

        // The action returns, and the browser gets its answer
        action("all.1", "other.2");

        assertEquals(2, Collections.frequency(log, "all.1"));
        assertEquals(1, Collections.frequency(log, "other.2"));
        assertEquals(
                Collections.singletonMap("stuck", 1), portal.hungWorkers.getHungPortletCounts());
    }

    @Test
    public void portletsThatAnswerEachOtherForEverAreStopped() throws Exception {
        portal.manager.setMaxEventIterations(10);
        receiver("ping", event -> send("pong.x"));
        receiver("pong", event -> send("ping.x"));

        action("ping.x");

        assertEquals(10, log.size());
    }

    @Test
    public void aPortletThatMayNotSendEventsSendsNone() throws Exception {
        final IPortletWindowId source = portal.portlet("source", (request, response) -> null);
        final IPortletDefinitionParameter disabled = mock(IPortletDefinitionParameter.class);
        when(disabled.getValue()).thenReturn("true");
        when(portal.definition(source)
                        .getParameter(PortletExecutionManager.DISABLE_PORTLET_EVENTS_PARAMETER))
                .thenReturn(disabled);
        receiver("to", event -> {});
        send("to.nobody");

        portal.manager.doPortletAction(
                source, new MockHttpServletRequest(), new MockHttpServletResponse());

        assertEquals(Collections.emptyList(), log);
        verify(portal.eventCoordination, never()).resolvePortletEvents(any(), any());
    }

    /** A portlet that gets the events of its name. */
    private IPortletWindowId receiver(String name, Receiver receiver) throws Exception {
        final IPortletWindowId windowId = portal.portlet(name, (request, response) -> null);
        routes.put(name, Collections.singletonList(windowId));
        doAnswer(
                        invocation -> {
                            final Event event = invocation.getArgument(3);
                            log.add(event.getName());
                            receiver.receive(event.getName());
                            return 1L;
                        })
                .when(portal.renderer)
                .doEvent(eq(windowId), any(), any(), any());
        return windowId;
    }

    private void send(String... names) {
        for (String name : names) {
            queue.addEvents(
                    Collections.singletonList(
                            new QueuedEvent(null, new EventImpl(new QName(name)))));
        }
    }

    /** An action of a portlet that sends these events. */
    private void action(String... names) throws Exception {
        final IPortletWindowId source =
                portal.portlet(
                        "source",
                        (request, response) -> {
                            send(names);
                            return null;
                        });
        portal.manager.doPortletAction(
                source, new MockHttpServletRequest(), new MockHttpServletResponse());
    }
}
