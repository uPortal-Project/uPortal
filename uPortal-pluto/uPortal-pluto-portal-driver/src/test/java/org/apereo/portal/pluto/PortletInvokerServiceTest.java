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
package org.apereo.portal.pluto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import javax.portlet.ActionRequest;
import javax.portlet.ActionResponse;
import javax.portlet.EventRequest;
import javax.portlet.EventResponse;
import javax.portlet.PortletException;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import javax.portlet.ResourceRequest;
import javax.portlet.ResourceResponse;
import javax.portlet.UnavailableException;
import org.apache.pluto.container.FilterManager;
import org.apache.pluto.container.PortletInvokerService;
import org.apache.pluto.container.PortletRequestContext;
import org.apache.pluto.container.PortletWindow;
import org.apache.pluto.container.driver.DriverPortletContext;
import org.apache.pluto.container.driver.PortletContextService;
import org.apache.pluto.container.om.portlet.PortletApplicationDefinition;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apache.pluto.driver.container.DefaultPortletInvokerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The portal calls a portlet through the servlet of its web application, and gets a portlet exception
 * for each servlet exception.
 */
public class PortletInvokerServiceTest {

    private final PortletContextService contextService = mock(PortletContextService.class);
    private final ServletContext servletContext = mock(ServletContext.class);
    private final RequestDispatcher dispatcher = mock(RequestDispatcher.class);
    private final PortletRequestContext context = mock(PortletRequestContext.class);
    private final HttpServletRequest servletRequest = mock(HttpServletRequest.class);
    private final HttpServletResponse servletResponse = mock(HttpServletResponse.class);
    private final FilterManager filterManager = mock(FilterManager.class);
    private final Map<String, Object> attributes = new HashMap<>();
    private final PortletInvokerService invoker = new DefaultPortletInvokerService(contextService);

    @BeforeEach
    public void setUp() throws Exception {
        final PortletWindow window = mock(PortletWindow.class);
        final PortletDefinition definition = mock(PortletDefinition.class);
        final PortletApplicationDefinition application = mock(PortletApplicationDefinition.class);
        final DriverPortletContext portletContext = mock(DriverPortletContext.class);
        when(context.getPortletWindow()).thenReturn(window);
        when(context.getContainerRequest()).thenReturn(servletRequest);
        when(context.getContainerResponse()).thenReturn(servletResponse);
        when(window.getPortletDefinition()).thenReturn(definition);
        when(definition.getPortletName()).thenReturn("news");
        when(definition.getApplication()).thenReturn(application);
        when(application.getName()).thenReturn("/NewsReaderPortlet");
        when(contextService.getPortletContext("/NewsReaderPortlet")).thenReturn(portletContext);
        when(portletContext.getServletContext()).thenReturn(servletContext);
        when(servletContext.getRequestDispatcher("/PlutoInvoker/news")).thenReturn(dispatcher);
        doAnswer(i -> attributes.put(i.getArgument(0), i.getArgument(1)))
                .when(servletRequest)
                .setAttribute(anyString(), any());
        doAnswer(i -> attributes.remove(i.<String>getArgument(0)))
                .when(servletRequest)
                .removeAttribute(anyString());
    }

    @Test
    public void rendersActionsAndEventsAreIncluded() throws Exception {
        final RenderRequest render = mock(RenderRequest.class);
        final RenderResponse rendered = mock(RenderResponse.class);
        final Map<String, Object> seen = new HashMap<>();
        doAnswer(
                        i -> {
                            seen.putAll(attributes);
                            return null;
                        })
                .when(dispatcher)
                .include(servletRequest, servletResponse);

        invoker.render(context, render, rendered, filterManager);

        assertEquals(PortletInvokerService.METHOD_RENDER, seen.get(PortletInvokerService.METHOD_ID));
        assertSame(render, seen.get(PortletInvokerService.PORTLET_REQUEST));
        assertSame(rendered, seen.get(PortletInvokerService.PORTLET_RESPONSE));
        assertSame(filterManager, seen.get(PortletInvokerService.FILTER_MANAGER));
        assertTrue(attributes.isEmpty(), "the attributes are gone afterward");

        invoker.action(
                context, mock(ActionRequest.class), mock(ActionResponse.class), filterManager);
        assertEquals(PortletInvokerService.METHOD_ACTION, seen.get(PortletInvokerService.METHOD_ID));
        invoker.event(context, mock(EventRequest.class), mock(EventResponse.class), filterManager);
        assertEquals(PortletInvokerService.METHOD_EVENT, seen.get(PortletInvokerService.METHOD_ID));
        verify(dispatcher, never()).forward(any(), any());
    }

    @Test
    public void aResourceIsForwarded() throws Exception {
        invoker.serveResource(
                context, mock(ResourceRequest.class), mock(ResourceResponse.class), filterManager);

        verify(dispatcher).forward(servletRequest, servletResponse);
        verify(dispatcher, never()).include(any(), any());
    }

    private <T extends Throwable> T renderFails(Class<T> type, Throwable thrown) throws Exception {
        doThrow(thrown).when(dispatcher).include(servletRequest, servletResponse);
        final T e =
                assertThrows(
                        type,
                        () ->
                                invoker.render(
                                        context,
                                        mock(RenderRequest.class),
                                        mock(RenderResponse.class),
                                        filterManager));
        assertTrue(attributes.isEmpty(), "the attributes are gone afterward");
        return e;
    }

    @Test
    public void anUnavailableServletIsAnUnavailablePortlet() throws Exception {
        final UnavailableException forAWhile =
                renderFails(
                        UnavailableException.class,
                        new jakarta.servlet.UnavailableException("starting", 7));
        assertFalse(forAWhile.isPermanent());
        assertEquals(7, forAWhile.getUnavailableSeconds());

        // For a servlet that is out of service for good, isPermanent() should be true (README.md)
        final UnavailableException forGood =
                renderFails(
                        UnavailableException.class,
                        new jakarta.servlet.UnavailableException("gone"));
        assertFalse(forGood.isPermanent());
        assertEquals(-1, forGood.getUnavailableSeconds());
    }

    @Test
    public void thePortletsOwnExceptionComesOut() throws Exception {
        final PortletException own = new PortletException("own");
        assertSame(own, renderFails(PortletException.class, new ServletException(own)));

        final IllegalStateException cause = new IllegalStateException("cause");
        assertSame(
                cause, renderFails(PortletException.class, new ServletException(cause)).getCause());

        final ServletException bare = new ServletException("bare");
        assertSame(bare, renderFails(PortletException.class, bare).getCause());
    }

    @Test
    public void aWebApplicationWithoutTheServletIsAPortletException() {
        when(servletContext.getRequestDispatcher(anyString())).thenReturn(null);

        final PortletException e =
                assertThrows(
                        PortletException.class,
                        () ->
                                invoker.render(
                                        context,
                                        mock(RenderRequest.class),
                                        mock(RenderResponse.class),
                                        filterManager));

        assertTrue(e.getMessage().contains("/PlutoInvoker/news"), e.getMessage());
        assertNull(e.getCause());
    }
}
