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
package org.apereo.portal.utils;

/** Finds text that shows nothing. A no-break space is a space, and Java's white space lacks it. */
public final class BlankText {

    private BlankText() {}

    /** Characters without a shape of their own that Unicode counts as letters, marks or symbols. */
    private static final String FILLERS = "\u034f\u115f\u1160\u17b4\u17b5\u2800\u3164\uffa0";

    /** Whether the text is missing, empty, or has only spaces and invisible characters. */
    public static boolean looksBlank(String text) {
        return text == null || text.codePoints().allMatch(c -> isBlank(c) || isInvisible(c));
    }

    /** Whether the text starts or ends with a space of any kind. */
    public static boolean hasBlankEnd(String text) {
        return !text.isEmpty()
                && (isBlank(text.codePointAt(0)) || isBlank(text.codePointBefore(text.length())));
    }

    /** Whether the text has a character that nobody can see, such as a zero-width space. */
    public static boolean hasInvisible(String text) {
        return text.codePoints().anyMatch(BlankText::isInvisible);
    }

    private static boolean isInvisible(int codePoint) {
        switch (Character.getType(codePoint)) {
            case Character.CONTROL:
            case Character.FORMAT:
            case Character.LINE_SEPARATOR:
            case Character.PARAGRAPH_SEPARATOR:
            case Character.SURROGATE:
            case Character.UNASSIGNED:
                return true;
            default:
                return FILLERS.indexOf(codePoint) >= 0 || isVariationSelector(codePoint);
        }
    }

    private static boolean isVariationSelector(int codePoint) {
        return codePoint >= 0x180b && codePoint <= 0x180f
                || codePoint >= 0xfe00 && codePoint <= 0xfe0f
                || codePoint >= 0xe0100 && codePoint <= 0xe01ef;
    }

    private static boolean isBlank(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
