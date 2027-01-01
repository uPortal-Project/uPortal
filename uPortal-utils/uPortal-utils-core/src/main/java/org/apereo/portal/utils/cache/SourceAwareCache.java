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

import java.util.Set;
import org.apereo.portal.utils.SourceFailures;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.SimpleValueWrapper;

/**
 * Two caches for one kind of answer. Those that were given while a source didn't answer go to the
 * second one, which keeps them for a short time, and come back with the note of {@link
 * SourceFailures}. So the source isn't asked again for each question, and the right answer is there
 * soon after it is back.
 *
 * @since 6.0
 */
@NullMarked
public final class SourceAwareCache {

    private static final String INCOMPLETE = ".incomplete";

    private final Cache complete;
    private final Cache incomplete;

    public SourceAwareCache(Cache complete, Cache incomplete) {
        this.complete = complete;
        this.incomplete = incomplete;
    }

    /** The cache with that name, and the one with {@code .incomplete} after it. */
    public static SourceAwareCache require(CacheManager cacheManager, String cacheName) {
        return new SourceAwareCache(
                CacheLookup.requireCache(cacheManager, cacheName),
                CacheLookup.requireCache(cacheManager, cacheName + INCOMPLETE));
    }

    public Cache.@Nullable ValueWrapper get(Object key) {
        final Cache.ValueWrapper cached = complete.get(key);
        if (cached != null) {
            return cached;
        }
        final IncompleteAnswer answer = incomplete.get(key, IncompleteAnswer.class);
        if (answer == null) {
            return null;
        }
        SourceFailures.repeat(answer.sources);
        return new SimpleValueWrapper(answer.value);
    }

    /**
     * @param failures of the sources that the value depends on
     */
    public void put(Object key, @Nullable Object value, SourceFailures.Recorder failures) {
        if (failures.isEmpty()) {
            complete.put(key, value);
        } else {
            incomplete.put(key, new IncompleteAnswer(value, failures.getSources()));
        }
    }

    public void evict(Object key) {
        complete.evict(key);
        incomplete.evict(key);
    }

    private static final class IncompleteAnswer {
        private final @Nullable Object value;
        private final Set<String> sources;

        private IncompleteAnswer(@Nullable Object value, Set<String> sources) {
            this.value = value;
            this.sources = sources;
        }
    }
}
