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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.portlet.PortletContext;
import javax.portlet.PortletPreferences;
import javax.portlet.RenderRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

public class DynamicRespondrSkinViewControllerTest {

    private final PortletContext portletContext = mock(PortletContext.class);
    private final DynamicRespondrSkinViewController controller =
            new DynamicRespondrSkinViewController();

    @BeforeEach
    public void setUp() throws Exception {
        when(portletContext.getResource("/media/skins/respondr/defaultSkin-rtl.css"))
                .thenReturn(new URL("file:/webapp/media/skins/respondr/defaultSkin-rtl.css"));
        controller.setPortletContext(portletContext);
    }

    @Test
    public void leftToRightGetsTheSkin() {
        assertEquals(
                "/media/skins/respondr/defaultSkin.css",
                controller.calculateDefaultSkinCssLocationInWebapp("defaultSkin", false));
    }

    @Test
    public void rightToLeftGetsTheMirroredCopy() {
        assertEquals(
                "/media/skins/respondr/defaultSkin-rtl.css",
                controller.calculateDefaultSkinCssLocationInWebapp("defaultSkin", true));
    }

    @Test
    public void rightToLeftWithoutAMirroredCopyGetsTheSkin() {
        // A skin an adopter built has no -rtl copy unless the adopter makes one
        assertEquals(
                "/media/skins/respondr/mySkin.css",
                controller.calculateDefaultSkinCssLocationInWebapp("mySkin", true));
    }

    @Test
    public void theColorsOfThePreferencesAreVariables() {
        final PortletPreferences prefs = mock(PortletPreferences.class);
        when(prefs.getValue(anyString(), anyString())).thenReturn("not a color");
        when(prefs.getValue(eq("PREFcolor6"), anyString())).thenReturn("#123456");
        assertEquals(
                "--up-color6:#123456;", DynamicRespondrSkinViewController.colorVariables(prefs));
    }

    @Test
    public void theSkinsComeFromTheList() {
        when(portletContext.getResourceAsStream("/media/skins/respondr/skinList.xml"))
                .thenReturn(
                        new ByteArrayInputStream(
                                ("<skins><skin><skin-key>b</skin-key></skin>"
                                                + "<skin><skin-key>a</skin-key></skin></skins>")
                                        .getBytes(StandardCharsets.UTF_8)));
        assertEquals(new TreeSet<>(Set.of("a", "b")), SkinNames.read(portletContext));
    }

    @Test
    public void withoutAListThereAreNoSkins() {
        assertEquals(new TreeSet<>(), SkinNames.read(portletContext));
    }

    @Test
    public void theHeadHasTheColorsWhileTheyAreOn() {
        final PortletPreferences prefs = mock(PortletPreferences.class);
        when(prefs.getValue(anyString(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(prefs.getValue(eq("PREFcolor6"), anyString())).thenReturn("#123456");
        final RenderRequest request = mock(RenderRequest.class);
        when(request.getPreferences()).thenReturn(prefs);
        when(request.getLocale()).thenReturn(Locale.US);

        final ExtendedModelMap off = new ExtendedModelMap();
        controller.skinHeader(request, off);
        assertEquals(Map.of("skinCssUrl", "/media/skins/respondr/defaultSkin.css"), off);

        when(prefs.getValue(eq("PREFdynamicSkinEnabled"), anyString())).thenReturn("true");
        final ExtendedModelMap on = new ExtendedModelMap();
        controller.skinHeader(request, on);
        assertEquals("--up-color6:#123456;", on.get("skinColors"));
        assertEquals("/media/skins/respondr/defaultSkin.css", on.get("skinCssUrl"));
    }
}
