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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.portlet.PortletException;
import javax.portlet.PortletMode;
import org.apache.pluto.container.PortletContainer;
import org.apache.pluto.container.PortletContainerException;
import org.apache.pluto.container.PortletWindow;
import org.apereo.portal.AuthorizationException;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.events.IPortletExecutionEventFactory;
import org.apereo.portal.portlet.PortletDispatchException;
import org.apereo.portal.portlet.container.EventImpl;
import org.apereo.portal.portlet.container.cache.CacheState;
import org.apereo.portal.portlet.container.cache.CachedPortletData;
import org.apereo.portal.portlet.container.cache.CachedPortletResourceData;
import org.apereo.portal.portlet.container.cache.IPortletCacheControlService;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.url.ParameterMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * What the renderer does with a portlet that fails, and with one that the user may not use. The
 * tests go through every kind of request.
 */
public class PortletRendererFailureTest {

    private interface Call {
        void run() throws Exception;
    }

    private final PortletRendererImpl renderer = new PortletRendererImpl();
    private final PortletContainer container = mock(PortletContainer.class);
    private final IPortletExecutionEventFactory events = mock(IPortletExecutionEventFactory.class);
    private final IPortletCacheControlService cache = mock(IPortletCacheControlService.class);
    private final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    private final IPortletWindowId windowId = mock(IPortletWindowId.class);
    private final IPortletWindow window = mock(IPortletWindow.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    /** Each kind of request to a portlet, by its name in the messages. */
    private final Map<String, Call> requests = new LinkedHashMap<>();

    @BeforeEach
    public void setUp() throws Exception {
        final IPortletDefinitionId definitionId = mock(IPortletDefinitionId.class);
        when(definitionId.getStringId()).thenReturn("7");
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDefinitionId()).thenReturn(definitionId);
        when(definition.getFName()).thenReturn("news");
        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getPortletDefinition()).thenReturn(definition);
        when(window.getPortletWindowId()).thenReturn(windowId);
        when(window.getPortletEntity()).thenReturn(entity);
        when(window.getPlutoPortletWindow()).thenReturn(mock(PortletWindow.class));
        when(windowRegistry.getPortletWindow(any(), eq(windowId))).thenReturn(window);
        when(cache.getPortletRenderState(any(), any()))
                .thenReturn(
                        new CacheState<
                                CachedPortletData<PortletRenderResult>, PortletRenderResult>() {});
        when(cache.getPortletRenderHeaderState(any(), any()))
                .thenReturn(
                        new CacheState<
                                CachedPortletData<PortletRenderResult>, PortletRenderResult>() {});
        when(cache.getPortletResourceState(any(), any()))
                .thenReturn(new CacheState<CachedPortletResourceData<Long>, Long>() {});

        final EntityIdentifier identifier = new EntityIdentifier("student", IPerson.class);
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier()).thenReturn(identifier);
        when(person.getUserName()).thenReturn("student");
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any())).thenReturn(person);

        renderer.setPortletContainer(container);
        renderer.setPortalEventFactory(events);
        renderer.setPortletCacheControlService(cache);
        renderer.setPortletWindowRegistry(windowRegistry);
        renderer.setPersonManager(personManager);

        final RenderPortletOutputHandler output = new RenderPortletOutputHandler("UTF-8");
        requests.put("action", () -> renderer.doAction(windowId, request, response));
        requests.put(
                "event", () -> renderer.doEvent(windowId, request, response, new EventImpl(null)));
        requests.put(
                "renderMarkup", () -> renderer.doRenderMarkup(windowId, request, response, output));
        requests.put(
                "renderHeader", () -> renderer.doRenderHeader(windowId, request, response, output));
        requests.put(
                "serveResource",
                () ->
                        renderer.doServeResource(
                                windowId,
                                request,
                                response,
                                new ResourcePortletOutputHandler(response)));
    }

    @Test
    public void everyFailureNamesTheWindowAndKeepsTheCause() throws Exception {
        for (Exception cause :
                new Exception[] {
                    new PortletException("portlet"),
                    new PortletContainerException("container"),
                    new IOException("connection")
                }) {
            containerThrows(cause);
            for (Map.Entry<String, Call> kind : requests.entrySet()) {
                final PortletDispatchException e =
                        assertThrows(
                                PortletDispatchException.class,
                                () -> kind.getValue().run(),
                                kind.getKey());
                assertSame(cause, e.getCause(), kind.getKey());
                assertSame(window, e.getPortletWindow(), kind.getKey());
            }
        }
        // The statistics have only what a portlet finished
        verifyNoInteractions(events);
    }

    /** Runtime exceptions of the portlet keep their type for the error portlet. */
    @Test
    public void aRuntimeExceptionComesThrough() throws Exception {
        final RuntimeException cause = new IllegalArgumentException("broken");
        containerThrows(cause);
        for (Map.Entry<String, Call> kind : requests.entrySet()) {
            assertSame(
                    cause,
                    assertThrows(RuntimeException.class, () -> kind.getValue().run()),
                    kind.getKey());
        }
    }

    /** PLT.22.1: an action or an event makes the cached content old, also when it fails. */
    @Test
    public void anActionAndAnEventForgetTheCachedContentFirst() throws Exception {
        containerThrows(new PortletException("portlet"));

        assertThrows(PortletDispatchException.class, () -> requests.get("action").run());
        assertThrows(PortletDispatchException.class, () -> requests.get("event").run());

        final InOrder inOrder = inOrder(cache, container);
        inOrder.verify(cache).purgeCachedPortletData(windowId, request);
        inOrder.verify(container).doAction(any(), any(), any());
        inOrder.verify(cache).purgeCachedPortletData(windowId, request);
        inOrder.verify(container).doEvent(any(), any(), any(), any());
    }

    @Test
    public void aFailedPortletIsntCached() throws Exception {
        containerThrows(new PortletException("portlet"));

        assertThrows(PortletDispatchException.class, () -> requests.get("renderMarkup").run());
        assertThrows(PortletDispatchException.class, () -> requests.get("renderHeader").run());
        assertThrows(PortletDispatchException.class, () -> requests.get("serveResource").run());

        verify(cache, never()).cachePortletRenderOutput(any(), any(), any(), any());
        verify(cache, never()).cachePortletRenderHeaderOutput(any(), any(), any(), any());
        verify(cache, never()).cachePortletResourceOutput(any(), any(), any(), any());
    }

    @Test
    public void onlyWhoMayConfigureThePortletReachesItInConfigMode() throws Exception {
        when(window.getPortletMode()).thenReturn(IPortletRenderer.CONFIG);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        final AuthorizationServiceFacade authorization = mock(AuthorizationServiceFacade.class);
        when(authorization.newPrincipal(anyString(), any())).thenReturn(principal);
        try (MockedStatic<AuthorizationServiceFacade> facade =
                mockStatic(AuthorizationServiceFacade.class)) {
            facade.when(AuthorizationServiceFacade::instance).thenReturn(authorization);

            for (Map.Entry<String, Call> kind : requests.entrySet()) {
                final AuthorizationException e =
                        assertThrows(
                                AuthorizationException.class,
                                () -> kind.getValue().run(),
                                kind.getKey());
                assertTrue(e.getMessage().startsWith("student does not have"), e.getMessage());
            }
            verifyNoInteractions(container);

            when(principal.canConfigure("7")).thenReturn(true);
            containerThrows(new PortletException("reached"));
            for (Map.Entry<String, Call> kind : requests.entrySet()) {
                assertThrows(
                        PortletDispatchException.class, () -> kind.getValue().run(), kind.getKey());
            }
        }
    }

    /** The way out of a portlet that is stuck in a mode or in its session. */
    @Test
    public void aResetTakesThePortletBackToItsFirstView() throws Exception {
        when(window.getPortletMode()).thenReturn(IPortletRenderer.CONFIG);

        renderer.doReset(windowId, request, response);

        verify(window).setPortletMode(PortletMode.VIEW);
        verify(window).setRenderParameters(new ParameterMap());
        verify(window).setExpirationCache(null);
        verify(container).doAdmin(any(), any(), any());
    }

    @Test
    public void aResetOfAPortletThatIsGoneDoesNothing() {
        renderer.doReset(mock(IPortletWindowId.class), request, response);

        verifyNoInteractions(container);
    }

    @Test
    public void aResetThatFailsNamesTheWindow() throws Exception {
        for (Exception cause :
                new Exception[] {
                    new PortletException("portlet"),
                    new PortletContainerException("container"),
                    new IOException("connection")
                }) {
            doThrow(cause).when(container).doAdmin(any(), any(), any());

            final PortletDispatchException e =
                    assertThrows(
                            PortletDispatchException.class,
                            () -> renderer.doReset(windowId, request, response));

            assertSame(cause, e.getCause());
        }
    }

    @Test
    public void theTitleTheLinkAndTheCountComeFromThePortlet() {
        assertResult(null, null, 0);

        request.setAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_TITLE, "3 new messages");
        request.setAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_LINK, "/mail");
        request.setAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_NEW_ITEM_COUNT, "3");
        assertResult("3 new messages", "/mail", 3);

        request.setAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_NEW_ITEM_COUNT, "three");
        assertResult("3 new messages", "/mail", 0);
    }

    private void assertResult(String title, String link, int count) {
        final PortletRenderResult result = renderer.constructPortletRenderResult(request, 5);
        assertEquals(title, result.getTitle());
        assertEquals(link, result.getExternalLink());
        assertEquals(count, result.getNewItemCount());
        assertEquals(5, result.getRenderTime());
    }

    private void containerThrows(Exception cause) throws Exception {
        doThrow(cause).when(container).doAction(any(), any(), any());
        doThrow(cause).when(container).doEvent(any(), any(), any(), any());
        doThrow(cause).when(container).doRender(any(), any(), any());
        doThrow(cause).when(container).doServeResource(any(), any(), any());
    }
}
