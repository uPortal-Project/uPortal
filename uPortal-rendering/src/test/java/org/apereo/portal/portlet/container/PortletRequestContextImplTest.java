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
package org.apereo.portal.portlet.container;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.apache.pluto.container.PortletContainer;
import org.apereo.portal.portlet.container.properties.IRequestPropertiesManager;
import org.apereo.portal.portlet.container.services.IPortletCookieService;
import org.apereo.portal.portlet.container.services.RequestAttributeService;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.url.IPortalRequestInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockSettings;

/**
 * Request attributes a portlet sets and removes (PLT.11.1.3). Pluto's PortletRequestImpl removes an
 * attribute by setting it to null; the name used to stay in getAttributeNames() (found by Pluto's
 * test suite, SimpleAttributeTest.checkEnumerateAttributes).
 */
public class PortletRequestContextImplTest {

    private PortletRequestContextImpl context;

    private Supplier<PortletRequestContextImpl> newContext;

    @BeforeEach
    public void setUp() {
        final MockSettings stub = withSettings().stubOnly();
        final IPortletWindow portletWindow = mock(IPortletWindow.class, stub);
        final IPortletWindowId windowId = mock(IPortletWindowId.class);
        when(portletWindow.getPortletWindowId()).thenReturn(windowId);
        final IPortalRequestInfo portalRequestInfo = mock(IPortalRequestInfo.class, stub);
        when(portalRequestInfo.getPortletRequestInfoMap()).thenReturn(Collections.emptyMap());
        final PortletContainer container = mock(PortletContainer.class);
        final HttpServletRequest request = mock(HttpServletRequest.class);
        final HttpServletResponse response = mock(HttpServletResponse.class);
        final IRequestPropertiesManager properties = mock(IRequestPropertiesManager.class);
        final IPortletCookieService cookies = mock(IPortletCookieService.class);
        final RequestAttributeService attributes = mock(RequestAttributeService.class);
        newContext =
                () ->
                        new PortletRequestContextImpl(
                                container,
                                portletWindow,
                                request,
                                response,
                                properties,
                                portalRequestInfo,
                                cookies,
                                attributes);
        context = newContext.get();
    }

    @Test
    public void setAttributesAreEnumerated() {
        context.setAttribute("a", "1");
        context.setAttribute("b", "2");
        assertEquals(List.of("a", "b"), Collections.list(context.getAttributeNames()));
        assertEquals("1", context.getAttribute("a"));
    }

    @Test
    public void removedAttributeIsNotEnumerated() {
        context.setAttribute("a", "1");
        context.setAttribute("b", "2");
        // PortletRequestImpl.removeAttribute("a")
        context.setAttribute("a", null);
        assertEquals(List.of("b"), Collections.list(context.getAttributeNames()));
        assertNull(context.getAttribute("a"));
    }

    @Test
    public void removingAnUnsetAttributeChangesNothing() {
        context.setAttribute("a", null);
        assertEquals(List.of(), Collections.list(context.getAttributeNames()));
    }

    /**
     * The search for people checks each of them in a thread of its own, and a bean with the scope
     * "request" is an attribute of the portlet's request. Two first attributes at the same moment
     * could hide those that came later. That was rare, so the test tries often.
     */
    @Test
    @Timeout(120)
    public void attributesFromTwoThreadsHideNoLaterOnes() throws Exception {
        final int requests = 20_000;
        final PortletRequestContextImpl[] contexts = new PortletRequestContextImpl[requests];
        Arrays.setAll(contexts, i -> newContext.get());
        final AtomicInteger arrived = new AtomicInteger();
        final ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            final List<Future<?>> done = new ArrayList<>();
            for (int thread = 0; thread < 2; thread++) {
                done.add(
                        threads.submit(
                                () -> {
                                    for (int i = 0; i < requests; i++) {
                                        arrived.incrementAndGet();
                                        for (int n = 1; arrived.get() < 2 * (i + 1); n++) {
                                            if (n % 1_000 == 0) {
                                                Thread.yield(); // With one processor
                                            }
                                        }
                                        contexts[i].setAttribute("scopedTarget.bean", "bean");
                                    }
                                    return null;
                                }));
            }
            for (final Future<?> each : done) {
                each.get();
            }
        } finally {
            threads.shutdownNow();
        }

        final List<String> names = new ArrayList<>(List.of("javax.portlet.request"));
        IntStream.range(0, 15).forEach(i -> names.add("attribute" + i));
        int incomplete = 0;
        for (final PortletRequestContextImpl each : contexts) {
            names.forEach(name -> each.setAttribute(name, name));
            if (!names.stream().allMatch(name -> name.equals(each.getAttribute(name)))) {
                incomplete++;
            }
        }
        assertEquals(0, incomplete, "requests that lost an attribute");
    }

    @Test
    public void anAttributeCanBeSetWhileTheNamesAreRead() {
        context.setAttribute("a", "1");
        final Enumeration<String> names = context.getAttributeNames();
        context.setAttribute("b", "2");
        assertEquals(List.of("a"), Collections.list(names));
    }
}
