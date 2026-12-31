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
package org.apereo.portal.adminpages.personlookup;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.portlet.PortletPreferences;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper.PeopleShown;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.BlankText;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The server's side of {@code person-lookup/lookup.html}. A page's controller puts the {@link View}
 * into the model as {@code lookup}. The template links each person that was found to a path of the
 * page, and the controller of that path gets the person with {@link #find}.
 *
 * <p>A user finds only the people they may view, by the attributes they may view.
 */
@Component
public class PersonLookup {

    private static final PeopleShown NOBODY = new PeopleShown(List.of(), false);

    private final IPersonLookupHelper personLookupHelper;

    public PersonLookup(IPersonLookupHelper personLookupHelper) {
        this.personLookupHelper = personLookupHelper;
    }

    /**
     * What the lookup shows.
     *
     * @param preferences say which attributes the user can search ({@link IPersonLookupHelper})
     * @param attribute the attribute to search, or {@code null} for all of them
     * @param query what the user searches for, or {@code null}
     */
    public View view(
            PortletPreferences preferences,
            @Nullable String attribute,
            @Nullable String query,
            IPerson person) {
        final Set<String> attributes = personLookupHelper.getQueryAttributes(preferences);
        if (attribute == null || attribute.isEmpty()) {
            return new View(attributes, null, query, search(attributes, query, person));
        }
        if (!attributes.contains(attribute)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return new View(attributes, attribute, query, search(Set.of(attribute), query, person));
    }

    /**
     * The person with the user name, with the attributes that the user may view.
     *
     * @throws ResponseStatusException 404 when there is no such person, or the user may not view
     *     them
     */
    public PersonAttributes find(String username, IPerson person) {
        // The person directory would take a * for any text and find other people
        final PersonAttributes found =
                username.contains("*") ? null : personLookupHelper.findPerson(person, username);
        if (found == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return found;
    }

    private PeopleShown search(
            Collection<String> attributes, @Nullable String query, IPerson person) {
        if (query == null || query.isBlank() || attributes.isEmpty()) {
            return NOBODY;
        }
        final Map<String, Object> terms =
                attributes.stream()
                        .collect(Collectors.toMap(Function.identity(), name -> query.trim()));
        try {
            return personLookupHelper.findPeople(person, terms);
        } catch (IllegalArgumentException e) {
            // The user may view none of the attributes, so no search is left
            return NOBODY;
        }
    }

    /** What the template shows. */
    public static final class View {

        private final Set<String> attributes;
        private final @Nullable String attribute;
        private final @Nullable String query;
        private final PeopleShown results;

        private View(
                Set<String> attributes,
                @Nullable String attribute,
                @Nullable String query,
                PeopleShown results) {
            this.attributes = attributes;
            this.attribute = attribute;
            this.query = query == null || query.isBlank() ? null : query;
            this.results = results;
        }

        /** The attributes that the user can choose to search. */
        public Set<String> getAttributes() {
            return attributes;
        }

        public @Nullable String getAttribute() {
            return attribute;
        }

        /** What the user searched for, or {@code null} before the first search. */
        public @Nullable String getQuery() {
            return query;
        }

        public List<PersonAttributes> getResults() {
            return results.people();
        }

        /** Whether more people match than the results have. */
        public boolean isMore() {
            return results.more();
        }

        /** The display name, or the user name of a person whose display name shows nothing. */
        public String name(PersonAttributes person) {
            final Object name = person.getAttributeValue("displayName");
            return name == null || BlankText.looksBlank(name.toString())
                    ? person.getName()
                    : name.toString();
        }
    }
}
