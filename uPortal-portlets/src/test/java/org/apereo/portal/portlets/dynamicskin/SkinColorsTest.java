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
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class SkinColorsTest {

    @Test
    public void theDefaultColorsNeedNothingElse() {
        assertEquals(
                "--up-color1:#4065b0;--up-color2:#f68923;--up-color3:#005aa9;"
                        + "--up-color4:#adadad;--up-color5:#333333;--up-color6:#e5e5e5;",
                css("#4065b0", "#f68923", "#005aa9", "#adadad", "#333333", "#e5e5e5"));
    }

    @Test
    public void aColorWithoutTheOthersIsSet() {
        assertEquals("--up-color4:#adadad;", SkinColors.css(Map.of("color4", "#adadad")));
        assertEquals("--up-color6:#ABC;", SkinColors.css(Map.of("color6", "#ABC")));
        assertEquals("", SkinColors.css(Map.of()));
    }

    @Test
    public void theFootersTextIsBlackOnALightFooter() {
        assertEquals(
                "--up-color4:#adadad;--up-color5:#eeeeee;--up-footer-text-color:#000000;"
                        + "--up-footer-link-color:#000000;--up-footer-link-hover-color:#000000;",
                SkinColors.css(Map.of("color4", "#adadad", "color5", "#eeeeee")));
    }

    /** The text has 4.5 on the first footer, and not on the second one, which is lighter. */
    @Test
    public void bothFootersCount() {
        assertEquals(
                "--up-color4:#adadad;--up-color5:#555555;--up-footer-text-color:#ffffff;",
                SkinColors.css(Map.of("color4", "#adadad", "color5", "#555555")));
    }

    @Test
    public void onlyColorsGetIntoThePage() {
        for (final String text :
                new String[] {
                    null,
                    "",
                    "red",
                    "#12",
                    "#1234",
                    "#12345g",
                    "#123456;}",
                    "#123456\n",
                    "</style><script>alert(1)</script>",
                    "url(https://example.org)"
                }) {
            assertFalse(SkinColors.isColor(text), text);
            assertEquals("", css(text, text, text, text, text, text));
        }
    }

    @Test
    public void contrastIsThatOfWcag() {
        assertEquals(21, SkinColors.contrast("#000", "#fff"), 0.001);
        assertEquals(1, SkinColors.contrast("#123456", "#123456"), 0.001);
        // The least gray that passes on white, a known value
        assertEquals(4.54, SkinColors.contrast("#767676", "#ffffff"), 0.005);
    }

    private static String css(String... six) {
        final Map<String, String> colors = new HashMap<>();
        for (int i = 0; i < six.length; i++) {
            colors.put("color" + (i + 1), six[i]);
        }
        return SkinColors.css(colors);
    }
}
