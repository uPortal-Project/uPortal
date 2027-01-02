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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.portlet.PortletRequest;
import org.apache.pluto.container.PortletRequestContext;
import org.apache.pluto.container.PortletResponseContext;
import org.apache.pluto.container.impl.PortletRequestImpl;
import org.junit.jupiter.api.Test;

/** uPortal has no CC/PP support. A portlet that asks for the profile gets null and no error. */
public class CcppProfileTest {

    @Test
    public void theProfileIsNull() {
        final PortletRequestContext context = mock(PortletRequestContext.class, RETURNS_DEEP_STUBS);
        when(context.getAttribute(anyString())).thenReturn("from the servlet request");
        final PortletRequest request =
                new PortletRequestImpl(
                        context,
                        mock(PortletResponseContext.class),
                        PortletRequest.RENDER_PHASE) {};

        assertNull(request.getAttribute(PortletRequest.CCPP_PROFILE));
        assertEquals("from the servlet request", request.getAttribute("another"));
    }
}
