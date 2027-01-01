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
package org.apereo.portal.spring.context.support;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reads a directory with a file for each property, as Kubernetes and Docker mount secrets. */
final class SecretFiles {

    private static final Logger log = LoggerFactory.getLogger(SecretFiles.class);

    private static final String PLACEHOLDER = "${";

    private SecretFiles() {}

    /**
     * Each file has the name of a property and holds its value. A line break at the end is not part
     * of the value, because editors and {@code echo} add one. Names that start with a dot are left
     * out: Kubernetes has its own directories and links there.
     */
    static Properties read(Path directory) throws IOException {
        final Properties result = new Properties();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.toList()) {
                final String name = file.toFile().getName();
                if (name.startsWith(".") || !Files.isRegularFile(file)) {
                    continue;
                }
                try {
                    result.setProperty(name, StringUtils.chomp(Files.readString(file)));
                } catch (CharacterCodingException e) {
                    log.warn("The file {} is not UTF-8 text and was left out", name);
                }
            }
        }
        return result;
    }

    /**
     * The value in a form that Spring reads as it is. Spring takes <code>${...}</code> for another
     * property, unless a backslash is in front of it.
     *
     * @throws IllegalArgumentException if the value has the start of a Spring expression, which
     *     Spring would evaluate and can't be told not to. The message has only the name
     */
    static String literal(String name, String value) {
        if (value.contains("#{")) {
            throw new IllegalArgumentException(
                    "The value of the secret file "
                            + name
                            + " has the characters #{, which Spring evaluates. Use another value");
        }
        final StringBuilder result = new StringBuilder();
        int from = 0;
        for (int at = value.indexOf(PLACEHOLDER);
                at >= 0;
                at = value.indexOf(PLACEHOLDER, at + PLACEHOLDER.length())) {
            // Without an end, Spring leaves it and the backslash alone
            if (hasEnd(value, at + PLACEHOLDER.length())) {
                result.append(value, from, at).append('\\');
                from = at;
            }
        }
        return result.append(value.substring(from)).toString();
    }

    /** As Spring's {@code PlaceholderParser} looks for the end, past other pairs of braces. */
    private static boolean hasEnd(String value, int start) {
        int open = 0;
        for (int i = start; i < value.length(); i++) {
            if (value.charAt(i) == '{') {
                open++;
            } else if (value.charAt(i) == '}' && open-- == 0) {
                return true;
            }
        }
        return false;
    }
}
