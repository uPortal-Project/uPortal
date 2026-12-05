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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.Element;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.ConfigurationFactory;
import net.sf.ehcache.config.FactoryConfiguration;
import net.sf.ehcache.distribution.CacheReplicator;
import net.sf.ehcache.event.CacheEventListenerAdapter;
import net.sf.ehcache.event.NotificationScope;
import net.sf.ehcache.util.PropertyUtil;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.cache.Cache;
import org.springframework.cache.ehcache.EhCacheCacheManager;

/**
 * What a change to a cache on one node does to the same cache on the other nodes of a cluster, for
 * every cache of ehcache.xml (G1, G3 and G4 of notes/p4-3-plan.md, section 2).
 *
 * <p>cluster-cache-modes.txt lists each cache with its mode. One test checks the configuration
 * against that list, and the others check each mode's behavior on two nodes through Spring's {@link
 * Cache} API, which uPortal keeps through the cache provider switch (ADR 0005). {@link TwoNodes} is
 * the only part tied to Ehcache 2 and its JGroups replicator. The switch gives it a new
 * implementation and keeps the list and the tests.
 */
public class ClusterCacheInvalidationTest {

    private static final String MODES = "cluster-cache-modes.txt";

    @ClassRule public static final TemporaryFolder DISK_STORES = new TemporaryFolder();

    private static Map<String, String> listed;
    private static TwoNodes nodes;

    @BeforeClass
    public static void setUp() throws IOException {
        listed = readModes();
        nodes = new EhcacheTwoNodes(DISK_STORES);
    }

    @AfterClass
    public static void tearDown() {
        if (nodes != null) {
            nodes.close();
        }
    }

    @Before
    public void forgetEarlierMessages() {
        nodes.deliver();
    }

    @Test
    public void everyCacheHasItsListedMode() {
        final Map<String, String> configured = nodes.modes();
        assertTrue("Found only " + configured.size() + " caches", configured.size() >= 100);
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
                "Caches whose behavior on the other nodes of a cluster differs from "
                        + MODES
                        + ". Change the configuration back, or change the list on purpose",
                "",
                String.join("\n", differences));
    }

    /** G3: the other nodes forget the key even when the node that removes it never had it. */
    @Test
    public void aRemovalReachesTheOtherNodesAlsoWhenTheSenderHasNoEntry() {
        check(
                "remove",
                (cache, failures) -> {
                    final String key = key();
                    nodes.b(cache).put(key, "old");
                    nodes.a(cache).evict(key);
                    nodes.deliver();
                    if (nodes.b(cache).get(key) != null) {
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
                    nodes.a(cache).put(key, "old");
                    nodes.b(cache).put(key, "old");
                    nodes.deliver();
                    nodes.a(cache).evict(key);
                    nodes.deliver();
                    if (nodes.b(cache).get(key) != null) {
                        failures.add(cache);
                    }
                });
    }

    /** G4: a clear empties the cache on the other nodes, whatever keys each node holds. */
    @Test
    public void aClearEmptiesTheCacheOnTheOtherNodes() {
        check(
                "remove",
                (cache, failures) -> {
                    final String onlyOnB = key();
                    final String onBoth = key();
                    nodes.b(cache).put(onlyOnB, "old");
                    nodes.a(cache).put(onBoth, "old");
                    nodes.b(cache).put(onBoth, "old");
                    nodes.deliver();
                    nodes.a(cache).clear();
                    nodes.deliver();
                    if (nodes.b(cache).get(onlyOnB) != null || nodes.b(cache).get(onBoth) != null) {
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
                    nodes.a(cache).put(key, "old");
                    nodes.b(cache).put(key, "old");
                    nodes.deliver();
                    nodes.a(cache).put(key, "new");
                    nodes.deliver();
                    if (nodes.b(cache).get(key) != null) {
                        failures.add(cache);
                    }
                });
    }

    /**
     * The modes without "replace" or "copy-replaced" keep the other nodes' entry when one node
     * replaces it. For the two permission decision caches that is safe, because a permission change
     * removes their entries (notes/permission-race.md).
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
                    nodes.a(cache).put(key, "old");
                    nodes.b(cache).put(key, "old");
                    nodes.deliver();
                    nodes.a(cache).put(key, "new");
                    nodes.deliver();
                    final Cache.ValueWrapper onB = nodes.b(cache).get(key);
                    if (onB == null || !"old".equals(onB.get())) {
                        failures.add(cache);
                    }
                });
    }

    /**
     * A replaced value reaches the other nodes as a copy. The AggrEvents update timestamps need it:
     * Hibernate serves a cached query result only while no table it reads has a newer change time,
     * and a node without the newest time keeps serving old results.
     */
    @Test
    public void aReplacedEntryIsCopiedWithCopyReplaced() {
        check(
                "copy-replaced",
                (cache, failures) -> {
                    final String key = key();
                    nodes.a(cache).put(key, "old");
                    nodes.b(cache).put(key, "old");
                    nodes.deliver();
                    nodes.a(cache).put(key, "new");
                    nodes.deliver();
                    final Cache.ValueWrapper onB = nodes.b(cache).get(key);
                    if (onB == null || !"new".equals(onB.get())) {
                        failures.add(cache);
                    }
                });
    }

    /** G1: each node computes its own entries. Only "copy-new" sends the value. */
    @Test
    public void aNewEntryReachesTheOtherNodesOnlyWithCopyNew() {
        final List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> entry : listed.entrySet()) {
            final String cache = entry.getKey();
            final boolean copies = words(entry.getValue()).contains("copy-new");
            final String key = key();
            nodes.a(cache).put(key, "new");
            nodes.deliver();
            final Cache.ValueWrapper onB = nodes.b(cache).get(key);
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
                    nodes.b(cache).put(key, "old");
                    nodes.a(cache).put(key, "new");
                    nodes.a(cache).evict(key);
                    nodes.a(cache).clear();
                    nodes.deliver();
                    final Cache.ValueWrapper onB = nodes.b(cache).get(key);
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
        assertTrue("No listed cache to check", checked > 0);
        assertEquals(
                "Caches that failed (listed mode "
                        + (with ? "with" : "without")
                        + " '"
                        + word
                        + "')",
                "",
                String.join("\n", failures));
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
                assertTrue("No mode in line '" + line + "'", space > 0);
                modes.put(line.substring(0, space), line.substring(space + 1).trim());
            }
        }
        return modes;
    }

    /** Two nodes of a cluster, each with every cache of the portal. */
    interface TwoNodes extends AutoCloseable {
        /** Each cache's mode as the configuration sets it, in the words of the list. */
        Map<String, String> modes();

        Cache a(String cache);

        Cache b(String cache);

        /** Delivers on node B what node A sent, in order, and drops what B sent. */
        void deliver();

        @Override
        void close();
    }

    /**
     * Two Ehcache 2 cache managers built from ehcache.xml. Each JGroups replicator is replaced by a
     * recorder that keeps what JGroupsCacheReplicator would send. {@link #deliver()} applies it as
     * JGroupsCacheReceiver does. The events come from Ehcache itself, such as the removal of a key
     * the cache doesn't hold (G3).
     *
     * <p>Limits: the keys and values are strings. The real replicator skips a key or value that
     * can't be serialized and only logs a warning, so a cache whose real keys can't be serialized
     * would pass here and still not reach the other nodes.
     */
    static final class EhcacheTwoNodes implements TwoNodes {
        private final Map<String, String> modes = new TreeMap<>();
        private final CacheManager ehcacheA;
        private final CacheManager ehcacheB;
        private final EhCacheCacheManager springA;
        private final EhCacheCacheManager springB;
        private final Recorder fromA;
        private final Recorder fromB;

        EhcacheTwoNodes(TemporaryFolder diskStores) throws IOException {
            final Configuration configA = ehcacheXml("a", diskStores);
            final Map<String, Properties> replicated = takeOutJGroups(configA);
            final Configuration configB = ehcacheXml("b", diskStores);
            takeOutJGroups(configB);
            for (CacheConfiguration cache : configA.getCacheConfigurations().values()) {
                modes.put(cache.getName(), mode(replicated.get(cache.getName())));
            }
            ehcacheA = new CacheManager(configA);
            ehcacheB = new CacheManager(configB);
            springA = new EhCacheCacheManager(ehcacheA);
            springA.afterPropertiesSet();
            springB = new EhCacheCacheManager(ehcacheB);
            springB.afterPropertiesSet();
            fromA = new Recorder(replicated, ehcacheA);
            fromB = new Recorder(replicated, ehcacheB);
        }

        private static Configuration ehcacheXml(String node, TemporaryFolder diskStores)
                throws IOException {
            final Configuration configuration =
                    ConfigurationFactory.parseConfiguration(
                            ClusterCacheInvalidationTest.class.getResource(
                                    "/properties/ehcache.xml"));
            configuration.setName(
                    ClusterCacheInvalidationTest.class.getSimpleName()
                            + "-"
                            + node
                            + "-"
                            + UUID.randomUUID());
            configuration.getDiskStoreConfiguration().setPath(diskStores.newFolder().getPath());
            configuration.getCacheManagerPeerProviderFactoryConfiguration().clear();
            configuration.getCacheManagerPeerListenerFactoryConfigurations().clear();
            return configuration;
        }

        /** Takes the JGroups replicators out, and returns each one's settings by cache. */
        private static Map<String, Properties> takeOutJGroups(Configuration configuration) {
            final Map<String, Properties> replicated = new TreeMap<>();
            for (CacheConfiguration cache : configuration.getCacheConfigurations().values()) {
                for (Iterator<?> listeners = cache.getCacheEventListenerConfigurations().iterator();
                        listeners.hasNext(); ) {
                    final FactoryConfiguration<?> listener =
                            (FactoryConfiguration<?>) listeners.next();
                    if (listener.getFullyQualifiedClassPath().contains(".jgroups.")) {
                        replicated.put(
                                cache.getName(),
                                PropertyUtil.parseProperties(
                                        listener.getProperties(), listener.getPropertySeparator()));
                        listeners.remove();
                    }
                }
            }
            return replicated;
        }

        /**
         * JGroupsCacheReplicatorFactory's defaults (ehcache-jgroups3replication 1.7.4):
         * replicateUpdatesViaCopy is false unless given, the other settings true.
         */
        private static boolean setting(Properties replicator, String name) {
            final String byDefault = "replicateUpdatesViaCopy".equals(name) ? "false" : "true";
            return PropertyUtil.parseBoolean(replicator.getProperty(name, byDefault).trim());
        }

        static String mode(Properties replicator) {
            if (replicator == null) {
                return "local";
            }
            final List<String> words = new ArrayList<>();
            if (setting(replicator, "replicateRemovals")) {
                words.add("remove");
            }
            if (setting(replicator, "replicateUpdates")) {
                words.add(
                        setting(replicator, "replicateUpdatesViaCopy")
                                ? "copy-replaced"
                                : "replace");
            }
            // The factory has no setting for how puts are sent: they are always copied
            if (setting(replicator, "replicatePuts")) {
                words.add("copy-new");
            }
            return words.isEmpty() ? "sends-nothing" : String.join(" ", words);
        }

        @Override
        public Map<String, String> modes() {
            return modes;
        }

        @Override
        public Cache a(String cache) {
            return cache(springA, cache);
        }

        @Override
        public Cache b(String cache) {
            return cache(springB, cache);
        }

        private static Cache cache(EhCacheCacheManager manager, String name) {
            final Cache cache = manager.getCache(name);
            assertNotNull("No cache " + name, cache);
            return cache;
        }

        @Override
        public void deliver() {
            for (Message message : fromA.drain()) {
                message.applyTo(ehcacheB.getEhcache(message.cache));
            }
            fromB.drain();
        }

        @Override
        public void close() {
            ehcacheA.shutdown();
            ehcacheB.shutdown();
        }
    }

    /** One event JGroups sends: a removal, a "remove all", or a copy of an element. */
    private static final class Message {
        private final String cache;
        private final Serializable key; // null: every entry
        private final Serializable value; // not null: a copy

        Message(String cache, Serializable key, Serializable value) {
            this.cache = cache;
            this.key = key;
            this.value = value;
        }

        /** What JGroupsCacheReceiver does with it, without notifying the replicators again. */
        void applyTo(Ehcache target) {
            if (value != null) {
                target.put(new Element(key, value), true);
            } else if (key == null) {
                target.removeAll(true);
            } else {
                target.remove(key, true);
            }
        }
    }

    /**
     * Stands in for JGroupsCacheReplicator on each replicated cache of one node, and records what
     * it would send, in order.
     */
    private static final class Recorder extends CacheEventListenerAdapter
            implements CacheReplicator {
        private final Map<String, Properties> replicated;
        private final List<Message> sent = new ArrayList<>();

        Recorder(Map<String, Properties> replicated, CacheManager node) {
            this.replicated = replicated;
            for (String cache : replicated.keySet()) {
                node.getEhcache(cache)
                        .getCacheEventNotificationService()
                        .registerListener(this, NotificationScope.LOCAL);
            }
        }

        synchronized List<Message> drain() {
            final List<Message> messages = new ArrayList<>(sent);
            sent.clear();
            return messages;
        }

        private boolean replicates(Ehcache cache, String property) {
            return EhcacheTwoNodes.setting(replicated.get(cache.getName()), property);
        }

        private synchronized void send(Ehcache cache, Object key, Object value) {
            sent.add(
                    new Message(
                            cache.getName(),
                            key == null ? null : copy(key),
                            value == null ? null : copy(value)));
        }

        @Override
        public void notifyElementPut(Ehcache cache, Element element) {
            if (replicates(cache, "replicatePuts")) {
                send(cache, element.getObjectKey(), element.getObjectValue());
            }
        }

        @Override
        public void notifyElementUpdated(Ehcache cache, Element element) {
            if (replicates(cache, "replicateUpdates")) {
                send(
                        cache,
                        element.getObjectKey(),
                        replicates(cache, "replicateUpdatesViaCopy")
                                ? element.getObjectValue()
                                : null);
            }
        }

        @Override
        public void notifyElementRemoved(Ehcache cache, Element element) {
            if (replicates(cache, "replicateRemovals")) {
                send(cache, element.getObjectKey(), null);
            }
        }

        @Override
        public void notifyRemoveAll(Ehcache cache) {
            if (replicates(cache, "replicateRemovals")) {
                send(cache, null, null);
            }
        }

        @Override
        public boolean isReplicateUpdatesViaCopy() {
            return false;
        }

        @Override
        public boolean notAlive() {
            return false;
        }

        @Override
        public boolean alive() {
            return true;
        }

        /** As the other node receives it: serialized and read back. */
        private static Serializable copy(Object object) {
            try {
                final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                    out.writeObject(object);
                }
                try (ObjectInputStream in =
                        new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                    return (Serializable) in.readObject();
                }
            } catch (IOException | ClassNotFoundException e) {
                throw new AssertionError("JGroups cannot send " + object, e);
            }
        }
    }
}
