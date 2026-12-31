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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.persondir.source.JdbcAttributeSource;
import org.apereo.portal.utils.ReadAhead;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The people in UP_USER. It has no attributes of theirs but the username. For the people of a
 * {@link ReadAhead} it reads the names together.
 *
 * @since 6.0
 */
public class UserTablePersonAttributeDao implements PersonAttributeSource {

    private final JdbcAttributeSource table;
    private final NamedParameterJdbcOperations jdbcOperations;
    private final Set<String> usernameAttributes;

    /**
     * @param usernameAttributes the attributes that get the username
     */
    public UserTablePersonAttributeDao(DataSource dataSource, Set<String> usernameAttributes) {
        this.table = new JdbcAttributeSource(dataSource, "SELECT USER_NAME FROM UP_USER WHERE {0}");
        table.setQueryAttributeMapping(Map.of(USERNAME, "USER_NAME"));
        table.setResultAttributeMapping(Map.of("USER_NAME", usernameAttributes));
        this.jdbcOperations = new NamedParameterJdbcTemplate(dataSource);
        this.usernameAttributes = usernameAttributes;
    }

    @Override
    public PersonAttributes getPerson(String username) {
        final List<String> rows = ReadAhead.find(this, username, this::readUsernames);
        if (rows != null) {
            return rows.isEmpty() ? null : person(username);
        }
        return table.getPerson(username);
    }

    @Override
    public PeopleFound search(Map<String, List<Object>> query) {
        return table.search(query);
    }

    private Map<String, List<String>> readUsernames(List<String> usernames) {
        final Map<String, List<String>> rows = new HashMap<>();
        jdbcOperations
                .queryForList(
                        "SELECT USER_NAME FROM UP_USER WHERE USER_NAME IN (:usernames)",
                        Collections.singletonMap("usernames", usernames),
                        String.class)
                .forEach(username -> rows.put(username, Collections.singletonList(username)));
        return rows;
    }

    private PersonAttributes person(String username) {
        final Map<String, List<Object>> attributes = new HashMap<>();
        for (final String attribute : usernameAttributes) {
            attributes.put(attribute, Collections.singletonList(username));
        }
        return new SimplePersonAttributes(username, attributes);
    }

    @Override
    public Set<String> getAttributeNames() {
        return table.getAttributeNames();
    }

    @Override
    public Set<String> getSearchableNames() {
        return table.getSearchableNames();
    }
}
