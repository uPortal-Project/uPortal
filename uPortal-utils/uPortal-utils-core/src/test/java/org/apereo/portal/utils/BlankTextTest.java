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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class BlankTextTest {

    @Test
    public void findsTextThatShowsNothing() {
        for (String blank :
                new String[] {
                    null, "", " ", "\t", "\u00a0", " \u2007\u3000", "\u200b", "\u3164 "
                }) {
            assertTrue(BlankText.looksBlank(blank));
        }
        for (String text : new String[] {"a", " a ", "\u00a0\ud83d\ude00"}) {
            assertFalse(BlankText.looksBlank(text));
        }
    }

    @Test
    public void findsInvisibleCharacters() {
        for (String character :
                new String[] {
                    "\u200b",
                    "\u200d",
                    "\ufeff",
                    "\u00ad",
                    "\u202e",
                    "\u0000",
                    "\u2028",
                    "\u3164",
                    "\u2800",
                    "\ufe0f",
                    "\ud83d",
                    "\udb40\udd00"
                }) {
            assertTrue(BlankText.hasInvisible("guest" + character));
        }
        for (String text :
                new String[] {"", "a b", "a\u00a0b", "zo\u00eb \u674e", "\ud83d\ude00"}) {
            assertFalse(BlankText.hasInvisible(text), text);
        }
    }

    @Test
    public void findsSpacesAtTheEnds() {
        for (String text : new String[] {" a", "a ", "a\u00a0", "\u3000a", " "}) {
            assertTrue(BlankText.hasBlankEnd(text));
        }
        for (String text : new String[] {"", "a", "a b", "a\u00a0b", "\ud83d\ude00"}) {
            assertFalse(BlankText.hasBlankEnd(text));
        }
    }
}
