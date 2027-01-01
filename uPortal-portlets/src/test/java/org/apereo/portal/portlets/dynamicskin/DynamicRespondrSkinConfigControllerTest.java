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
package org.apereo.portal.portlets.dynamicskin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import javax.portlet.ActionRequest;
import javax.portlet.ActionResponse;
import javax.portlet.PortletContext;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSession;
import javax.portlet.RenderRequest;
import org.apereo.portal.spring.web.portlet.ModelAndView;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;

public class DynamicRespondrSkinConfigControllerTest {

    private final DynamicRespondrSkinConfigController controller =
            new DynamicRespondrSkinConfigController();
    private final PortletPreferences prefs = mock(PortletPreferences.class);

    @Test
    public void onlyAColorIsStored() throws Exception {
        final ActionRequest request = mock(ActionRequest.class);
        when(prefs.getNames())
                .thenReturn(
                        Collections.enumeration(
                                List.of(
                                        "PREFdynamicSkinEnabled",
                                        "PREFcolor1",
                                        "PREFcolor2",
                                        "PREFcolor3",
                                        "other")));
        when(request.getParameter("PREFdynamicSkinEnabled")).thenReturn("true");
        when(request.getParameter("PREFcolor1")).thenReturn("#7a0019");
        when(request.getParameter("PREFcolor2")).thenReturn("red;}");

        controller.updateSkinConfiguration(request, mock(ActionResponse.class), prefs);

        verify(prefs).setValue("PREFdynamicSkinEnabled", "true");
        verify(prefs).setValue("PREFcolor1", "#7a0019");
        verify(prefs, never()).setValue("PREFcolor2", "red;}");
        // A form of a site may leave a color out
        verify(prefs, never()).setValue("PREFcolor3", "");
        verify(prefs).store();
    }

    @Test
    public void onlyASkinOfTheListIsStored() throws Exception {
        final ActionRequest request = mock(ActionRequest.class);
        final PortletSession session = mock(PortletSession.class);
        final PortletContext context = mock(PortletContext.class);
        when(request.getPortletSession()).thenReturn(session);
        when(session.getPortletContext()).thenReturn(context);
        for (final String name : List.of("listed", "../other")) {
            when(context.getResourceAsStream("/media/skins/respondr/skinList.xml"))
                    .thenReturn(
                            new ByteArrayInputStream(
                                    "<skins><skin-key>listed</skin-key></skins>"
                                            .getBytes(StandardCharsets.UTF_8)));
            when(prefs.getNames())
                    .thenReturn(Collections.enumeration(List.of("PREFdynamicSkinName")));
            when(request.getParameter("PREFdynamicSkinName")).thenReturn(name);
            controller.updateSkinConfiguration(request, mock(ActionResponse.class), prefs);
        }
        verify(prefs).setValue("PREFdynamicSkinName", "listed");
        verify(prefs, never()).setValue("PREFdynamicSkinName", "../other");
    }

    @Test
    public void theFormSaysWhenLinksArePale() {
        assertEquals(true, linkColorIsPale("#428bca"));
        assertEquals(false, linkColorIsPale("#005aa9"));
        assertEquals(false, linkColorIsPale(""));
    }

    /** The form is only in the page. The head has the skin, also while the form is shown. */
    @Test
    public void theHeadHasTheSkin() {
        final DynamicRespondrSkinViewController view =
                mock(DynamicRespondrSkinViewController.class);
        ReflectionTestUtils.setField(controller, "viewController", view);
        final RenderRequest request = mock(RenderRequest.class);
        when(request.getAttribute(PortletRequest.RENDER_PART))
                .thenReturn(PortletRequest.RENDER_HEADERS);
        final ExtendedModelMap model = new ExtendedModelMap();
        final ModelAndView header = new ModelAndView("header");
        when(view.skinHeader(request, model)).thenReturn(header);

        assertSame(header, controller.showConfigPage(request, prefs, model));
    }

    private Object linkColorIsPale(String color) {
        final RenderRequest request = mock(RenderRequest.class);
        final PortletSession session = mock(PortletSession.class);
        when(request.getPortletSession()).thenReturn(session);
        when(session.getPortletContext()).thenReturn(mock(PortletContext.class));
        when(prefs.getNames()).thenReturn(Collections.emptyEnumeration());
        when(prefs.getValue(anyString(), anyString())).thenReturn(color);
        final ExtendedModelMap model = new ExtendedModelMap();

        controller.showConfigPage(request, prefs, model);

        return model.get("linkColorIsPale");
    }
}
