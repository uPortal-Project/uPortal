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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;

/**
 * What a change to a cache on one node does to the same cache on the other nodes of a cluster, for
 * every cache of cache-regions.properties (docs/developer/internals/caching.md).
 *
 * <p>cluster-cache-modes.txt lists each cache with its mode. One test checks the configuration
 * against that list, and the others check each mode's behavior on two nodes through Spring's {@link
 * Cache} API. The list is kept apart from the configuration, so that a mode changes only on
 * purpose.
 */
public class ClusterCacheInvalidationTest {

    private static final String MODES = "cluster-cache-modes.txt";

    private static Map<String, String> listed;
    private static TwoLinkedServers nodes;

    @BeforeAll
    public static void setUp() throws IOException {
        listed = readModes();
        nodes = new TwoLinkedServers();
    }

    @AfterAll
    public static void tearDown() {
        if (nodes != null) {
            nodes.close();
        }
    }

    @BeforeEach
    public void forgetEarlierMessages() {
        nodes.deliver();
    }

    @Test
    public void everyCacheHasItsListedMode() {
        final Map<String, String> configured = configuredModes();
        assertTrue(configured.size() >= 100, "Found only " + configured.size() + " caches");
        final List<String> differences = new ArrayList<>();
        for (String cache : union(listed, configured)) {
            final String was = listed.get(cache);
            final String now = configured.get(cache);
            if (was == null) {
                differences.add(cache + ": not in " + MODES + ", configured as '" + now + "'");
            } else if (now == null) {
                differences.add(cache + ": listed as '" + was + "', not configured");
            } else if (!was.equals(now)) {
                differences.add(cache + ": listed as '" + was + "', configured as '" + now + "'");
            }
        }
        assertEquals(
                "",
                String.join("\n", differences),
                "Caches whose behavior on the other nodes of a cluster differs from "
                        + MODES
                        + ". Change the configuration back, or change the list on purpose");
    }

    /** The other nodes forget the key even when the node that removes it never had it. */
    @Test
    public void aRemovalReachesTheOtherNodesAlsoWhenTheSenderHasNoEntry() {
        check(
                "remove",
                (cache, failures) -> {
                    final String key = key();
                    b(cache).put(key, "old");
                    a(cache).evict(key);
                    nodes.deliver();
                    if (b(cache).get(key) != null) {
                        failures.add(cache);
                    }
                });
    }

    @Test
    public void aRemovalOfAKeyBothNodesHoldReachesTheOtherNodes() {
        check(
                "remove",
                (cache, failures) -> {
                    final String key = key();
                    a(cache).put(key, "old");
                    b(cache).put(key, "old");
                    nodes.deliver();
                    a(cache).evict(key);
                    nodes.deliver();
                    if (b(cache).get(key) != null) {
                        failures.add(cache);
                    }
                });
    }

    /** A clear empties the cache on the other nodes, whatever keys each node holds. */
    @Test
    public void aClearEmptiesTheCacheOnTheOtherNodes() {
        check(
                "remove",
                (cache, failures) -> {
                    final String onlyOnB = key();
                    final String onBoth = key();
                    b(cache).put(onlyOnB, "old");
                    a(cache).put(onBoth, "old");
                    b(cache).put(onBoth, "old");
                    nodes.deliver();
                    a(cache).clear();
                    nodes.deliver();
                    if (b(cache).get(onlyOnB) != null || b(cache).get(onBoth) != null) {
                        failures.add(cache);
                    }
                });
    }

    @Test
    public void aReplacedEntryIsRemovedOnTheOtherNodes() {
        check(
                "replace",
                (cache, failures) -> {
                    final String key = key();
                    a(cache).put(key, "old");
                    b(cache).put(key, "old");
                    nodes.deliver();
                    a(cache).put(key, "new");
                    nodes.deliver();
                    if (b(cache).get(key) != null) {
                        failures.add(cache);
                    }
                });
    }

    /**
     * The modes without "replace" or "copy-replaced" keep the other nodes' entry when one node
     * replaces it. For the two permission decision caches that is safe, because a permission change
     * puts their entries out of use (docs/developer/internals/permission-decisions.md).
     */
    @Test
    public void aReplacedEntryStaysOnTheOtherNodesWithoutReplace() {
        checkWithout(
                "replace",
                (cache, failures) -> {
                    if (words(listed.get(cache)).contains("copy-replaced")) {
                        return;
                    }
                    final String key = key();
                    a(cache).put(key, "old");
                    b(cache).put(key, "old");
                    nodes.deliver();
                    a(cache).put(key, "new");
                    nodes.deliver();
                    final Cache.ValueWrapper onB = b(cache).get(key);
                    if (onB == null || !"old".equals(onB.get())) {
                        failures.add(cache);
                    }
                });
    }

    /**
     * A replaced value reaches the other nodes as a copy. The update timestamps of both persistence
     * units need it: Hibernate serves a cached query result only while no table it reads has a
     * newer change time, and a node without the newest time keeps serving old results.
     */
    @Test
    public void aReplacedEntryIsCopiedWithCopyReplaced() {
        check(
                "copy-replaced",
                (cache, failures) -> {
                    final String key = key();
                    a(cache).put(key, "old");
                    b(cache).put(key, "old");
                    nodes.deliver();
                    a(cache).put(key, "new");
                    nodes.deliver();
                    final Cache.ValueWrapper onB = b(cache).get(key);
                    if (onB == null || !"new".equals(onB.get())) {
                        failures.add(cache);
                    }
                });
    }

    /** Each node computes its own entries. Only "copy-new" sends the value. */
    @Test
    public void aNewEntryReachesTheOtherNodesOnlyWithCopyNew() {
        final List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> entry : listed.entrySet()) {
            final String cache = entry.getKey();
            final boolean copies = words(entry.getValue()).contains("copy-new");
            final String key = key();
            a(cache).put(key, "new");
            nodes.deliver();
            final Cache.ValueWrapper onB = b(cache).get(key);
            if (copies != (onB != null && "new".equals(onB.get()))) {
                failures.add(cache + (copies ? " didn't copy" : " copied") + " a new entry");
            }
        }
        assertEquals("", String.join("\n", failures));
    }

    @Test
    public void aLocalCacheSendsNothing() {
        check(
                "local",
                (cache, failures) -> {
                    final String key = key();
                    b(cache).put(key, "old");
                    a(cache).put(key, "new");
                    a(cache).evict(key);
                    a(cache).clear();
                    nodes.deliver();
                    final Cache.ValueWrapper onB = b(cache).get(key);
                    if (onB == null || !"old".equals(onB.get())) {
                        failures.add(cache);
                    }
                });
    }

    /** Runs the check on every listed cache whose mode has the word, and reports them all. */
    private static void check(String word, BiConsumer<String, List<String>> check) {
        run(word, true, check);
    }

    private static void checkWithout(String word, BiConsumer<String, List<String>> check) {
        run(word, false, check);
    }

    private static void run(String word, boolean with, BiConsumer<String, List<String>> check) {
        final List<String> failures = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, String> entry : listed.entrySet()) {
            final List<String> words = words(entry.getValue());
            if (words.contains("local") && !"local".equals(word)) {
                continue;
            }
            if (words.contains(word) == with) {
                check.accept(entry.getKey(), failures);
                checked++;
            }
        }
        assertTrue(checked > 0, "No listed cache to check");
        assertEquals(
                "",
                String.join("\n", failures),
                "Caches that failed (listed mode "
                        + (with ? "with" : "without")
                        + " '"
                        + word
                        + "')");
    }

    private static List<String> words(String mode) {
        return Arrays.asList(mode.split(" "));
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static List<String> union(Map<String, String> one, Map<String, String> other) {
        final Map<String, String> all = new TreeMap<>(one);
        all.putAll(other);
        return new ArrayList<>(all.keySet());
    }

    private static Map<String, String> readModes() throws IOException {
        final Map<String, String> modes = new TreeMap<>();
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(
                                ClusterCacheInvalidationTest.class.getResourceAsStream(MODES),
                                StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                final int space = line.indexOf(' ');
                assertTrue(space > 0, "No mode in line '" + line + "'");
                modes.put(line.substring(0, space), line.substring(space + 1).trim());
            }
        }
        return modes;
    }

    private static Map<String, String> configuredModes() {
        final Map<String, String> modes = new TreeMap<>();
        for (String name : nodes.a().getCacheNames()) {
            modes.put(name, words(nodes.a().getCache(name).getRegion().getReplication()));
        }
        return modes;
    }

    /** The mode in the words of the list. */
    private static String words(ReplicationMode mode) {
        switch (mode) {
            case LOCAL:
                return "local";
            case REMOVALS:
                return "remove";
            case INVALIDATE:
                return "remove replace";
            case COPY:
                return "remove copy-replaced copy-new";
            default:
                throw new AssertionError(mode);
        }
    }

    private static Cache a(String cache) {
        return CacheLookup.requireCache(nodes.a(), cache);
    }

    private static Cache b(String cache) {
        return CacheLookup.requireCache(nodes.b(), cache);
    }
}
