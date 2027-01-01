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
package org.apereo.portal.cache.invalidation;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * The caches of a portal and their settings, read from a properties file with one line for each
 * cache:
 *
 * <pre>{@code
 * <name> = size=1000, ttl=300, cluster=invalidate, tagged
 * }</pre>
 *
 * <p>The settings:
 *
 * <ul>
 *   <li>{@code size}: the most entries, or {@code unlimited}. Each cache has it.
 *   <li>{@code ttl}: the seconds an entry lives after it was written, or {@code none} (the default)
 *   <li>{@code tti}: the seconds an entry lives after it was last written or read, or {@code none}
 *       (the default)
 *   <li>{@code cluster}: the {@link ReplicationMode} in lower case, {@code local} by default
 *   <li>{@code tagged}: entries can be removed by tag. A cache with a {@code cluster} setting other
 *       than {@code local} names the types of its tags, separated by spaces, as in {@code
 *       tagged=username}
 *   <li>{@code report-when-full}: an entry dropped because the cache is full is reported
 *   <li>{@code entry-ttl}: an entry can have its own time to live
 *   <li>{@code forward-only}: a copied number replaces only a smaller one
 *   <li>{@code keep-on-clear-all}: a clear of every cache, as after a merge, leaves it as it is
 * </ul>
 *
 * <p>A mistake, such as an unknown setting or a cache listed twice, is an error rather than a cache
 * with other settings than its line seems to say.
 */
public final class CacheRegionList {

    private static final String SIZE = "size";
    private static final String TTL = "ttl";
    private static final String TTI = "tti";
    private static final String CLUSTER = "cluster";
    private static final String TAGGED = "tagged";
    private static final String REPORT_WHEN_FULL = "report-when-full";
    private static final String ENTRY_TTL = "entry-ttl";
    private static final String FORWARD_ONLY = "forward-only";
    private static final String KEEP_ON_CLEAR_ALL = "keep-on-clear-all";

    private static final List<String> WITH_VALUE = Arrays.asList(SIZE, TTL, TTI, CLUSTER, TAGGED);
    private static final List<String> FLAGS =
            Arrays.asList(TAGGED, REPORT_WHEN_FULL, ENTRY_TTL, FORWARD_ONLY, KEEP_ON_CLEAR_ALL);

    /** The settings of each cache by name. A flag's value is empty. */
    private final Map<String, Map<String, String>> caches;

    private CacheRegionList(Map<String, Map<String, String>> caches) {
        this.caches = caches;
        // Fail here, where the mistake is, and not when the caches are built
        caches.forEach((name, settings) -> region(name, settings, null, null));
    }

    /** Reads a list in the format of {@link Properties}, encoded as ISO 8859-1. */
    public static CacheRegionList read(InputStream in) throws IOException {
        final Map<String, String> lines = new LinkedHashMap<>();
        new Properties() {
            private static final long serialVersionUID = 1L;

            @Override
            public synchronized @Nullable Object put(Object name, Object settings) {
                if (lines.put((String) name, (String) settings) != null) {
                    throw new IllegalArgumentException("Cache listed twice: " + name);
                }
                return null;
            }
        }.load(in);
        return new CacheRegionList(Collections.emptyMap()).with(lines);
    }

    /**
     * This list with a site's own settings. For a cache of the list, each setting replaces the
     * list's and the others stay. Another name adds a cache.
     *
     * @param settings the settings by cache name, in the format of the list
     */
    public CacheRegionList with(Map<String, String> settings) {
        final Map<String, Map<String, String>> merged = new TreeMap<>(caches);
        settings.forEach(
                (name, line) -> {
                    final Map<String, String> own =
                            new TreeMap<>(merged.getOrDefault(name, Collections.emptyMap()));
                    own.putAll(parse(name, line));
                    merged.put(name, own);
                });
        return new CacheRegionList(merged);
    }

    public Set<String> getNames() {
        return Collections.unmodifiableSet(caches.keySet());
    }

    /** The caches that a clear of every cache leaves as they are. */
    public Set<String> getKeptOnClearAll() {
        final Set<String> kept = new TreeSet<>();
        caches.forEach(
                (name, settings) -> {
                    if (settings.containsKey(KEEP_ON_CLEAR_ALL)) {
                        kept.add(name);
                    }
                });
        return kept;
    }

    /**
     * @param whenFull called for the entries that a cache with {@code report-when-full} drops
     *     because it is full
     * @param tagger gives the tags of the entries of a {@code tagged} cache
     */
    public List<CacheRegion> toRegions(EvictionListener whenFull, EntryTagger tagger) {
        final List<CacheRegion> regions = new ArrayList<>();
        caches.forEach((name, settings) -> regions.add(region(name, settings, whenFull, tagger)));
        return regions;
    }

    private static Map<String, String> parse(String name, String line) {
        final Map<String, String> settings = new TreeMap<>();
        for (String part : line.split(",", -1)) {
            final String setting = part.trim();
            final int equals = setting.indexOf('=');
            final String key = equals < 0 ? setting : setting.substring(0, equals).trim();
            final String value = equals < 0 ? "" : setting.substring(equals + 1).trim();
            if (!(equals < 0 ? FLAGS : WITH_VALUE).contains(key)) {
                throw new IllegalArgumentException(
                        "Cache "
                                + name
                                + ": '"
                                + setting
                                + "' is not a setting. The settings are "
                                + String.join("=, ", WITH_VALUE)
                                + "=, "
                                + String.join(", ", FLAGS));
            }
            if (settings.put(key, value) != null) {
                throw new IllegalArgumentException("Cache " + name + ": " + key + " is set twice");
            }
        }
        return settings;
    }

    private static CacheRegion region(
            String name,
            Map<String, String> settings,
            @Nullable EvictionListener whenFull,
            @Nullable EntryTagger tagger) {
        final CacheRegion.Builder region = CacheRegion.named(name);
        final String size = settings.get(SIZE);
        if (size == null) {
            throw new IllegalArgumentException("Cache " + name + " has no size");
        }
        if ("unlimited".equals(size)) {
            region.unbounded();
        } else {
            region.maximumSize(number(name, SIZE, size, "unlimited"));
        }
        final Duration timeToLive = duration(name, TTL, settings.get(TTL));
        if (timeToLive != null) {
            region.timeToLive(timeToLive);
        }
        final Duration timeToIdle = duration(name, TTI, settings.get(TTI));
        if (timeToIdle != null) {
            region.timeToIdle(timeToIdle);
        }
        final ReplicationMode mode = mode(name, settings.getOrDefault(CLUSTER, "local"));
        region.replication(mode);
        if (settings.containsKey(ENTRY_TTL)) {
            region.perEntryExpiry();
        }
        if (settings.containsKey(FORWARD_ONLY)) {
            region.forwardOnly();
        }
        if (whenFull != null && settings.containsKey(REPORT_WHEN_FULL)) {
            region.onEviction(whenFull);
        }
        final String tagTypes = settings.get(TAGGED);
        if (tagTypes != null && tagTypes.isEmpty() && mode != ReplicationMode.LOCAL) {
            // Without the types, each removal by tag would go to every node for nothing
            throw new IllegalArgumentException(
                    "Cache "
                            + name
                            + " is not local, so it must name the types of its tags, as in"
                            + " tagged=username");
        }
        if (tagger != null && tagTypes != null) {
            region.taggedBy(tagger);
            if (!tagTypes.isEmpty()) {
                region.tagTypes(Arrays.asList(tagTypes.split("\\s+")));
            }
        }
        return region.build();
    }

    private static @Nullable Duration duration(String name, String key, @Nullable String value) {
        return value == null || "none".equals(value)
                ? null
                : Duration.ofSeconds(number(name, key, value, "none"));
    }

    private static int number(String name, String key, String value, String noLimit) {
        try {
            final int number = Integer.parseInt(value);
            if (number > 0) {
                return number;
            }
        } catch (NumberFormatException e) {
            // Reported below
        }
        throw new IllegalArgumentException(
                "Cache "
                        + name
                        + ": "
                        + key
                        + "="
                        + value
                        + " must be a whole number above 0, or "
                        + noLimit);
    }

    private static ReplicationMode mode(String name, String value) {
        final List<String> modes = new ArrayList<>();
        for (ReplicationMode mode : ReplicationMode.values()) {
            final String word = mode.name().toLowerCase(Locale.ROOT);
            if (word.equals(value)) {
                return mode;
            }
            modes.add(word);
        }
        throw new IllegalArgumentException(
                "Cache " + name + ": cluster=" + value + " must be one of " + modes);
    }
}
