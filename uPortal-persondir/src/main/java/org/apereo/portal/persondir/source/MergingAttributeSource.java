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
package org.apereo.portal.persondir.source;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.portal.utils.SourceGate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

/**
 * Makes one answer of the answers of several sources, which it asks in the order of the list.
 *
 * <p>A source that fails is left out, and {@link SourceFailures} notes it. One that can't be
 * reached isn't asked for a while, so that not everybody waits for it.
 *
 * @since 6.0
 */
public class MergingAttributeSource implements PersonAttributeSource {

    /** What happens if two sources have the same attribute of a person. */
    public enum SameAttribute {
        /** The values of the first source stay. */
        FIRST_COUNTS,
        /** The values of the last source take their place. */
        LAST_COUNTS,
        /** The attribute has the values of all sources. */
        ALL_COUNT
    }

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private List<PersonAttributeSource> sources = Collections.emptyList();
    private Map<PersonAttributeSource, String> sourceNames = Collections.emptyMap();
    private SameAttribute sameAttribute = SameAttribute.FIRST_COUNTS;
    private Duration pauseAfterFailure = Duration.ofSeconds(10);
    private volatile int order;

    // By identity: a source can have an equals() of its own
    private final Map<PersonAttributeSource, SourceGate> gates =
            Collections.synchronizedMap(new IdentityHashMap<>());

    public void setSources(List<? extends PersonAttributeSource> sources) {
        this.sources = List.copyOf(sources);
    }

    public List<PersonAttributeSource> getSources() {
        return sources;
    }

    /** The bean names of the sources, for the log. */
    public void setSourceNames(Map<PersonAttributeSource, String> sourceNames) {
        this.sourceNames = sourceNames;
    }

    /** The default is that the first source counts. */
    public void setSameAttribute(SameAttribute sameAttribute) {
        this.sameAttribute = sameAttribute;
    }

    /** How long nobody asks a source that couldn't be reached. Zero turns this off. */
    public void setPauseAfterFailure(Duration pauseAfterFailure) {
        this.pauseAfterFailure = pauseAfterFailure;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    @Override
    public int getOrder() {
        return order;
    }

    @Override
    public @Nullable PersonAttributes getPerson(String username) {
        PersonAttributes merged = null;
        for (final PersonAttributeSource source : sources) {
            final PersonAttributes person =
                    ask(source, true, question -> question.getPerson(username));
            if (person == null) {
                continue;
            }
            // A database can find the account "Sam" for "sam". Another name is another person,
            // whose attributes nobody else may get
            if (merged != null && !merged.getName().equalsIgnoreCase(person.getName())) {
                throw new IncorrectResultSizeDataAccessException(
                        "The sources have different people for '" + username + "'", 1, 2);
            }
            merged = merged == null ? person : merge(merged, person);
        }
        return merged;
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        // As in getPerson, one user name in another case is the same person
        final Map<String, PersonAttributes> people =
                isForOnePerson(query)
                        ? new TreeMap<>(String.CASE_INSENSITIVE_ORDER)
                        : new LinkedHashMap<>();
        boolean complete = true;
        for (final PersonAttributeSource source : sources) {
            final PeopleFound found = ask(source, false, question -> question.search(query));
            if (found != null) {
                complete &= found.complete();
                for (final PersonAttributes person : found.people()) {
                    people.merge(person.getName(), person, this::merge);
                }
            }
        }
        return new PeopleFound(new LinkedHashSet<>(people.values()), complete);
    }

    private static boolean isForOnePerson(Map<String, List<Object>> query) {
        final List<Object> usernames = query.get(USERNAME);
        return usernames != null
                && usernames.size() == 1
                && !String.valueOf(usernames.get(0)).contains(WILDCARD);
    }

    private PersonAttributes merge(PersonAttributes first, PersonAttributes second) {
        final Map<String, List<Object>> attributes = new LinkedHashMap<>(attributesOf(first));
        attributesOf(second)
                .forEach(
                        (name, values) -> {
                            switch (sameAttribute) {
                                case FIRST_COUNTS -> attributes.putIfAbsent(name, values);
                                case LAST_COUNTS -> attributes.put(name, values);
                                case ALL_COUNT ->
                                        attributes.merge(name, values, MergingAttributeSource::all);
                            }
                        });
        return new SimplePersonAttributes(first.getName(), attributes);
    }

    /** A site's own class can have null in place of an empty list. */
    private static Map<String, List<Object>> attributesOf(PersonAttributes person) {
        return new SimplePersonAttributes(person.getName(), person.getAttributes()).getAttributes();
    }

    private static List<Object> all(List<Object> first, List<Object> second) {
        final List<Object> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    /**
     * @param onePerson whether the question is about one person. A search can be slow without the
     *     source being away
     * @return null if the source has no answer
     */
    private <T> @Nullable T ask(
            PersonAttributeSource source,
            boolean onePerson,
            Function<PersonAttributeSource, @Nullable T> question) {
        final String name = nameOf(source);
        final SourceGate gate =
                gates.computeIfAbsent(
                        source,
                        key -> new SourceGate(name, pauseAfterFailure, System::nanoTime, logger));
        try (SourceGate.Question asked = gate.ask()) {
            if (asked == null) {
                SourceFailures.repeat(Collections.singleton(name));
                return null;
            }
            try {
                final T answer = question.apply(source);
                asked.answered();
                return answer;
            } catch (RuntimeException e) {
                if (onePerson && asked.failed(e)) {
                    SourceFailures.repeat(Collections.singleton(name)); // The gate has logged it
                } else {
                    SourceFailures.add(name, e);
                }
                return null;
            }
        }
    }

    private String nameOf(PersonAttributeSource source) {
        final String name = sourceNames.get(source);
        return name != null ? name : source.getClass().getSimpleName();
    }

    @Override
    public Set<String> getAttributeNames() {
        return names(PersonAttributeSource::getAttributeNames);
    }

    @Override
    public Set<String> getSearchableNames() {
        return names(PersonAttributeSource::getSearchableNames);
    }

    private Set<String> names(Function<PersonAttributeSource, Set<String>> kind) {
        final Set<String> names = new LinkedHashSet<>();
        for (final PersonAttributeSource source : sources) {
            try {
                names.addAll(kind.apply(source));
            } catch (RuntimeException e) {
                logger.warn("'{}' didn't say what attributes it has", nameOf(source), e);
            }
        }
        return names;
    }
}
