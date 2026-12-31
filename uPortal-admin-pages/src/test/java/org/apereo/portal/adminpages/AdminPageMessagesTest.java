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
package org.apereo.portal.adminpages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The messages of the admin pages, whose keys start with {@code admin.}, have English, Spanish and
 * French text (MOD-D50). {@link AdminPageTemplatesTest} checks the keys in the templates.
 */
public class AdminPageMessagesTest {

    private static final Path BUNDLES =
            Path.of("../uPortal-webapp/src/main/resources/properties/i18n");
    private static final Pattern KEY_IN_JAVA = Pattern.compile("\"(admin\\.[\\w.-]+)\"");

    @Test
    public void everyKeyIsInEachBundle() throws IOException {
        final TreeSet<String> keys = keysInJava();
        messages("Messages").stringPropertyNames().stream()
                .filter(key -> key.startsWith("admin."))
                .forEach(keys::add);
        assertFalse(keys.isEmpty());

        final TreeSet<String> missing = new TreeSet<>();
        for (final String bundle : List.of("Messages", "Messages_es", "Messages_fr")) {
            final Properties messages = messages(bundle);
            for (final String key : keys) {
                if (!messages.containsKey(key)) {
                    missing.add(bundle + ": " + key);
                }
            }
        }
        assertEquals(new TreeSet<String>(), missing);
    }

    static Properties messages(String bundle) throws IOException {
        final Properties messages = new Properties();
        try (Reader reader =
                Files.newBufferedReader(
                        BUNDLES.resolve(bundle + ".properties"), StandardCharsets.UTF_8)) {
            messages.load(reader);
        }
        return messages;
    }

    private static TreeSet<String> keysInJava() throws IOException {
        final TreeSet<String> keys = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (final Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                final Matcher key = KEY_IN_JAVA.matcher(Files.readString(file));
                while (key.find()) {
                    keys.add(key.group(1));
                }
            }
        }
        return keys;
    }
}
