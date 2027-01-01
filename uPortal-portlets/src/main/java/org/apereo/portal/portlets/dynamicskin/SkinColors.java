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

import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * The six colors of the portlet's settings as CSS variables of the skin. The skin makes its shades
 * from them in {@code variables.css}.
 *
 * <p>The footer has a text color among the six. It becomes white or black if it has too little
 * contrast.
 */
@NullMarked
final class SkinColors {

    /** The least contrast of text in WCAG 2, level AA */
    static final double LEAST_CONTRAST = 4.5;

    private static final Pattern COLOR = Pattern.compile("#(\\p{XDigit}{3}|\\p{XDigit}{6})");

    private static final String WHITE = "#ffffff";
    private static final String BLACK = "#000000";

    private SkinColors() {}

    /**
     * The declarations for a CSS rule.
     *
     * @param colors with the keys {@code color1} to {@code color6}. One that is missing or isn't a
     *     color keeps the value of the skin.
     */
    static String css(Map<String, String> colors) {
        final StringBuilder css = new StringBuilder();
        for (int i = 1; i <= 6; i++) {
            final String color = colors.get("color" + i);
            if (isColor(color)) {
                css.append("--up-color").append(i).append(':').append(color).append(';');
            }
        }

        final String text = colors.get("color4");
        final String footer = colors.get("color5");
        if (text != null && footer != null && isColor(text) && isColor(footer)) {
            // The skin lightens both, see variables.css. The second footer is the lighter one.
            final double[] backgrounds = {
                luminance(rgb(footer)), luminance(lighter(rgb(footer), 0.13))
            };
            footerText(css, "text", luminance(lighter(rgb(text), 0.47)), backgrounds);
            footerText(css, "link", luminance(lighter(rgb(text), 0.93)), backgrounds);
            footerText(css, "link-hover", 1, backgrounds);
        }
        return css.toString();
    }

    static boolean isColor(@Nullable String text) {
        return text != null && COLOR.matcher(text).matches();
    }

    /** The contrast of two colors, from 1 to 21 */
    static double contrast(String color, String other) {
        return contrast(luminance(rgb(color)), luminance(rgb(other)));
    }

    /** White or black in place of a text that is hard to read */
    private static void footerText(
            StringBuilder css, String name, double text, double... backgrounds) {
        if (leastContrast(text, backgrounds) < LEAST_CONTRAST) {
            final boolean white = leastContrast(1, backgrounds) >= leastContrast(0, backgrounds);
            css.append("--up-footer-")
                    .append(name)
                    .append("-color:")
                    .append(white ? WHITE : BLACK)
                    .append(';');
        }
    }

    private static double leastContrast(double text, double... backgrounds) {
        double least = Double.MAX_VALUE;
        for (final double background : backgrounds) {
            least = Math.min(least, contrast(text, background));
        }
        return least;
    }

    private static double contrast(double first, double second) {
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    /** Moves the lightness of the HSL color toward white, as {@code color-mix()} in the skin */
    private static double[] lighter(double[] rgb, double part) {
        final double max = Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
        final double min = Math.min(rgb[0], Math.min(rgb[1], rgb[2]));
        final double range = max - min;
        final double lightness = (max + min) / 2;
        final double saturation = range == 0 ? 0 : range / (1 - Math.abs(2 * lightness - 1));

        // Each part keeps its place between the least and the greatest one
        final double newLightness = lightness + (1 - lightness) * part;
        final double newRange = saturation * (1 - Math.abs(2 * newLightness - 1));
        final double[] changed = new double[3];
        for (int i = 0; i < 3; i++) {
            final double place = range == 0 ? 0 : (rgb[i] - min) / range;
            changed[i] = newLightness - newRange / 2 + place * newRange;
        }
        return changed;
    }

    /** Red, green and blue from 0 to 1 */
    private static double[] rgb(String color) {
        final int digits = color.length() == 4 ? 1 : 2;
        final double[] rgb = new double[3];
        for (int i = 0; i < 3; i++) {
            final String part = color.substring(1 + i * digits, 1 + (i + 1) * digits);
            rgb[i] = Integer.parseInt(digits == 1 ? part + part : part, 16) / 255.0;
        }
        return rgb;
    }

    private static double luminance(double[] rgb) {
        final double[] linear = new double[3];
        for (int i = 0; i < 3; i++) {
            linear[i] =
                    rgb[i] <= 0.04045 ? rgb[i] / 12.92 : Math.pow((rgb[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2];
    }
}
