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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

/**
 * People from a database, with a row for each attribute: one column has its name and another one
 * its value. An attribute with several rows has several values.
 *
 * @since 6.0
 */
public class NameValueJdbcAttributeSource extends JdbcAttributeSource {

    private Map<String, Set<String>> nameValueColumnMappings = Collections.emptyMap();

    /**
     * @see JdbcAttributeSource#JdbcAttributeSource(DataSource, String)
     */
    public NameValueJdbcAttributeSource(DataSource dataSource, String queryTemplate) {
        super(dataSource, queryTemplate);
    }

    @Override
    protected List<Entry> entries(List<Map<String, List<Object>>> rows, @Nullable String username) {
        final Map<String, Map<String, List<Object>>> people = new LinkedHashMap<>();
        boolean leftOut = false;
        for (final Map<String, List<Object>> row : rows) {
            final String person = usernameIn(row, username);
            if (person == null) {
                leftOut = true;
                continue;
            }
            final Map<String, List<Object>> attributes =
                    people.computeIfAbsent(person, name -> Entry.attributesInAnyCase());
            nameValueColumnMappings.forEach(
                    (nameColumn, valueColumns) -> {
                        for (final Object name : column(row, nameColumn)) {
                            final List<Object> values =
                                    attributes.computeIfAbsent(
                                            name.toString(), key -> new ArrayList<>());
                            valueColumns.forEach(column -> values.addAll(column(row, column)));
                        }
                    });
        }
        if (leftOut) {
            logger.warn("The source has rows without a username, which are left out");
        }
        final List<Entry> entries = new ArrayList<>();
        people.forEach((name, attributes) -> entries.add(new Entry(name, attributes)));
        return entries;
    }

    private @Nullable String usernameIn(Map<String, List<Object>> row, @Nullable String asked) {
        final String configured = getUnmappedUsernameAttribute();
        if (configured != null && row.containsKey(configured)) {
            return firstOf(column(row, configured));
        }
        return asked != null ? asked : firstOf(row.get(USERNAME));
    }

    private static List<Object> column(Map<String, List<Object>> row, String name) {
        final List<Object> values = row.get(name);
        if (values == null) {
            throw new IllegalStateException(
                    "The query of the source has no column '" + name + "', but " + row.keySet());
        }
        return values;
    }

    /**
     * The columns with the names of attributes.
     *
     * @param mappings from the column with the name to the one with the value, or to several
     */
    public void setNameValueColumnMappings(Map<String, ?> mappings) {
        final Map<String, Set<String>> parsed = AttributeMapping.parse(mappings);
        parsed.forEach(
                (name, values) -> {
                    if (values.contains(name) || values.stream().anyMatch(StringUtils::isBlank)) {
                        throw new IllegalArgumentException(
                                "The column '" + name + "' needs a column with its value");
                    }
                });
        nameValueColumnMappings = parsed;
    }
}
