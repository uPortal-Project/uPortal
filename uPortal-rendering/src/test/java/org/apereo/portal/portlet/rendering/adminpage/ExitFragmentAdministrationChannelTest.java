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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;

public class ExitFragmentAdministrationChannelTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final IPortletDefinition definition = mock(IPortletDefinition.class);
    private final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);
    private ExitFragmentAdministrationChannel channel;

    @BeforeEach
    public void setUp() {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("fragment.administration", Locale.ENGLISH, "Fragments");
        messages.addMessage(
                "you.are.currently.logged.in.as.for.dlm.fragment.administration",
                Locale.ENGLISH,
                "You are {0}");
        messages.addMessage("exit", Locale.ENGLISH, "Exit");
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn("<b>staff-lo");
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any())).thenReturn(person);
        when(definition.getFName()).thenReturn("my-exit");
        request.setContextPath("/uPortal");
        request.setAttribute(
                CsrfToken.class.getName(), new DefaultCsrfToken("X-CSRF", "_csrf", "t0ken"));
        channel = new ExitFragmentAdministrationChannel(swapper, personManager, messages);
    }

    @Test
    public void hasTheExitForAnAdministratorWhoEditsAFragment() {
        when(swapper.isImpersonating(request)).thenReturn(true);

        final String html = render();

        assertTrue(html.contains("You are &lt;b&gt;staff-lo"), html);
        assertTrue(
                html.contains(
                        "<form method=\"post\" action=\"/uPortal/admin/my-exit\">"
                                + "<input type=\"hidden\" name=\"_csrf\" value=\"t0ken\">"),
                html);
        assertTrue(html.contains(">Exit</button></form>"), html);
    }

    @Test
    public void hasNoExitForAnOwnerWhoSignedIn() {
        final String html = render();

        assertTrue(html.contains("You are &lt;b&gt;staff-lo"), html);
        assertFalse(html.contains("<form"), html);
        assertFalse(html.contains("<button"), html);
        assertEquals("exit-fragment-administration", channel.getPage());
    }

    private String render() {
        return channel.render(request, definition, Locale.ENGLISH);
    }
}
