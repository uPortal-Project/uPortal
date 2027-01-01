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

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apereo.portal.url.PortalHttpServletFactoryService;
import org.apereo.portal.url.PortalHttpServletFactoryService.RequestAndResponseWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Wraps a request that the admin servlet forwards to the rendering servlet, as {@code
 * UrlCanonicalizingFilter} does for a request from the browser. {@code PortalController} is mapped
 * by headers that only the wrapped request has. The forwarded URL isn't checked against the
 * canonical one, because a redirect there would lose the page's content.
 */
@Component
public class AdminPageForwardFilter extends OncePerRequestFilter {

    private final PortalHttpServletFactoryService servletFactoryService;

    @Autowired
    public AdminPageForwardFilter(PortalHttpServletFactoryService servletFactoryService) {
        this.servletFactoryService = servletFactoryService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        final RequestAndResponseWrapper wrapper =
                servletFactoryService.createRequestAndResponseWrapper(request, response);
        filterChain.doFilter(wrapper.getRequest(), wrapper.getResponse());
    }
}
