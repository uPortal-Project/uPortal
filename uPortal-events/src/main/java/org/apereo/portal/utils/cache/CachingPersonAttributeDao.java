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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.IAuthenticationListener;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.portal.utils.SourceFailures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.core.annotation.Order;

/**
 * Keeps the answers of another {@link PersonAttributeSource} in a Spring {@link Cache}. It keeps
 * the answer that nobody was found too.
 *
 * <p>A result that lacks a source, because the source didn't answer, is cached for a shorter time.
 *
 * <p>If several threads ask for the same person at once, one of them asks the sources, and the
 * others wait for its answer or failure.
 *
 * @since 6.0
 */
@Order(-1)
public class CachingPersonAttributeDao implements PersonAttributeSource, IAuthenticationListener {

    /** Stored in the cache in place of a person whom nobody knows. */
    static final String NOBODY = "nobody";

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final PersonAttributeSource source;
    private final SourceAwareCache cache;

    /** The questions that a thread is reading the answer to, by cache key. */
    private final ConcurrentMap<Object, Reading> readings = new ConcurrentHashMap<>();

    private long maxWaitMillis = 10_000;

    public CachingPersonAttributeDao(PersonAttributeSource source, SourceAwareCache cache) {
        this.source = source;
        this.cache = cache;
    }

    /** How long a caller waits for another one's answer before it asks the sources by itself. */
    void setMaxWaitMillis(long maxWaitMillis) {
        this.maxWaitMillis = maxWaitMillis;
    }

    @Override
    public PersonAttributes getPerson(String username) {
        final Object answer =
                cached(
                        keyOf(username),
                        () -> {
                            final PersonAttributes person = source.getPerson(username);
                            return person == null ? NOBODY : person;
                        });
        return answer instanceof PersonAttributes person ? person : null;
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return (PeopleFound) cached(keyOf(query), () -> source.search(query));
    }

    /** Logging out purges the entries with the tag of the user. */
    private static Object keyOf(String username) {
        return CacheKey.builder("getPerson")
                .add(username)
                .addTag(UsernameTaggedCacheEntryPurger.createCacheEntryTag(username))
                .build();
    }

    private static Object keyOf(Map<String, List<Object>> query) {
        final CacheKey.CacheKeyBuilder<String, Serializable> key = CacheKey.builder("search");
        query.forEach((name, values) -> key.put(name, new ArrayList<>(values)));
        final Collection<Object> usernames = query.get(USERNAME);
        if (usernames != null && usernames.size() == 1) {
            key.addTag(
                    UsernameTaggedCacheEntryPurger.createCacheEntryTag(
                            String.valueOf(usernames.iterator().next())));
        }
        return key.build();
    }

    private Object cached(Object cacheKey, Supplier<Object> question) {
        final Optional<Answer> known = this.fromCache(cacheKey);
        if (known.isPresent()) {
            return known.get().get();
        }

        // The portlets of a page ask for the same user at the same time
        final Reading own = new Reading();
        final Reading other = this.readings.putIfAbsent(cacheKey, own);
        if (other != null) {
            final Optional<Answer> answer = other.await(this.maxWaitMillis);
            if (answer.isPresent()) {
                SourceFailures.repeat(answer.get().failedSources);
                return answer.get().get();
            }
            return this.read(cacheKey, other, question).get();
        }
        Answer answer = null;
        try {
            // Another thread can have stored it since the look into the cache
            answer = this.fromCache(cacheKey).orElse(null);
            if (answer == null) {
                answer = this.read(cacheKey, own, question);
            }
            return answer.get();
        } finally {
            // First, so that nobody who comes later gets this failure
            this.readings.remove(cacheKey, own);
            own.finish(answer);
        }
    }

    private Optional<Answer> fromCache(Object cacheKey) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            final Cache.ValueWrapper cached = this.cache.get(cacheKey);
            if (cached == null || cached.get() == null) {
                return Optional.empty();
            }
            logger.debug("Retrieved query from cache. key='{}'", cacheKey);
            return Optional.of(new Answer(cached.get(), failures.getSources(), null));
        }
    }

    /**
     * @param reading the answer is stored only as long as this one is current
     */
    private Answer read(Object cacheKey, Reading reading, Supplier<Object> question) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            try {
                final Object value = question.get();
                this.readings.computeIfPresent(
                        cacheKey,
                        (key, current) -> {
                            if (current == reading) {
                                this.cache.put(key, value, failures);
                                logger.debug("Stored query results in cache. key='{}'", key);
                            }
                            return current;
                        });
                return new Answer(value, failures.getSources(), null);
            } catch (RuntimeException e) {
                return new Answer(null, failures.getSources(), e);
            }
        }
    }

    /** The answer, or the exception, and the sources that failed meanwhile. */
    private static final class Answer {
        private final Object value;
        private final Set<String> failedSources;
        private final RuntimeException failure;

        private Answer(Object value, Set<String> failedSources, RuntimeException failure) {
            this.value = value;
            this.failedSources = failedSources;
            this.failure = failure;
        }

        private Object get() {
            if (failure != null) {
                throw failure;
            }
            return value;
        }
    }

    /** One thread reads, and the others with the same question wait for its answer. */
    private static final class Reading {
        private final Thread reader = Thread.currentThread();
        private final CompletableFuture<Answer> answer = new CompletableFuture<>();

        private void finish(Answer result) {
            if (result != null) {
                answer.complete(result);
            } else {
                answer.cancel(false); // The reader got an Error, or the cache failed
            }
        }

        /**
         * @return empty if the caller has to read by itself: the reader needs too long, or it is
         *     this thread, because a source asked for the same person again
         */
        private Optional<Answer> await(long millis) {
            if (reader == Thread.currentThread()) {
                return Optional.empty();
            }
            try {
                return Optional.of(answer.get(millis, TimeUnit.MILLISECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (TimeoutException | ExecutionException | CancellationException e) {
                return Optional.empty();
            }
        }
    }

    /** Before the listeners for groups, which are made of the attributes. */
    @Override
    public void userAuthenticated(IPerson user) {
        this.removeUserAttributes(user.getUserName());
    }

    /** Forgets the attributes of the user, and the search for this username. */
    public void removeUserAttributes(String username) {
        final List<Object> keys =
                List.of(keyOf(username), keyOf(Map.of(USERNAME, List.of(username))));
        // First, so that a reader with the old answer doesn't store it
        keys.forEach(this.readings::remove);
        ReadAhead.changed();
        keys.forEach(this.cache::evict);
    }

    @Override
    public Set<String> getAttributeNames() {
        return source.getAttributeNames();
    }

    @Override
    public Set<String> getSearchableNames() {
        return source.getSearchableNames();
    }
}
