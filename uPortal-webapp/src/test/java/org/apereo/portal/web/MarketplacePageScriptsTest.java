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
package org.apereo.portal.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Checks the scripts in the Marketplace JSPs. One error stops the whole script of a page, and then
 * no rating can be saved.
 */
public class MarketplacePageScriptsTest {

    private static final Path PAGES = Paths.get("src/main/webapp/WEB-INF/jsp/Marketplace/portlet");

    private static List<String> matches(String page, Pattern pattern) throws IOException {
        final String jsp =
                new String(Files.readAllBytes(PAGES.resolve(page)), StandardCharsets.UTF_8);
        final Matcher matcher = pattern.matcher(jsp.substring(jsp.indexOf("text/javascript")));
        final List<String> found = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    /**
     * Bootstrap 5 adds its plugins to jQuery only while {@code window.jQuery} exists, and the
     * portal keeps jQuery as {@code up.jQuery} alone. A call such as {@code
     * $(dialog).modal('hide')} then fails.
     */
    @Test
    public void pagesDontCallBootstrapThroughJQuery() throws IOException {
        final Pattern call =
                Pattern.compile(
                        "\\)\\.(modal|carousel|collapse|dropdown|offcanvas|popover|scrollspy|toast)\\(");
        assertEquals(Collections.emptyList(), matches("entry.jsp", call));
        assertEquals(Collections.emptyList(), matches("view.jsp", call));
    }

    /**
     * A title such as "What's new", a caption with an apostrophe or a review of several lines would
     * end the script's string. The one message that isn't escaped here goes into another message.
     */
    @Test
    public void textInAScriptIsEscapedForIt() throws IOException {
        final List<String> tags =
                matches(
                        "entry.jsp",
                        Pattern.compile("<(spring:message|c:out).*?/>", Pattern.DOTALL));
        assertFalse(tags.isEmpty());
        tags.removeIf(
                tag ->
                        tag.contains("javaScriptEscape=\"true\"")
                                || tag.contains("var=\"success\""));
        assertEquals(Collections.emptyList(), tags);

        // The items of a loop aren't text in the script
        final Pattern raw =
                Pattern.compile(
                        "(?<!items=)['\"]\\$\\{(caption|screenShot|marketplaceRating)[^}]*}");
        assertEquals(Collections.emptyList(), matches("entry.jsp", raw));
    }
}
