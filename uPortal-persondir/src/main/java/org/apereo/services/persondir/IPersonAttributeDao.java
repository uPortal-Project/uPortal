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
package org.apereo.services.persondir;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.springframework.dao.support.DataAccessUtils;

/**
 * The interface of attribute sources in uPortal 5. A site's own source that implements it still
 * works: the portal asks it through the methods of {@link PersonAttributeSource}, which are at the
 * end.
 *
 * @deprecated since 6.0. Implement {@link PersonAttributeSource}.
 */
@Deprecated
public interface IPersonAttributeDao
        extends PersonAttributeSource, Comparable<IPersonAttributeDao> {

    String WILDCARD = PersonAttributeSource.WILDCARD;
    Pattern WILDCARD_PATTERN = Pattern.compile(Pattern.quote(WILDCARD));

    IPersonAttributes getPerson(String uid, IPersonAttributeDaoFilter filter);

    Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
            Map<String, List<Object>> query, IPersonAttributeDaoFilter filter);

    Set<String> getPossibleUserAttributeNames(IPersonAttributeDaoFilter filter);

    Set<String> getAvailableQueryAttributes(IPersonAttributeDaoFilter filter);

    /** Not called by the portal. */
    default Set<IPersonAttributes> getPeople(
            Map<String, Object> query, IPersonAttributeDaoFilter filter) {
        final Map<String, List<Object>> values = new LinkedHashMap<>();
        query.forEach((name, value) -> values.put(name, Collections.singletonList(value)));
        return getPeopleWithMultivaluedAttributes(values, filter);
    }

    /** Not called by the portal. */
    default Map<String, List<Object>> getMultivaluedUserAttributes(
            Map<String, List<Object>> seed, IPersonAttributeDaoFilter filter) {
        throw new UnsupportedOperationException("Use getPeopleWithMultivaluedAttributes");
    }

    /** Not called by the portal. */
    default Map<String, List<Object>> getMultivaluedUserAttributes(
            String uid, IPersonAttributeDaoFilter filter) {
        throw new UnsupportedOperationException("Use getPerson");
    }

    /** Not called by the portal. */
    default Map<String, Object> getUserAttributes(
            Map<String, Object> seed, IPersonAttributeDaoFilter filter) {
        throw new UnsupportedOperationException("Use getPeople");
    }

    /** Not called by the portal. */
    default Map<String, Object> getUserAttributes(String uid, IPersonAttributeDaoFilter filter) {
        throw new UnsupportedOperationException("Use getPerson");
    }

    default String[] getId() {
        return new String[] {getClass().getSimpleName()};
    }

    default boolean isEnabled() {
        return true;
    }

    @Override
    default int compareTo(IPersonAttributeDao other) {
        return Integer.compare(getOrder(), other.getOrder());
    }

    /**
     * Asks {@link #getPeopleWithMultivaluedAttributes(Map, IPersonAttributeDaoFilter)}, as uPortal
     * 5 does for one person too.
     */
    @Override
    default PersonAttributes getPerson(String username) {
        final PersonAttributes person =
                DataAccessUtils.singleResult(search(Map.of(USERNAME, List.of(username))).people());
        return person == null || person.getName() != null
                ? person
                : new SimplePersonAttributes(username, person.getAttributes());
    }

    @Override
    default PeopleFound search(Map<String, List<Object>> query) {
        final Set<IPersonAttributes> people =
                isEnabled() ? getPeopleWithMultivaluedAttributes(query, null) : null;
        return people == null ? PeopleFound.nobody() : PeopleFound.all(people);
    }

    @Override
    default Set<String> getAttributeNames() {
        final Set<String> names = getPossibleUserAttributeNames(null);
        return names == null ? Collections.emptySet() : names;
    }

    @Override
    default Set<String> getSearchableNames() {
        final Set<String> names = getAvailableQueryAttributes(null);
        return names == null ? Collections.emptySet() : names;
    }
}
