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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.utils.cache.SourceAwareCache;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

/**
 * Tells the sources of people or groups which ones the current thread is about to ask for, such as
 * the members of a group. A source that can read many at once then reads the next ones together.
 * Everything between it and the caller works as for a single one, and so does a source that doesn't
 * look here, such as LDAP.
 *
 * <pre>
 * try (ReadAhead ahead = ReadAhead.of(usernames)) {
 *     for (String username : usernames) { ... personAttributeDao.getPerson(username) ... }
 * }
 * </pre>
 *
 * @since 6.0
 */
@NullMarked
public final class ReadAhead implements AutoCloseable {

    /** Oracle takes no more than 1,000 values in a list */
    static final int CHUNK = 500;

    /**
     * After a change, reads start with so few and double. If people sign in all the time, most of a
     * full read would be dropped before anybody asks for it.
     */
    private static final int CHUNK_AFTER_A_CHANGE = 10;

    private static final Logger LOGGER = LoggerFactory.getLogger(ReadAhead.class);
    private static final ThreadLocal<@Nullable ReadAhead> CURRENT = new ThreadLocal<>();
    private static final AtomicLong CHANGES = new AtomicLong();

    private final @Nullable ReadAhead outer = CURRENT.get();
    private final List<String> names;
    private final Map<String, Integer> positions = new HashMap<>();
    private final Map<Object, Rows<?>> rowsBySource = new HashMap<>();
    private final Set<Object> failed = new HashSet<>();
    private @Nullable Answers answers;

    private ReadAhead(Collection<String> names) {
        this.names = new ArrayList<>(names);
        for (int i = 0; i < this.names.size(); i++) {
            positions.putIfAbsent(this.names.get(i), i);
        }
    }

    /**
     * @param names in the order in which this thread is going to ask for them
     */
    public static ReadAhead of(Collection<String> names) {
        final ReadAhead ahead = new ReadAhead(names);
        CURRENT.set(ahead);
        return ahead;
    }

    /** Drops what was read ahead anywhere, because a person or a group changed. */
    public static void changed() {
        CHANGES.incrementAndGet();
    }

    /**
     * Whether the current thread said that it is going to ask for this name. A cache that other
     * servers evict from doesn't keep its rows: they can be older than an eviction, which reaches
     * that cache but not the rows here.
     */
    public static boolean covers(String name) {
        final ReadAhead ahead = CURRENT.get();
        return ahead != null && ahead.positions.containsKey(name);
    }

    /**
     * Keeps an answer that isn't cached because of {@link #covers}, for this list and until
     * something changes. The same member can come again, and a source such as Grouper is then asked
     * once.
     */
    @SuppressWarnings("unchecked")
    public static <T> T keep(Object key, Supplier<T> reader) {
        final ReadAhead ahead = CURRENT.get();
        if (ahead == null) {
            return reader.get();
        }
        Answers answers = ahead.answers;
        if (answers == null || answers.changes != CHANGES.get()) {
            answers = new Answers(CHANGES.get()); // Before the read
            ahead.answers = answers;
        }
        final Cache.ValueWrapper cached = answers.cache.get(key);
        final @Nullable T kept = cached != null ? (T) cached.get() : null;
        if (kept != null) {
            return kept;
        }
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final T answer = reader.get();
            answers.cache.put(key, answer, failures);
            return answer;
        }
    }

    /**
     * Called by a source when it is asked for a single name.
     *
     * @param source the caller, or a value that tells its different questions apart
     * @param reader reads the rows of up to {@link #CHUNK} names, by the name as it is stored
     * @return the rows of this name, or null if the source has to read them by itself
     */
    @SuppressWarnings("unchecked")
    public static <T> @Nullable List<T> find(
            Object source, String name, Function<List<String>, Map<String, List<T>>> reader) {
        final ReadAhead ahead = CURRENT.get();
        final Integer position = ahead != null ? ahead.positions.get(name) : null;
        if (ahead == null || position == null || ahead.failed.contains(source)) {
            return null;
        }
        Rows<T> rows = (Rows<T>) ahead.rowsBySource.get(source);
        if (rows == null || rows.changes != CHANGES.get()) {
            // Before the read
            rows = new Rows<>(CHANGES.get(), rows == null ? CHUNK : CHUNK_AFTER_A_CHANGE);
            ahead.rowsBySource.put(source, rows);
        }
        if (!rows.names.contains(name)) {
            // From this name on, and then the ones before it that weren't read. In whatever order
            // the names are asked for, no name is read twice and each read but the last is full,
            // until something changes
            final List<String> next =
                    Stream.concat(
                                    ahead.names.subList(position, ahead.names.size()).stream(),
                                    ahead.names.subList(0, position).stream())
                            .filter(Predicate.not(rows.names::contains))
                            .distinct()
                            .limit(rows.chunk)
                            .collect(Collectors.toList());
            try {
                rows.add(next, reader.apply(next));
            } catch (RuntimeException e) {
                // If the source is away, its own query for this name says so
                LOGGER.debug("{} can't read {} names at once", source, next.size(), e);
                ahead.failed.add(source);
                return null;
            }
        }
        return rows.find(name);
    }

    @Override
    public void close() {
        if (outer != null) {
            CURRENT.set(outer);
        } else {
            CURRENT.remove();
        }
    }

    private static final class Answers {
        private final long changes;
        private final SourceAwareCache cache =
                new SourceAwareCache(
                        new ConcurrentMapCache("answers"), new ConcurrentMapCache("incomplete"));

        private Answers(long changes) {
            this.changes = changes;
        }
    }

    /** All that a source has read ahead. */
    private static final class Rows<T> {
        private final long changes;
        private final Set<String> names = new HashSet<>();
        private final Map<String, List<T>> rows = new HashMap<>();

        /** How many names to read next. */
        private int chunk;

        /**
         * The names of the rows by their plain form. Many databases find "Sam" for "sam", and a
         * table can have both.
         */
        private final Map<String, Set<String>> storedNames = new HashMap<>();

        /** Whether a row has a name that a database can find for names we can't foresee. */
        private boolean uncertain;

        private Rows(long changes, int chunk) {
            this.changes = changes;
            this.chunk = chunk;
        }

        private void add(List<String> read, Map<String, List<T>> found) {
            names.addAll(read);
            chunk = Math.min(CHUNK, 2 * chunk);
            rows.putAll(found);
            for (final String name : found.keySet()) {
                final String plain = plain(name);
                storedNames.computeIfAbsent(plain, key -> new HashSet<>()).add(name);
                uncertain |= !isAscii(plain);
            }
        }

        /** Null if a row with another spelling may belong to the name. Only the source knows. */
        private @Nullable List<T> find(String name) {
            final String plain = plain(name);
            if (uncertain || !isAscii(plain)) {
                return null;
            }
            final Set<String> stored = storedNames.getOrDefault(plain, Set.of());
            if (stored.isEmpty()) {
                return Collections.emptyList();
            }
            return stored.equals(Set.of(name)) ? rows.get(name) : null;
        }

        /** Without case, accents and spaces at the end, which a database can ignore. */
        private static String plain(String name) {
            return Normalizer.normalize(name, Normalizer.Form.NFKD)
                    .replaceAll("\\p{M}+", "")
                    .toLowerCase(Locale.ROOT)
                    .trim();
        }

        /**
         * A database can also take a German sharp s for ss, and each has its own rules for this.
         */
        private static boolean isAscii(String plain) {
            return plain.chars().allMatch(c -> c < 128);
        }
    }
}
