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

import jakarta.servlet.ServletContext;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.apache.pluto.container.PortletContainerException;
import org.apache.pluto.container.driver.PortalDriverContainerServices;
import org.apache.pluto.container.om.portlet.InitParam;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDescriptorKey;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.context.ServletContextAware;
import org.springframework.web.util.UriUtils;

/**
 * Knows which of the portal's own portlets are admin pages.
 *
 * <p>An admin page replaces a portlet but keeps the portlet's name in {@code WEB-INF/portlet.xml},
 * so the portlet definitions, layouts and permissions of a site stay as they are. There the portlet
 * has an init parameter {@value #PAGE_INIT_PARAM} with the page's name. Each definition of the
 * portlet has the page at its own URL ({@link #getPath}).
 */
@Component
public class AdminPageRegistry implements ServletContextAware {

    private static final String ADMIN_PATH = "/admin/";

    /** The init parameter in {@code WEB-INF/portlet.xml} that makes a portlet an admin page. */
    public static final String PAGE_INIT_PARAM = "adminPage";

    private final PortalDriverContainerServices containerServices;

    // Set by Spring before first use (ServletContextAware)
    private @Nullable ServletContext servletContext;

    /** Portlet name to page, read on first use, because Pluto registers the portlets at startup. */
    private volatile @Nullable Map<String, String> pagesByPortletName;

    @Autowired
    public AdminPageRegistry(PortalDriverContainerServices containerServices) {
        this.containerServices = containerServices;
    }

    @Override
    public void setServletContext(ServletContext servletContext) {
        this.servletContext = servletContext;
    }

    /** The URL of a definition's page, relative to the portal's context path. */
    public static String getPath(IPortletDefinition portletDefinition) {
        return ADMIN_PATH
                + UriUtils.encodePathSegment(portletDefinition.getFName(), StandardCharsets.UTF_8);
    }

    /**
     * The page that the portlet definition leads to, such as {@code toggle-resources-aggregation},
     * or {@code null} when the definition is not an admin page.
     */
    public @Nullable String getPage(IPortletDefinition portletDefinition) {
        final IPortletDescriptorKey descriptor = portletDefinition.getPortletDescriptorKey();
        if (descriptor == null || !descriptor.isFrameworkPortlet()) {
            return null;
        }
        return getPagesByPortletName().get(descriptor.getPortletName());
    }

    private Map<String, String> getPagesByPortletName() {
        Map<String, String> result = pagesByPortletName;
        if (result == null) {
            result = readPages();
            pagesByPortletName = result;
        }
        return result;
    }

    private Map<String, String> readPages() {
        final ServletContext context = servletContext;
        if (context == null) {
            throw new IllegalStateException("No servlet context, so portlet.xml cannot be found");
        }
        final Map<String, String> result = new HashMap<>();
        try {
            for (final PortletDefinition portlet :
                    containerServices
                            .getPortletRegistryService()
                            .getPortletApplication(context.getContextPath())
                            .getPortlets()) {
                final InitParam page = portlet.getInitParam(PAGE_INIT_PARAM);
                if (page != null) {
                    result.put(portlet.getPortletName(), page.getParamValue());
                }
            }
        } catch (PortletContainerException e) {
            throw new IllegalStateException("The portal's own portlets are not registered", e);
        }
        return Collections.unmodifiableMap(result);
    }
}
