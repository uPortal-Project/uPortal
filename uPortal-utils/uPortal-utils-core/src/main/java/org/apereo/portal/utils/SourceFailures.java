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

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Notes that a source of groups or user attributes, such as an LDAP directory or Grouper, didn't
 * answer. The code that asked it goes on as if the answer were empty, so a "no" that comes from it
 * isn't certain. A caller that has to know that, because it would delete or cache something, asks
 * inside a {@link Recorder}:
 *
 * <pre>{@code
 * try (SourceFailures.Recorder failures = SourceFailures.record()) {
 *     final boolean member = groupMember.isMemberOf(group);
 *     if (failures.isEmpty()) {
 *         cache.put(key, member);
 *     }
 * }
 * }</pre>
 *
 * <p>A note never changes an answer. The notes belong to the thread. They also go to the recorders
 * around the current one, and they are gone when the outermost one is closed.
 *
 * @since 6.0
 */
@NullMarked
public final class SourceFailures {

    static final long WARN_INTERVAL_MILLIS = 60_000;

    private static final Logger LOGGER = LoggerFactory.getLogger(SourceFailures.class);
    private static final ThreadLocal<@Nullable Recorder> CURRENT = new ThreadLocal<>();
    private static final Map<String, Long> LAST_WARNINGS = new ConcurrentHashMap<>();

    private SourceFailures() {}

    /** Starts to collect the notes of this thread, until the recorder is closed. */
    public static Recorder record() {
        final Recorder recorder = new Recorder(CURRENT.get());
        CURRENT.set(recorder);
        return recorder;
    }

    /** Notes the failure, and logs a warning at most once a minute for each source. */
    public static void add(String source, Throwable failure) {
        if (mayWarn(source, System.currentTimeMillis())) {
            LOGGER.warn(
                    "The source '{}' didn't answer, so the portal goes on without it. Meanwhile it"
                            + " keeps the stored layout of each user who would lose changes: {}",
                    source,
                    failure.toString());
        }
        LOGGER.debug("The source '{}' didn't answer", source, failure);
        repeat(Collections.singleton(source));
    }

    /** Notes failures that an answer from a cache comes with. */
    public static void repeat(Collection<String> sources) {
        for (Recorder recorder = CURRENT.get(); recorder != null; recorder = recorder.outer) {
            recorder.sources.addAll(sources);
        }
    }

    static boolean mayWarn(String source, long now) {
        final Long last = LAST_WARNINGS.get(source);
        if (last == null) {
            return LAST_WARNINGS.putIfAbsent(source, now) == null;
        }
        return now - last >= WARN_INTERVAL_MILLIS && LAST_WARNINGS.replace(source, last, now);
    }

    /** The sources that failed since {@link #record()}, on the thread that called it. */
    public static final class Recorder implements AutoCloseable {
        private final @Nullable Recorder outer;
        private final Set<String> sources = new LinkedHashSet<>();

        private Recorder(@Nullable Recorder outer) {
            this.outer = outer;
        }

        public boolean isEmpty() {
            return sources.isEmpty();
        }

        public Set<String> getSources() {
            return Collections.unmodifiableSet(new LinkedHashSet<>(sources));
        }

        @Override
        public void close() {
            if (outer == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(outer);
            }
        }
    }
}
