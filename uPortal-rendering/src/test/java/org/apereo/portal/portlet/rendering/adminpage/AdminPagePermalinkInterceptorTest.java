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
package org.apereo.portal.portlet.rendering.adminpage;

import static org.apereo.portal.portlet.rendering.adminpage.AdminPageTestSupport.window;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.DispatcherType;
import javax.portlet.WindowState;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.url.IPortalRequestInfo;
import org.apereo.portal.url.IPortletRequestInfo;
import org.apereo.portal.url.IUrlSyntaxProvider;
import org.apereo.portal.url.UrlType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class AdminPagePermalinkInterceptorTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final IPortalRequestInfo portalRequest = mock(IPortalRequestInfo.class);
    private final IPortletRequestInfo portletRequest = mock(IPortletRequestInfo.class);
    private final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    private final IPortletWindowId windowId = mock(IPortletWindowId.class);
    private AdminPagePermalinkInterceptor interceptor;

    @BeforeEach
    public void setUp() throws Exception {
        request.setContextPath("/uPortal");
        final IUrlSyntaxProvider urlSyntaxProvider = mock(IUrlSyntaxProvider.class);
        when(urlSyntaxProvider.getPortalRequestInfo(request)).thenReturn(portalRequest);
        when(portalRequest.getUrlType()).thenReturn(UrlType.RENDER);
        when(portalRequest.getTargetedPortletRequestInfo()).thenReturn(portletRequest);
        when(portletRequest.getPortletWindowId()).thenReturn(windowId);
        when(portletRequest.getWindowState()).thenReturn(WindowState.MAXIMIZED);
        target("Demo");
        interceptor =
                new AdminPagePermalinkInterceptor(
                        AdminPageTestSupport.registry(), urlSyntaxProvider, windowRegistry);
    }

    private void target(String portletName) {
        final IPortletWindow window = window(portletName);
        when(windowRegistry.getPortletWindow(request, windowId)).thenReturn(window);
    }

    private void assertPassesOn() throws Exception {
        assertTrue(interceptor.preHandle(request, response, this));
        assertNull(response.getRedirectedUrl());
    }

    @Test
    public void sendsTheMaximizedChannelToItsPage() throws Exception {
        assertFalse(interceptor.preHandle(request, response, this));
        assertEquals("/uPortal/admin/my-demo", response.getRedirectedUrl());
    }

    @Test
    public void sendsAUrlWithoutAWindowStateToThePage() throws Exception {
        when(portletRequest.getWindowState()).thenReturn(null);

        assertFalse(interceptor.preHandle(request, response, this));
        assertEquals("/uPortal/admin/my-demo", response.getRedirectedUrl());
    }

    @Test
    public void keepsTheTabWhenTheChannelIsNormalOrMinimized() throws Exception {
        when(portletRequest.getWindowState()).thenReturn(WindowState.NORMAL);
        assertPassesOn();
        when(portletRequest.getWindowState()).thenReturn(WindowState.MINIMIZED);
        assertPassesOn();
    }

    @Test
    public void sendsAnActionToThePageFromEveryWindowState() throws Exception {
        request.setMethod("POST");
        when(portalRequest.getUrlType()).thenReturn(UrlType.ACTION);
        when(portletRequest.getWindowState()).thenReturn(WindowState.NORMAL);

        assertFalse(interceptor.preHandle(request, response, this));
        assertEquals("/uPortal/admin/my-demo", response.getRedirectedUrl());
    }

    @Test
    public void rendersThePortalPageForTheAdminServlet() throws Exception {
        request.setDispatcherType(DispatcherType.FORWARD);
        assertPassesOn();
    }

    @Test
    public void leavesOtherRequestsAlone() throws Exception {
        target("Other");
        assertPassesOn();
        target("Demo");
        when(portalRequest.getUrlType()).thenReturn(UrlType.RESOURCE);
        assertPassesOn();
        when(portalRequest.getTargetedPortletRequestInfo()).thenReturn(null);
        assertPassesOn();
    }
}
