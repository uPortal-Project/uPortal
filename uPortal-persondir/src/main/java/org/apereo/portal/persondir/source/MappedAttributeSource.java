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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.support.DataAccessUtils;

/**
 * A source whose attributes have other names than in the portal, such as the columns of a table or
 * the attributes of a directory. Two maps translate them: {@link #setQueryAttributeMapping(Map)}
 * for questions and {@link #setResultAttributeMapping(Map)} for answers.
 *
 * @since 6.0
 */
public abstract class MappedAttributeSource implements PersonAttributeSource {

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    /** Null if the source has the same names as the portal */
    private @Nullable Map<String, Set<String>> queryAttributeMapping;

    /** Null if the source has the same names as the portal */
    private @Nullable Map<String, Set<String>> resultAttributeMapping;

    private @Nullable String unmappedUsernameAttribute;
    private boolean requireAllQueryAttributes;
    private QueryType queryType = QueryType.AND;
    private int order;

    private Map<String, @Nullable CaseMode> caseInsensitiveQueryAttributes = Collections.emptyMap();
    private Map<String, @Nullable CaseMode> caseInsensitiveResultAttributes =
            Collections.emptyMap();
    private CaseMode defaultCaseCanonicalizationMode = CaseMode.LOWER;
    private CaseMode usernameCaseCanonicalizationMode = CaseMode.NONE;
    private Locale caseCanonicalizationLocale = Locale.getDefault();

    /**
     * A part of a search.
     *
     * @param name as the source calls it
     * @param wildcards whether a * in the value stands for any text
     */
    protected record Criterion(String name, String value, boolean wildcards) {}

    /**
     * Reads the entries that match the criteria, all of them or one, as {@link #getQueryType()}
     * says. The names of the attributes are the ones of the source, in any case.
     *
     * @param criteria at least one
     * @param username who is asked for, or null in a search for several people
     */
    protected abstract List<Entry> read(List<Criterion> criteria, @Nullable String username);

    /**
     * Reads the entries for a search. A source with a limit overrides this.
     *
     * @see #read(List, String)
     */
    protected Answer readSome(List<Criterion> criteria, @Nullable String username) {
        return new Answer(read(criteria, username), true);
    }

    /**
     * @param complete false if the source has more entries that match
     */
    protected record Answer(List<Entry> entries, boolean complete) {
        // A subclass in another package can't call a protected one
        public Answer {}
    }

    /**
     * What a source knows about a person. An attribute without a value has an empty list.
     *
     * @param username null if the source hasn't found it out
     */
    protected record Entry(@Nullable String username, Map<String, List<Object>> attributes) {

        // A subclass in another package can't call a protected one
        public Entry {}

        /** An entry whose names are found in any case. */
        public static Map<String, List<Object>> attributesInAnyCase() {
            return new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        }
    }

    @Override
    public @Nullable PersonAttributes getPerson(String username) {
        final String name = username.trim();
        if (name.isEmpty()) {
            return null;
        }
        final List<Criterion> criteria = new ArrayList<>();
        for (final String attribute : namesInSource(USERNAME)) {
            criteria.add(
                    new Criterion(
                            attribute,
                            changeCase(USERNAME, name, caseInsensitiveQueryAttributes),
                            false));
        }
        if (criteria.isEmpty() || (requireAllQueryAttributes && getSearchableNames().size() > 1)) {
            return null;
        }
        return DataAccessUtils.singleResult(people(read(criteria, name), name));
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        final Map<String, List<String>> texts = new LinkedHashMap<>();
        query.forEach(
                (name, values) -> {
                    final List<String> given = new ArrayList<>();
                    for (final Object value : values) {
                        if (value != null && StringUtils.isNotBlank(value.toString())) {
                            given.add(value.toString());
                        }
                    }
                    texts.put(name, given);
                });
        if (requireAllQueryAttributes && !texts.keySet().containsAll(getSearchableNames())) {
            return PeopleFound.nobody();
        }

        final List<Criterion> byName = new ArrayList<>();
        final List<Criterion> byOthers = new ArrayList<>();
        texts.forEach(
                (name, values) -> {
                    for (final String attribute : namesInSource(name)) {
                        for (final String value : values) {
                            final String asked =
                                    changeCase(name, value, caseInsensitiveQueryAttributes);
                            (name.equals(USERNAME) ? byName : byOthers)
                                    .add(new Criterion(attribute, asked, true));
                        }
                    }
                });
        final List<String> usernames = texts.getOrDefault(USERNAME, Collections.emptyList());
        final boolean onePerson =
                !byName.isEmpty() && usernames.size() == 1 && !usernames.get(0).contains(WILDCARD);
        final String username = onePerson ? usernames.get(0).trim() : null;
        if (username == null || byOthers.isEmpty() || queryType == QueryType.AND) {
            byName.addAll(byOthers);
            return byName.isEmpty() ? PeopleFound.nobody() : find(byName, username);
        }
        // Somebody whom another attribute has found can have another username
        final PeopleFound named = find(byName, username);
        final PeopleFound others = find(byOthers, null);
        final Map<String, PersonAttributes> people = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        named.people().forEach(person -> people.put(person.getName(), person));
        // The name of the second answer is as the source spells it
        others.people()
                .forEach(
                        person ->
                                people.merge(
                                        person.getName(),
                                        person,
                                        (asked, found) ->
                                                new SimplePersonAttributes(
                                                        found.getName(), asked.getAttributes())));
        return new PeopleFound(
                new LinkedHashSet<>(people.values()), named.complete() && others.complete());
    }

    /**
     * @param username the one of everybody who matches, or null
     */
    private PeopleFound find(List<Criterion> criteria, @Nullable String username) {
        final Answer answer = readSome(criteria, username);
        return new PeopleFound(people(answer.entries(), username), answer.complete());
    }

    private Set<String> namesInSource(String name) {
        return queryAttributeMapping == null
                ? Set.of(name)
                : queryAttributeMapping.getOrDefault(name, Collections.emptySet());
    }

    private Set<PersonAttributes> people(List<Entry> entries, @Nullable String username) {
        final Set<PersonAttributes> people = new LinkedHashSet<>();
        for (final Entry entry : entries) {
            final Map<String, List<Object>> attributes = withNamesOfThePortal(entry.attributes());
            final String name = usernameOf(entry, attributes, username);
            if (name == null) {
                logger.warn(
                        "The source has a person without a username, who is left out. It gives {}",
                        attributes.keySet());
            } else {
                people.add(
                        new SimplePersonAttributes(
                                usernameCaseCanonicalizationMode.apply(
                                        name, caseCanonicalizationLocale),
                                attributes));
            }
        }
        return people;
    }

    private @Nullable String usernameOf(
            Entry entry, Map<String, List<Object>> attributes, @Nullable String asked) {
        String name = null;
        if (unmappedUsernameAttribute != null) {
            name = firstOf(entry.attributes().get(unmappedUsernameAttribute));
        }
        if (name == null) {
            name = entry.username() != null ? entry.username() : asked;
        }
        if (name == null) {
            name = firstOf(entry.attributes().get(USERNAME));
        }
        return name != null ? name : firstOf(attributes.get(USERNAME));
    }

    static @Nullable String firstOf(@Nullable List<Object> values) {
        return values == null || values.isEmpty() || values.get(0) == null
                ? null
                : values.get(0).toString();
    }

    private Map<String, List<Object>> withNamesOfThePortal(Map<String, List<Object>> found) {
        final Map<String, List<Object>> attributes = new LinkedHashMap<>();
        if (resultAttributeMapping == null) {
            found.forEach((name, values) -> attributes.put(name, inCase(name, values)));
            return attributes;
        }
        resultAttributeMapping.forEach(
                (nameInSource, names) -> {
                    final List<Object> values = found.get(nameInSource);
                    if (values != null) {
                        for (final String name : names) {
                            attributes.put(name, inCase(name, values));
                        }
                    }
                });
        return attributes;
    }

    private List<Object> inCase(String name, List<Object> values) {
        if (!caseInsensitiveResultAttributes.containsKey(name)) {
            return values;
        }
        final List<Object> changed = new ArrayList<>();
        for (final Object value : values) {
            changed.add(
                    value instanceof String text
                            ? changeCase(name, text, caseInsensitiveResultAttributes)
                            : value);
        }
        return changed;
    }

    private String changeCase(String name, String text, Map<String, @Nullable CaseMode> modes) {
        return modes.containsKey(name)
                ? modeOf(modes.get(name)).apply(text, caseCanonicalizationLocale)
                : text;
    }

    /**
     * @param mode null for the default one
     */
    protected final CaseMode modeOf(@Nullable CaseMode mode) {
        return mode == null ? defaultCaseCanonicalizationMode : mode;
    }

    @Override
    public Set<String> getAttributeNames() {
        final Set<String> names = new LinkedHashSet<>();
        if (resultAttributeMapping != null) {
            resultAttributeMapping.values().forEach(names::addAll);
        }
        return names;
    }

    @Override
    public Set<String> getSearchableNames() {
        return queryAttributeMapping == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(queryAttributeMapping.keySet());
    }

    /** The names of the attributes to read from the source, or null for all. */
    protected final @Nullable Set<String> getWantedAttributes() {
        if (resultAttributeMapping == null) {
            return null;
        }
        final Set<String> wanted = new LinkedHashSet<>(resultAttributeMapping.keySet());
        if (unmappedUsernameAttribute != null) {
            wanted.add(unmappedUsernameAttribute);
        }
        return wanted;
    }

    /**
     * What the source can be searched by.
     *
     * @param mapping from the name in the portal to the one in the source, or to several
     */
    public void setQueryAttributeMapping(@Nullable Map<String, ?> mapping) {
        queryAttributeMapping = mapping == null ? null : AttributeMapping.parse(mapping);
    }

    /**
     * What to take from the source.
     *
     * @param mapping from the name in the source to the one in the portal, or to several. No value
     *     keeps the name
     */
    public void setResultAttributeMapping(@Nullable Map<String, ?> mapping) {
        resultAttributeMapping = mapping == null ? null : AttributeMapping.parse(mapping);
    }

    /**
     * The attribute of the source with the username, for people who are found by something else.
     */
    public void setUnmappedUsernameAttribute(@Nullable String unmappedUsernameAttribute) {
        this.unmappedUsernameAttribute = unmappedUsernameAttribute;
    }

    protected final @Nullable String getUnmappedUsernameAttribute() {
        return unmappedUsernameAttribute;
    }

    /** Whether to answer only a question that has each attribute of the query mapping. */
    public void setRequireAllQueryAttributes(boolean requireAllQueryAttributes) {
        this.requireAllQueryAttributes = requireAllQueryAttributes;
    }

    /** Whether people have to match all parts of a search, which is the default, or one. */
    public void setQueryType(QueryType queryType) {
        this.queryType = queryType;
    }

    protected final QueryType getQueryType() {
        return queryType;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    @Override
    public int getOrder() {
        return order;
    }

    /**
     * The attributes, by their name in the portal, whose case is changed before the source is asked
     * for them. No value takes the default mode.
     */
    public void setCaseInsensitiveQueryAttributes(Map<String, @Nullable CaseMode> attributes) {
        caseInsensitiveQueryAttributes = attributes;
    }

    /**
     * The attributes, by their name in the portal, whose values are changed in case. No value takes
     * the default mode.
     */
    public void setCaseInsensitiveResultAttributes(Map<String, @Nullable CaseMode> attributes) {
        caseInsensitiveResultAttributes = attributes;
    }

    public void setCaseInsensitiveQueryAttributesAsCollection(Collection<String> attributes) {
        caseInsensitiveQueryAttributes = inDefaultMode(attributes);
    }

    public void setCaseInsensitiveResultAttributesAsCollection(Collection<String> attributes) {
        caseInsensitiveResultAttributes = inDefaultMode(attributes);
    }

    protected static Map<String, @Nullable CaseMode> inDefaultMode(Collection<String> attributes) {
        final Map<String, @Nullable CaseMode> modes = new LinkedHashMap<>();
        attributes.forEach(attribute -> modes.put(attribute, null));
        return modes;
    }

    /** The default is lower case. */
    public void setDefaultCaseCanonicalizationMode(CaseMode mode) {
        defaultCaseCanonicalizationMode = mode;
    }

    /** What to do with the username of the people found. The default leaves it as it is. */
    public void setUsernameCaseCanonicalizationMode(CaseMode mode) {
        usernameCaseCanonicalizationMode = mode;
    }

    public void setCaseCanonicalizationLocale(Locale locale) {
        caseCanonicalizationLocale = locale;
    }
}
