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
package org.apereo.portal.utils.cache;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Every cache name that uPortal's own code asks for must be in cache-regions.properties. A name
 * that isn't there would otherwise fail at startup (CacheLookup) or get the default settings with
 * only a warning (CacheFactory).
 *
 * <p>The names are collected from the main sources of every module: {@code
 * CacheLookup.requireCache(...)} arguments (string literals or constants), {@code @Qualifier} or
 * {@code @Resource} on Spring Cache injection points, {@code getCache("...")} calls, Spring
 * {@code @Cacheable}/{@code @CachePut}/{@code @CacheEvict} cache names, and {@code cacheName}
 * properties in Spring XML. Hibernate second-level cache regions are not covered here.
 */
public class CacheConfigurationCoverageTest {

    /**
     * Names that are knowingly left to the default settings, with the reason. Give a new cache a
     * line in cache-regions.properties in place of an entry here
     * (docs/developer/internals/caching.md).
     */
    private static final Map<String, String> ALLOWED_UNCONFIGURED = new HashMap<>();

    static {
        ALLOWED_UNCONFIGURED.put(
                CacheFactory.DEFAULT,
                "CacheFactory.getCache() without a name; uses the default settings by design");
    }

    private static final Pattern REQUIRE_CACHE =
            Pattern.compile("requireCache\\(\\s*[\\w.()]+\\s*,\\s*(\"([^\"]+)\"|([\\w.]+))\\s*\\)");
    private static final Pattern SOURCE_AWARE_CACHE =
            Pattern.compile(
                    "SourceAwareCache\\.require\\(\\s*\\w+\\s*,\\s*(\"([^\"]+)\"|(\\w+))\\s*\\)");
    private static final Pattern QUALIFIED_CACHE =
            Pattern.compile(
                    "@(?:Qualifier|Resource)\\(\\s*(?:value\\s*=\\s*|name\\s*=\\s*)?\"([^\"]+)\"\\s*\\)\\s*"
                            + "(?:public\\s+void\\s+\\w+\\(\\s*)?(?:final\\s+)?(?:private\\s+)?"
                            + "Cache\\s");
    private static final Pattern GET_CACHE = Pattern.compile("getCache\\(\\s*\"([^\"]+)\"\\s*\\)");
    private static final Pattern SPRING_CACHE_ANNOTATION =
            Pattern.compile("@(?:Cacheable|CachePut|CacheEvict)\\(([^)]*)\\)", Pattern.DOTALL);
    private static final Pattern ANNOTATION_CACHE_NAMES =
            Pattern.compile("(?:cacheNames|value)\\s*=\\s*(\\{[^}]*\\}|\"[^\"]*\")");
    private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]*)\"");
    private static final Pattern XML_CACHE_NAME =
            Pattern.compile("name=\"cacheName\"\\s+value=\"([^\"]+)\"");

    private static Path root;
    private static Map<Path, String> mainJava;
    private static Map<Path, String> mainXml;

    @BeforeAll
    public static void readSources() throws IOException {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null && !Files.exists(dir.resolve("settings.gradle"))) {
            dir = dir.getParent();
        }
        assertTrue(dir != null, "Could not find the root of the uPortal build");
        root = dir;
        mainJava = read(".java");
        mainXml = read(".xml");
    }

    /** The path with '/' separators, so the filters and messages match on Windows too. */
    private static String slashed(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static Map<Path, String> read(String suffix) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            final List<Path> files =
                    paths.filter(p -> p.toString().endsWith(suffix))
                            .filter(p -> slashed(p).contains("/src/main/"))
                            .filter(p -> !slashed(p).contains("/build/"))
                            .filter(p -> !slashed(p).contains("/node_modules/"))
                            .collect(Collectors.toList());
            final Map<Path, String> result = new HashMap<>();
            for (Path file : files) {
                result.put(file, new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            }
            return result;
        }
    }

    /** cache name -> files that use it */
    static Map<String, Set<String>> usedCacheNames() {
        final Map<String, Set<String>> used = new TreeMap<>();
        for (Map.Entry<Path, String> e : mainJava.entrySet()) {
            final String source = e.getValue();
            final String file = slashed(root.relativize(e.getKey()));

            Matcher m = REQUIRE_CACHE.matcher(source);
            while (m.find()) {
                if ("String".equals(m.group(3)) || "cacheName".equals(m.group(3))) {
                    // the {@link requireCache(CacheManager, String)} Javadoc, or SourceAwareCache
                    continue;
                }
                final String name =
                        m.group(2) != null ? m.group(2) : resolveConstant(source, m.group(3));
                add(used, name, file);
            }
            m = SOURCE_AWARE_CACHE.matcher(source);
            while (m.find()) {
                final String name =
                        m.group(2) != null ? m.group(2) : resolveConstant(source, m.group(3));
                add(used, name, file);
                add(used, name + ".incomplete", file);
            }
            m = QUALIFIED_CACHE.matcher(source);
            while (m.find()) {
                add(used, m.group(1), file);
            }
            m = GET_CACHE.matcher(source);
            while (m.find()) {
                add(used, m.group(1), file);
            }
            if (source.contains("import org.springframework.cache.annotation.")) {
                m = SPRING_CACHE_ANNOTATION.matcher(source);
                while (m.find()) {
                    final String args = m.group(1).trim();
                    final Matcher names = ANNOTATION_CACHE_NAMES.matcher(args);
                    final String nameList;
                    if (names.find()) {
                        nameList = names.group(1);
                    } else if (args.startsWith("\"")) {
                        nameList = args;
                    } else {
                        continue;
                    }
                    final Matcher literal = STRING_LITERAL.matcher(nameList);
                    while (literal.find()) {
                        add(used, literal.group(1), file);
                    }
                }
            }
        }
        for (Map.Entry<Path, String> e : mainXml.entrySet()) {
            final Matcher m = XML_CACHE_NAME.matcher(e.getValue());
            while (m.find()) {
                add(used, m.group(1), slashed(root.relativize(e.getKey())));
            }
        }
        return used;
    }

    private static void add(Map<String, Set<String>> used, String name, String file) {
        used.computeIfAbsent(name, k -> new TreeSet<>()).add(file);
    }

    /** Resolves NAME or Type.NAME to the string value of a static final String constant. */
    private static String resolveConstant(String source, String reference) {
        final String constant = reference.substring(reference.lastIndexOf('.') + 1);
        final Pattern declaration =
                Pattern.compile(
                        "static\\s+final\\s+String\\s+"
                                + Pattern.quote(constant)
                                + "\\s*=\\s*\"([^\"]+)\"\\s*;");
        Matcher m = declaration.matcher(source);
        if (m.find()) {
            return m.group(1);
        }
        for (String other : mainJava.values()) {
            m = declaration.matcher(other);
            if (m.find()) {
                return m.group(1);
            }
        }
        throw new AssertionError("Cannot resolve the cache name constant " + reference);
    }

    @Test
    public void everyUsedCacheNameIsConfigured() {
        final Map<String, Set<String>> used = usedCacheNames();
        // Guard against a scan that silently finds nothing (e.g. a changed source layout)
        assertTrue(used.size() >= 30, "Found only " + used.size() + " cache names: " + used);

        final Map<String, Set<String>> missing = new TreeMap<>(used);
        missing.keySet().removeAll(TwoLinkedServers.regionList().getNames());
        missing.keySet().removeAll(ALLOWED_UNCONFIGURED.keySet());
        assertTrue(
                missing.isEmpty(),
                "Cache names used in code but not in cache-regions.properties (name=[files]): "
                        + missing);
    }

    @Test
    public void allowedUnconfiguredNamesAreStillUnconfigured() {
        final Set<String> configured = TwoLinkedServers.regionList().getNames();
        assertTrue(
                Collections.disjoint(configured, ALLOWED_UNCONFIGURED.keySet()),
                "Remove configured names from ALLOWED_UNCONFIGURED");
    }
}
