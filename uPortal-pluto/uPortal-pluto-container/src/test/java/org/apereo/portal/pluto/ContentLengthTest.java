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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletResponse;
import javax.portlet.PortletRequest;
import javax.portlet.ResourceResponse;
import org.apache.pluto.container.impl.HttpServletPortletResponseWrapper;
import org.junit.jupiter.api.Test;

/**
 * A servlet that a portlet includes or forwards to must not set the length of the portal's own
 * response, through either of the two methods.
 */
public class ContentLengthTest {

    private final HttpServletResponse portalResponse = mock(HttpServletResponse.class);
    private final ResourceResponse resourceResponse = mock(ResourceResponse.class);

    @Test
    public void anIncludedServletCannotSetIt() {
        final HttpServletPortletResponseWrapper wrapper = wrapper(true);
        wrapper.setContentLength(5);
        wrapper.setContentLengthLong(5L);
        verifyNoInteractions(portalResponse, resourceResponse);
    }

    @Test
    public void aForwardedResourceRequestSetsItOnThePortletResponse() {
        wrapper(false).setContentLengthLong(5L);
        verify(resourceResponse).setContentLength(5);
        verifyNoInteractions(portalResponse);
    }

    @Test
    public void aLengthOverAnIntIsLeftOut() {
        wrapper(false).setContentLengthLong(Integer.MAX_VALUE + 1L);
        verifyNoInteractions(portalResponse, resourceResponse);
    }

    private HttpServletPortletResponseWrapper wrapper(boolean included) {
        final PortletRequest request = mock(PortletRequest.class);
        when(request.getAttribute(PortletRequest.LIFECYCLE_PHASE))
                .thenReturn(PortletRequest.RESOURCE_PHASE);
        return new HttpServletPortletResponseWrapper(
                portalResponse, request, resourceResponse, included);
    }
}
