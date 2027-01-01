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
package org.apereo.portal.security.provider;

import java.util.Optional;
import java.util.UUID;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.cache.CacheLookup;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

/**
 * Decides whether a cached answer about permissions may still be used. The marker is one random
 * value in a cache of its own. Each answer is cached together with the marker that was there before
 * anything it depends on was read, and it is used only while that same marker is there.
 *
 * <p>The rule: read the marker first, then the cached answer. If the answer has another marker,
 * compute it again from data read from now on, and cache it with the marker that was read.
 *
 * <p>{@link AuthorizationImpl} removes the marker after it stored a change. The next check puts a
 * new one, so every answer cached under the old marker is out of use at once, in all three caches
 * and however late it is stored: decisions, the policy's answers and permission sets. An answer
 * that was computed from a cached one has the marker its own check read first, and that is never a
 * newer one than the cached answer has. The caches can therefore be emptied in any order, or not at
 * all.
 *
 * <p>The marker's cache sends its removals, so the marker goes on the other nodes too. Each node
 * puts a marker of its own. The marker has no time to live, because its end puts every cached
 * answer out of use. It is read through Spring's {@link Cache} API, so a removal sent by another
 * node is seen without a cache event listener.
 */
final class DecisionCacheMarker {

    static final String CACHE_NAME = "org.apereo.portal.security.provider.DecisionCacheMarker";

    /** The marker's key in its cache. */
    static final String KEY = "marker";

    private final Cache cache;

    DecisionCacheMarker(Cache cache) {
        this.cache = cache;
    }

    static DecisionCacheMarker of(CacheManager cacheManager) {
        return new DecisionCacheMarker(CacheLookup.requireCache(cacheManager, CACHE_NAME));
    }

    /**
     * Returns the marker in the cache, and puts a new one there if there is none. Call it before
     * reading a cached answer, or the permissions and groups that an answer depends on.
     */
    String current() {
        final String present = cache.get(KEY, String.class);
        if (present != null) {
            return present;
        }
        // A plain put is enough. When two checks put a marker at once, the answers of the one whose
        // marker is replaced are computed again.
        final String created = UUID.randomUUID().toString();
        // The change may have been on another node. No answer under the new marker may come from
        // groups that were read ahead before it
        ReadAhead.changed();
        cache.put(KEY, created);
        return created;
    }

    /**
     * Puts every answer cached so far out of use, on this node and, as the cache sends its
     * removals, on the others. Call it after the change is stored.
     */
    void remove() {
        cache.evict(KEY);
    }

    /** The answer cached under this marker, if there is one. */
    static Optional<Boolean> get(Cache answers, Object key, String marker) {
        final Answer answer = answers.get(key, Answer.class);
        return answer != null && answer.marker.equals(marker)
                ? Optional.of(answer.value)
                : Optional.empty();
    }

    /** Caches an answer whose inputs were all read after {@link #current()} returned the marker. */
    static void put(Cache answers, Object key, String marker, boolean value) {
        answers.put(key, new Answer(marker, value));
    }

    private static final class Answer {
        private final String marker;
        private final boolean value;

        Answer(String marker, boolean value) {
            this.marker = marker;
            this.value = value;
        }
    }
}
