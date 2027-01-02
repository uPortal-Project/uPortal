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
package org.apereo.portal.skin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Every page loads the resources of its skin before it is done. One from another host makes each
 * page wait for that host, and tells it who visits the portal.
 */
public class SkinResourcesTest {
    private static final Path SKINS = Paths.get("src/main/webapp/media/skins");

    @Test
    public void skinFilesListNothingFromOtherHosts() throws Exception {
        final List<String> resources = new ArrayList<>();
        for (final Path file : skinFiles()) {
            final DocumentBuilder parser =
                    DocumentBuilderFactory.newInstance().newDocumentBuilder();
            final Document skin = parser.parse(file.toFile());
            for (final String type : new String[] {"css", "js"}) {
                final NodeList elements = skin.getElementsByTagName(type);
                for (int i = 0; i < elements.getLength(); i++) {
                    resources.add(elements.item(i).getTextContent().trim());
                }
            }
        }

        assertFalse("No resources found", resources.isEmpty());
        assertEquals(
                Collections.emptyList(),
                resources.stream()
                        .filter(resource -> resource.matches("(?i)([a-z][a-z0-9+.-]*:)?//.*"))
                        .collect(Collectors.toList()));
    }

    private static List<Path> skinFiles() throws IOException {
        try (Stream<Path> files = Files.walk(SKINS)) {
            return files.filter(file -> file.getFileName().toString().matches(".*skin\\.xml"))
                    .collect(Collectors.toList());
        }
    }
}
