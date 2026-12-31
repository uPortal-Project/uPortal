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
package org.apereo.portal.persondir;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.persondir.source.AttributeMapping;
import org.apereo.portal.utils.ReadAhead;
import org.springframework.dao.support.DataAccessUtils;

/**
 * The people with a local account of uPortal. They can have any attribute, also one that no mapping
 * names.
 */
public class LocalAccountPersonAttributeDao implements PersonAttributeSource {

    private static final String DISPLAY_NAME = "displayName";

    private ILocalAccountDao localAccountDao;
    private Map<String, Set<String>> resultAttributeMapping = Collections.emptyMap();
    private Set<String> searchableNames = Collections.emptySet();

    public void setLocalAccountDao(ILocalAccountDao localAccountDao) {
        this.localAccountDao = localAccountDao;
    }

    /** The attributes that a search page offers for these people. */
    public void setSearchableNames(Set<String> searchableNames) {
        this.searchableNames = searchableNames;
    }

    /**
     * Further names for attributes. They don't take the place of an attribute that the account has.
     *
     * @see AttributeMapping#parse(Map)
     */
    public void setResultAttributeMapping(Map<String, ?> resultAttributeMapping) {
        this.resultAttributeMapping = AttributeMapping.parse(resultAttributeMapping);
    }

    @Override
    public PersonAttributes getPerson(String username) {
        final LocalAccountQuery query = new LocalAccountQuery();
        query.setUserName(username);
        final List<ILocalAccountPerson> readAhead =
                ReadAhead.find(this, username, this::readPeople);
        final ILocalAccountPerson account =
                DataAccessUtils.singleResult(
                        readAhead != null ? readAhead : localAccountDao.getPeople(query));
        return account == null ? null : attributesOf(account);
    }

    private Map<String, List<ILocalAccountPerson>> readPeople(List<String> usernames) {
        return localAccountDao.getPeopleByName(usernames).stream()
                .collect(Collectors.groupingBy(ILocalAccountPerson::getName));
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        final LocalAccountQuery accountQuery = new LocalAccountQuery();
        query.forEach(
                (name, values) -> {
                    final List<String> texts =
                            values.stream()
                                    .filter(Objects::nonNull)
                                    .map(Object::toString)
                                    .filter(StringUtils::isNotBlank)
                                    .toList();
                    if (texts.isEmpty()) {
                        return;
                    }
                    if (USERNAME.equals(name)) {
                        accountQuery.setUserName(texts.get(0));
                    } else {
                        accountQuery.setAttribute(name, texts);
                    }
                });
        if (accountQuery.getName() == null && accountQuery.getAttributes().isEmpty()) {
            return PeopleFound.nobody();
        }
        final Set<PersonAttributes> people = new LinkedHashSet<>();
        for (final ILocalAccountPerson account : localAccountDao.getPeople(accountQuery)) {
            people.add(attributesOf(account));
        }
        return PeopleFound.all(people);
    }

    private PersonAttributes attributesOf(ILocalAccountPerson account) {
        final Map<String, List<Object>> attributes = new LinkedHashMap<>(account.getAttributes());
        attributes.put(USERNAME, Collections.singletonList(account.getName()));
        if (StringUtils.isBlank(first(attributes, DISPLAY_NAME))) {
            final String name = first(attributes, "givenName") + " " + first(attributes, "sn");
            attributes.put(DISPLAY_NAME, Collections.singletonList(name.stripLeading()));
        }
        final Map<String, List<Object>> further = new LinkedHashMap<>();
        resultAttributeMapping.forEach(
                (name, others) -> {
                    if (attributes.containsKey(name)) {
                        others.forEach(other -> further.put(other, attributes.get(name)));
                    }
                });
        further.forEach(attributes::putIfAbsent);
        return new SimplePersonAttributes(account.getName(), attributes);
    }

    /**
     * @return the first value, or an empty text
     */
    private static String first(Map<String, List<Object>> attributes, String name) {
        final List<Object> values = attributes.get(name);
        return values == null || values.isEmpty() ? "" : String.valueOf(values.get(0));
    }

    /** The names of all attributes that an account has now, and those of the mapping. */
    @Override
    public Set<String> getAttributeNames() {
        final Set<String> names = new HashSet<>(localAccountDao.getCurrentAttributeNames());
        resultAttributeMapping.values().forEach(names::addAll);
        names.add(DISPLAY_NAME);
        return names;
    }

    @Override
    public Set<String> getSearchableNames() {
        return searchableNames;
    }
}
