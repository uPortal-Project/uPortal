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

import static org.apereo.portal.portlet.rendering.adminpage.AdminPageTestSupport.PAGE;
import static org.apereo.portal.portlet.rendering.adminpage.AdminPageTestSupport.window;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.portlet.WindowState;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.LocaleResolver;

public class AdminPageChannelRendererTest {

    private static final String LINK =
            "<a href=\"/uPortal/admin/my-demo\">Abrir Tom &amp; Jerry</a>";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final IPortletWindow window = window("Demo");
    private final List<AdminPageChannel> channels = new ArrayList<>();
    private AdminPageRegistry registry;
    private AdminPageChannelRenderer renderer;

    @BeforeEach
    public void setUp() throws Exception {
        final Locale spanish = new Locale("es");
        final StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage(AdminPageChannelRenderer.OPEN_MESSAGE, spanish, "Abrir {0}");
        final LocaleResolver localeResolver = mock(LocaleResolver.class);
        when(localeResolver.resolveLocale(any())).thenReturn(spanish);
        registry = AdminPageTestSupport.registry();
        renderer = new AdminPageChannelRenderer(registry, messages, localeResolver, channels);
        request.setContextPath("/uPortal");
    }

    @Test
    public void rendersOnlyThePortalsOwnPortletsThatAreAdminPages() {
        assertTrue(renderer.supports(window));
        assertFalse(renderer.supports(window("Other")));
        assertEquals(PAGE, registry.getPage(AdminPageTestSupport.definition("Demo", true)));
        // The same name in another web application
        assertNull(registry.getPage(AdminPageTestSupport.definition("Demo", false)));
    }

    @Test
    public void showsThePagesContent() {
        AdminPageChannelRenderer.setContent(request, "my-demo", "<main>content</main>");

        assertEquals("<main>content</main>", renderer.render(request, window));
    }

    @Test
    public void linksToThePageFromATab() {
        assertEquals(LINK, renderer.render(request, window));
    }

    @Test
    public void linksToThePageBesideTheContentOfAnotherDefinition() {
        AdminPageChannelRenderer.setContent(request, "second-demo", "<main>content</main>");

        assertEquals(LINK, renderer.render(request, window));
    }

    @Test
    public void showsWhatThePageHasForItsChannel() {
        final AdminPageChannel channel = mock(AdminPageChannel.class);
        when(channel.getPage()).thenReturn("other-page", PAGE);
        when(channel.render(any(), any(), any())).thenReturn("<p>channel</p>");
        channels.add(channel);

        // The channel belongs to another page the first time
        assertEquals(LINK, renderer.render(request, window));
        assertEquals("<p>channel</p>", renderer.render(request, window));
        AdminPageChannelRenderer.setContent(request, "my-demo", "<main>content</main>");
        assertEquals("<main>content</main>", renderer.render(request, window));
    }

    @Test
    public void showsNothingWhenMinimized() {
        when(window.getWindowState()).thenReturn(WindowState.MINIMIZED);

        assertEquals("", renderer.render(request, window));
    }
}
