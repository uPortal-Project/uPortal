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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import javax.portlet.ActionResponse;
import javax.portlet.PortletRequest;
import javax.portlet.PortletResponse;
import javax.portlet.RenderResponse;
import javax.portlet.ResourceRequest;
import javax.portlet.ResourceResponse;
import org.apache.pluto.container.impl.HttpServletPortletRequestWrapper;
import org.apache.pluto.container.impl.HttpServletPortletResponseWrapper;
import org.junit.jupiter.api.Test;

/**
 * The methods that Servlet 6.1 added keep the rules of the older ones: a servlet that a portlet
 * includes or forwards to works with the portlet's request and response, not with the portal's.
 */
public class ServletSixOneWrappersTest {

    private final HttpServletResponse portalResponse = mock(HttpServletResponse.class);

    @Test
    public void aRenderCannotRedirectThePortal() throws Exception {
        final RenderResponse response = mock(RenderResponse.class);

        redirect(wrapper(PortletRequest.RENDER_PHASE, response, false));

        verifyNoInteractions(portalResponse, response);
    }

    @Test
    public void anIncludedServletCannotRedirectAnAction() throws Exception {
        final ActionResponse response = mock(ActionResponse.class);

        redirect(wrapper(PortletRequest.ACTION_PHASE, response, true));

        verifyNoInteractions(portalResponse, response);
    }

    @Test
    public void aForwardedActionRedirectsThroughThePortlet() throws Exception {
        final ActionResponse response = mock(ActionResponse.class);

        redirect(wrapper(PortletRequest.ACTION_PHASE, response, false));

        verify(response).sendRedirect("/status");
        verify(response).sendRedirect("/buffer");
        verify(response).sendRedirect("/both");
        verifyNoInteractions(portalResponse);
    }

    private static void redirect(HttpServletResponse response) throws Exception {
        response.sendRedirect("/status", HttpServletResponse.SC_SEE_OTHER);
        response.sendRedirect("/buffer", false);
        response.sendRedirect("/both", HttpServletResponse.SC_SEE_OTHER, false);
    }

    @Test
    public void theCharsetIsThePortlets() {
        final ResourceResponse response = mock(ResourceResponse.class);

        wrapper(PortletRequest.RESOURCE_PHASE, response, true)
                .setCharacterEncoding(StandardCharsets.UTF_8);
        verifyNoInteractions(portalResponse, response);

        wrapper(PortletRequest.RESOURCE_PHASE, response, false)
                .setCharacterEncoding(StandardCharsets.UTF_8);
        verify(response).setCharacterEncoding("UTF-8");

        wrapper(PortletRequest.RESOURCE_PHASE, response, false)
                .setCharacterEncoding((Charset) null);
        verify(response).setCharacterEncoding(null);
        verifyNoInteractions(portalResponse);
    }

    @Test
    public void theCharsetOfTheRequestIsThePortlets() throws Exception {
        final HttpServletRequest portalRequest = mock(HttpServletRequest.class);
        final ResourceRequest request = mock(ResourceRequest.class);
        when(request.getAttribute(PortletRequest.LIFECYCLE_PHASE))
                .thenReturn(PortletRequest.RESOURCE_PHASE);

        new HttpServletPortletRequestWrapper(portalRequest, null, null, request, false, false)
                .setCharacterEncoding(StandardCharsets.UTF_8);

        verify(request).setCharacterEncoding("UTF-8");
        verify(portalRequest, never()).setCharacterEncoding(StandardCharsets.UTF_8);
    }

    private HttpServletPortletResponseWrapper wrapper(
            String phase, PortletResponse response, boolean included) {
        final PortletRequest request = mock(PortletRequest.class);
        when(request.getAttribute(PortletRequest.LIFECYCLE_PHASE)).thenReturn(phase);
        return new HttpServletPortletResponseWrapper(portalResponse, request, response, included);
    }
}
