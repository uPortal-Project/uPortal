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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import javax.portlet.WindowState;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.url.IPortalRequestInfo;
import org.apereo.portal.url.IPortletRequestInfo;
import org.apereo.portal.url.IUrlSyntaxProvider;
import org.apereo.portal.url.UrlType;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Sends the portal's own URLs of a channel, such as {@code /p/toggle-resources-aggregation}, to the
 * admin page behind the channel. Permalinks, favorites, search results and bookmarks made before
 * the portlet became a page go on working that way.
 *
 * <p>A user without permission never gets here, because the portal already sends them elsewhere. A
 * URL that asks for the normal or minimized window state keeps the tab it points at. An action,
 * such as a form that was open while the portal was upgraded, does nothing but lead to the page.
 */
@Component
public class AdminPagePermalinkInterceptor implements HandlerInterceptor {

    private final AdminPageRegistry adminPageRegistry;
    private final IUrlSyntaxProvider urlSyntaxProvider;
    private final IPortletWindowRegistry portletWindowRegistry;

    @Autowired
    public AdminPagePermalinkInterceptor(
            AdminPageRegistry adminPageRegistry,
            IUrlSyntaxProvider urlSyntaxProvider,
            IPortletWindowRegistry portletWindowRegistry) {
        this.adminPageRegistry = adminPageRegistry;
        this.urlSyntaxProvider = urlSyntaxProvider;
        this.portletWindowRegistry = portletWindowRegistry;
    }

    @Override
    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "The target is a page of this portal, for a published fname")
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // A forward is the admin servlet asking for the portal page around its content
        if (request.getDispatcherType() == DispatcherType.FORWARD) {
            return true;
        }
        final IPortletDefinition definition = getTargetedDefinition(request);
        if (definition == null || adminPageRegistry.getPage(definition) == null) {
            return true;
        }
        response.sendRedirect(request.getContextPath() + AdminPageRegistry.getPath(definition));
        return false;
    }

    private @Nullable IPortletDefinition getTargetedDefinition(HttpServletRequest request) {
        final IPortalRequestInfo portalRequest = urlSyntaxProvider.getPortalRequestInfo(request);
        final IPortletRequestInfo portletRequest = portalRequest.getTargetedPortletRequestInfo();
        if (portletRequest == null || portalRequest.getUrlType() == UrlType.RESOURCE) {
            return null;
        }
        final WindowState windowState = portletRequest.getWindowState();
        if (portalRequest.getUrlType() == UrlType.RENDER
                && (WindowState.NORMAL.equals(windowState)
                        || WindowState.MINIMIZED.equals(windowState))) {
            return null;
        }
        final IPortletWindow portletWindow =
                portletWindowRegistry.getPortletWindow(
                        request, portletRequest.getPortletWindowId());
        return portletWindow != null
                ? portletWindow.getPortletEntity().getPortletDefinition()
                : null;
    }
}
