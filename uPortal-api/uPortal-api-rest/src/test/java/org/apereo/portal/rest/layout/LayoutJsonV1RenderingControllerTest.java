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
package org.apereo.portal.rest.layout;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apereo.portal.layout.IStylesheetUserPreferencesService;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.rendering.IPortalRenderingPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

public class LayoutJsonV1RenderingControllerTest {
    @InjectMocks LayoutJsonV1RenderingController controller;
    @Mock private HttpServletRequest req;
    @Mock private HttpServletResponse res;
    @Mock private IPortalRenderingPipeline portalRenderingPipeline;
    @Mock private IPortletWindowRegistry portletWindowRegistry;
    @Mock private IStylesheetUserPreferencesService stylesheetUserPrefService;

    @BeforeEach
    public void setup() {
        controller = new LayoutJsonV1RenderingController();
        MockitoAnnotations.initMocks(this);
    }

    @Test
    public void testRenderRequest() throws IOException, ServletException {
        controller.v1RenderRequest(req, res);
        // Both have to be in the default data, or the address answers 500
        Mockito.verify(stylesheetUserPrefService)
                .setStructureStylesheetOverride(req, "DLMTabsColumnsJS");
        Mockito.verify(stylesheetUserPrefService).setThemeStyleSheetOverride(req, "JsonLayout");
        Mockito.verify(portletWindowRegistry).disablePersistentWindowStates(req);
        Mockito.verify(portalRenderingPipeline).renderState(req, res);
    }
}
