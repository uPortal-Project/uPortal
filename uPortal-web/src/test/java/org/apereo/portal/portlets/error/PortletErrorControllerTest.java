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
package org.apereo.portal.portlets.error;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.sql.SQLException;
import javax.portlet.ActionRequest;
import javax.portlet.ActionResponse;
import javax.portlet.RenderRequest;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.portlet.rendering.IPortletRenderer;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.url.IPortalUrlBuilder;
import org.apereo.portal.url.IPortalUrlProvider;
import org.apereo.portal.url.UrlType;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.ui.ModelMap;

/** What takes the place of a portlet that failed, for a user and for an administrator. */
public class PortletErrorControllerTest {

    private final PortletErrorController controller = new PortletErrorController();
    private final IPortletRenderer renderer = mock(IPortletRenderer.class);
    private final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final HttpServletRequest httpRequest = mock(HttpServletRequest.class);
    private final HttpServletResponse httpResponse = mock(HttpServletResponse.class);
    private final IPortletWindowId failedWindowId = mock(IPortletWindowId.class);
    private final IPortletDefinition failedPortlet = mock(IPortletDefinition.class);
    private final RenderRequest request = mock(RenderRequest.class);
    private final ModelMap model = new ModelMap();
    private MockedStatic<AuthorizationServiceFacade> facade;

    @BeforeEach
    public void setUp() {
        final IPortalRequestUtils requestUtils = mock(IPortalRequestUtils.class);
        when(requestUtils.getPortletHttpRequest(any())).thenReturn(httpRequest);
        when(requestUtils.getOriginalPortalResponse(any(ActionRequest.class)))
                .thenReturn(httpResponse);

        final EntityIdentifier identifier = new EntityIdentifier("someone", IPerson.class);
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier()).thenReturn(identifier);
        final IUserInstance userInstance = mock(IUserInstance.class);
        when(userInstance.getPerson()).thenReturn(person);
        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        when(userInstanceManager.getUserInstance(httpRequest)).thenReturn(userInstance);

        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getPortletDefinition()).thenReturn(failedPortlet);
        final IPortletWindow window = mock(IPortletWindow.class);
        when(window.getPortletEntity()).thenReturn(entity);
        when(windowRegistry.getPortletWindow(httpRequest, failedWindowId)).thenReturn(window);
        when(windowRegistry.getPortletWindowId(httpRequest, "failed")).thenReturn(failedWindowId);

        final IPortalUrlBuilder url = mock(IPortalUrlBuilder.class);
        when(url.getUrlString()).thenReturn("/uPortal/p/news");
        final IPortalUrlProvider urlProvider = mock(IPortalUrlProvider.class);
        when(urlProvider.getPortalUrlBuilderByPortletWindow(
                        httpRequest, failedWindowId, UrlType.RENDER))
                .thenReturn(url);

        controller.setPortalRequestUtils(requestUtils);
        controller.setUserInstanceManager(userInstanceManager);
        controller.setPortletWindowRegistry(windowRegistry);
        controller.setPortalUrlProvider(urlProvider);
        controller.setPortletRenderer(renderer);

        final AuthorizationServiceFacade authorization = mock(AuthorizationServiceFacade.class);
        when(authorization.newPrincipal(anyString(), any())).thenReturn(principal);
        facade = mockStatic(AuthorizationServiceFacade.class);
        facade.when(AuthorizationServiceFacade::instance).thenReturn(authorization);

        when(request.getAttribute(
                        PortletErrorController.REQUEST_ATTRIBUTE__CURRENT_FAILED_PORTLET_WINDOW_ID))
                .thenReturn(failedWindowId);
        failsWith(new IllegalStateException("outer", new IllegalArgumentException("inner")));
    }

    @AfterEach
    public void tearDown() {
        facade.close();
    }

    @Test
    public void aUserGetsAPlainMessageForTheRightPortlet() {
        assertEquals("/jsp/PortletError/generic", controller.renderError(request, null, model));

        assertEquals(failedWindowId, model.get("portletWindowId"));
        assertFalse(model.containsAttribute("stackTrace"));
        assertFalse(model.containsAttribute("channelDefinition"));
        assertFalse(model.containsAttribute("adminRetryUrl"));
    }

    @Test
    public void whoMaySeeDetailsGetsTheStackTraceAndARetry() {
        when(principal.hasPermission(
                        IPermission.ERROR_PORTLET,
                        IPermission.VIEW_ACTIVITY,
                        IPermission.DETAILS_TARGET))
                .thenReturn(true);

        assertEquals("/jsp/PortletError/detailed", controller.renderError(request, null, model));

        assertEquals(failedPortlet, model.get("channelDefinition"));
        assertEquals("/uPortal/p/news", model.get("adminRetryUrl"));
        assertEquals("IllegalArgumentException: inner", model.get("rootCauseMessage"));
        final String stackTrace = (String) model.get("stackTrace");
        assertTrue(stackTrace.contains("IllegalStateException: outer"), stackTrace);
        assertTrue(stackTrace.contains("Caused by"), stackTrace);
    }

    @Test
    public void theNextExceptionOfTheDatabaseIsTheRootCause() {
        final SQLException batch = new SQLException("batch failed", new RuntimeException("driver"));
        batch.setNextException(new SQLException("duplicate key"));
        failsWith(new IllegalStateException("outer", batch));

        controller.renderError(request, null, model);

        assertEquals("SQLException: duplicate key", model.get("rootCauseMessage"));
    }

    @Test
    public void aFailureWithoutAnExceptionHasAnEmptyRootCause() {
        failsWith(null);

        controller.renderError(request, null, model);

        assertEquals("", model.get("rootCauseMessage"));
    }

    @Test
    public void everybodyGetsTheSameMaintenanceMessage() {
        failsWith(new MaintenanceModeException("Back at noon"));

        assertEquals("/jsp/PortletError/maintenance", controller.renderError(request, null, model));

        assertEquals("Back at noon", model.get("customMaintenanceMessage"));
        verifyNoInteractions(principal);
    }

    @Test
    public void maintenanceNeedsNoMessage() {
        failsWith(new MaintenanceModeException());

        assertEquals("/jsp/PortletError/maintenance", controller.renderError(request, null, model));

        assertNull(model.get("customMaintenanceMessage"));
    }

    @Test
    public void aResetEndsAtThePortletItself() throws Exception {
        final ActionRequest action = mock(ActionRequest.class);
        when(action.getParameter("failedPortletWindowId")).thenReturn("failed");
        final ActionResponse answer = mock(ActionResponse.class);

        controller.executeReset(action, answer);

        final InOrder inOrder = inOrder(renderer, answer);
        inOrder.verify(renderer).doReset(failedWindowId, httpRequest, httpResponse);
        inOrder.verify(answer).sendRedirect("/uPortal/p/news");
    }

    @Test
    public void aResetWithoutAPortletDoesNothing() throws Exception {
        final ActionResponse answer = mock(ActionResponse.class);

        controller.executeReset(mock(ActionRequest.class), answer);

        verifyNoInteractions(renderer, answer);
    }

    private void failsWith(Exception cause) {
        when(request.getAttribute(
                        PortletErrorController.REQUEST_ATTRIBUTE__CURRENT_EXCEPTION_CAUSE))
                .thenReturn(cause);
    }
}
