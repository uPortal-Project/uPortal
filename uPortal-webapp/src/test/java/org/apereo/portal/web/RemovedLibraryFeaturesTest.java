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
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Looks in the JSPs and tag files for features that a library upgrade removed. Nothing else in the
 * build compiles a JSP, so without this a page fails only when someone opens it.
 */
public class RemovedLibraryFeaturesTest {

    private static final Path WEB_INF = Paths.get("src/main/webapp/WEB-INF");

    private static List<String> linesWith(Pattern pattern) throws IOException {
        final List<Path> pages;
        try (Stream<Path> files = Files.walk(WEB_INF)) {
            pages =
                    files.filter(f -> f.toString().matches(".*\\.(jsp|jspf|tag|tagf)"))
                            .sorted()
                            .collect(Collectors.toList());
        }
        assertFalse(pages.isEmpty(), "No JSPs under " + WEB_INF.toAbsolutePath());

        final List<String> found = new ArrayList<>();
        for (final Path page : pages) {
            int number = 0;
            for (final String line : Files.readAllLines(page, StandardCharsets.UTF_8)) {
                number++;
                if (pattern.matcher(line).find()) {
                    found.add(page.getFileName() + ":" + number + ": " + line.trim());
                }
            }
        }
        return found;
    }

    /**
     * Spring 5 removed {@code commandName} from {@code form:form}, the only attribute that its form
     * tags lost since 4.3. The tag now passes it on as an HTML attribute and looks for a model
     * attribute called {@code command}.
     */
    @Test
    public void formsGiveTheirModelAttribute() throws IOException {
        assertEquals(Collections.emptyList(), linesWith(Pattern.compile("\\bcommandName\\s*=")));
    }
}
