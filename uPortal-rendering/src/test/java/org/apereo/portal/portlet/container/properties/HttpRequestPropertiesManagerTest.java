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
package org.apereo.portal.portlet.container.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.google.common.collect.ImmutableMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.utils.MultivaluedMapPopulator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** */
public class HttpRequestPropertiesManagerTest {
    private HttpRequestPropertiesManager httpRequestPropertiesManager;

    @BeforeEach
    public void setUp() throws Exception {
        this.httpRequestPropertiesManager = new HttpRequestPropertiesManager();
    }

    @AfterEach
    public void tearDown() throws Exception {
        this.httpRequestPropertiesManager = null;
    }

    @Test
    public void testGetRequestProperties() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("1.2.3.4");
        request.setMethod("POST");

        final IPortletWindow portletWindow = mock(IPortletWindow.class);

        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortalRequest(request)).thenReturn(request);

        this.httpRequestPropertiesManager.setPortalRequestUtils(portalRequestUtils);

        final MultivaluedMapPopulator<String, String> populator =
                new MultivaluedMapPopulator<String, String>();
        this.httpRequestPropertiesManager.populateRequestProperties(
                request, portletWindow, populator);

        final Map<String, List<String>> properties = populator.getMap();

        assertNotNull(properties, "properties Map should not be null");

        final Map<String, List<String>> expected =
                ImmutableMap.of(
                        "REMOTE_ADDR", Collections.singletonList("1.2.3.4"),
                        "REQUEST_METHOD", Collections.singletonList("POST"),
                        "REMOTE_HOST", Collections.singletonList("localhost"));

        assertEquals(expected, properties);

        verify(portalRequestUtils).getOriginalPortalRequest(request);
        verifyNoMoreInteractions(portletWindow, portalRequestUtils);
    }
}
