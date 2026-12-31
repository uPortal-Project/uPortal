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
package org.apereo.portal.portlet.session;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSession;
import org.apache.pluto.container.driver.PortletInvocationEvent;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;
import org.springframework.util.SerializationUtils;

public class PortletSessionExpirationManagerTest {

    private final PortletSessionExpirationManager manager = new PortletSessionExpirationManager();
    private final PortletSession portletSession = mock(PortletSession.class);
    private final MockHttpSession session = new MockHttpSession();

    @BeforeEach
    public void renderAPortletWithASession() {
        final PortletRequest portletRequest = mock(PortletRequest.class);
        when(portletRequest.getPortletSession(false)).thenReturn(portletSession);
        when(portletRequest.getContextPath()).thenReturn("/portlet");
        final MockHttpServletRequest portalRequest = new MockHttpServletRequest();
        portalRequest.setSession(session);
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getPortletHttpRequest(any())).thenReturn(portalRequest);
        manager.setPortalRequestUtils(portalRequestUtils);
        final PortletInvocationEvent event = mock(PortletInvocationEvent.class);
        when(event.getPortletRequest()).thenReturn(portletRequest);
        manager.onEnd(event);
    }

    @Test
    public void thePortletSessionsEndWithThePortalSession() {
        manager.onApplicationEvent(new HttpSessionDestroyedEvent(session));

        verify(portletSession).invalidate();
    }

    /** The event of Spring Session has the session as Redis stored it. */
    @Test
    public void aStoredSessionHasNoPortletSessions() {
        final String name = PortletSessionExpirationManager.PORTLET_SESSIONS_MAP;
        final Serializable stored =
                SerializationUtils.clone((Serializable) session.getAttribute(name));
        assertNotNull(stored);
        session.setAttribute(name, stored);

        manager.onApplicationEvent(new HttpSessionDestroyedEvent(session));

        verify(portletSession, never()).invalidate();
    }
}
