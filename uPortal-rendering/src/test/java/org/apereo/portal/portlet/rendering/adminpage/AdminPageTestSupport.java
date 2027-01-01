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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Locale;
import org.apache.pluto.container.driver.PortalDriverContainerServices;
import org.apache.pluto.container.driver.PortletRegistryService;
import org.apache.pluto.container.om.portlet.PortletApplicationDefinition;
import org.apache.pluto.container.om.portlet.impl.PortletAppType;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDescriptorKey;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.springframework.mock.web.MockServletContext;

/**
 * A portal whose own portlets are the admin page {@code Demo} and the portlet {@code Other}. Their
 * definitions have the fnames {@code my-demo} and {@code my-other}.
 */
final class AdminPageTestSupport {

    static final String PAGE = "demo-page";

    private AdminPageTestSupport() {}

    static AdminPageRegistry registry() throws Exception {
        final PortletApplicationDefinition portlets = new PortletAppType();
        for (final String name : Arrays.asList("Demo", "Other")) {
            portlets.addPortlet(name);
        }
        portlets.getPortlet("Demo")
                .addInitParam(AdminPageRegistry.PAGE_INIT_PARAM)
                .setParamValue(PAGE);
        final PortletRegistryService registryService = mock(PortletRegistryService.class);
        when(registryService.getPortletApplication("/uPortal")).thenReturn(portlets);
        final PortalDriverContainerServices services = mock(PortalDriverContainerServices.class);
        when(services.getPortletRegistryService()).thenReturn(registryService);

        final MockServletContext servletContext = new MockServletContext();
        servletContext.setContextPath("/uPortal");
        final AdminPageRegistry registry = new AdminPageRegistry(services);
        registry.setServletContext(servletContext);
        return registry;
    }

    static IPortletDefinition definition(String portletName, boolean framework) {
        final IPortletDescriptorKey key = mock(IPortletDescriptorKey.class);
        when(key.getPortletName()).thenReturn(portletName);
        when(key.isFrameworkPortlet()).thenReturn(framework);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getPortletDescriptorKey()).thenReturn(key);
        when(definition.getFName()).thenReturn("my-" + portletName.toLowerCase(Locale.ROOT));
        when(definition.getTitle("es")).thenReturn("Tom & Jerry");
        return definition;
    }

    static IPortletWindow window(String portletName) {
        final IPortletDefinition definition = definition(portletName, true);
        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getPortletDefinition()).thenReturn(definition);
        final IPortletWindow window = mock(IPortletWindow.class);
        when(window.getPortletEntity()).thenReturn(entity);
        return window;
    }
}
