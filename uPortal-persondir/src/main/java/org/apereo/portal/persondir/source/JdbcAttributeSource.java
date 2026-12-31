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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcUtils;

/**
 * People from a database, with a row for each person. The columns are the attributes. {@link
 * NameValueJdbcAttributeSource} is for a table with a row for each attribute.
 *
 * @since 6.0
 */
public class JdbcAttributeSource extends MappedAttributeSource {

    private final JdbcTemplate jdbcTemplate;
    private final String queryTemplate;
    private Map<String, @Nullable CaseMode> caseInsensitiveDataAttributes = Collections.emptyMap();

    /**
     * @param queryTemplate a query with {0} in the place of the condition for the person or the
     *     search, as in <code>SELECT * FROM people WHERE {0}</code>. The condition comes in
     *     parentheses
     */
    public JdbcAttributeSource(DataSource dataSource, String queryTemplate) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.queryTemplate = queryTemplate;
    }

    @Override
    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "The query and the names of the columns are settings of the site, and the values"
                            + " are parameters")
    protected List<Entry> read(List<Criterion> criteria, @Nullable String username) {
        final List<String> conditions = new ArrayList<>();
        final List<Object> arguments = new ArrayList<>();
        for (final Criterion criterion : criteria) {
            final String value = criterion.value();
            final boolean pattern = criterion.wildcards() && value.contains(WILDCARD);
            conditions.add(column(criterion.name()) + (pattern ? " LIKE ?" : " = ?"));
            arguments.add(pattern ? value.replace(WILDCARD, "%") : value);
        }
        final String condition = String.join(" " + getQueryType() + " ", conditions);
        final String sql = queryTemplate.replace("{0}", "(" + condition + ")");
        logger.debug("Asking {} with {}", sql, arguments);
        return entries(
                jdbcTemplate.query(sql, (row, number) -> columns(row), arguments.toArray()),
                username);
    }

    /**
     * @param rows the values of each row by the name of the column, in any case. A column without a
     *     value has an empty list
     */
    protected List<Entry> entries(List<Map<String, List<Object>>> rows, @Nullable String username) {
        final List<Entry> entries = new ArrayList<>();
        for (final Map<String, List<Object>> row : rows) {
            row.values().removeIf(List::isEmpty);
            entries.add(new Entry(null, row));
        }
        return entries;
    }

    private static Map<String, List<Object>> columns(ResultSet row) throws SQLException {
        final Map<String, List<Object>> columns = Entry.attributesInAnyCase();
        final ResultSetMetaData names = row.getMetaData();
        for (int i = 1; i <= names.getColumnCount(); i++) {
            columns.put(
                    JdbcUtils.lookupColumnName(names, i),
                    values(JdbcUtils.getResultSetValue(row, i)));
        }
        return columns;
    }

    private static List<Object> values(@Nullable Object value) throws SQLException {
        if (value == null) {
            return Collections.emptyList();
        }
        return value instanceof Array array
                ? Arrays.asList((Object[]) array.getArray())
                : Collections.singletonList(value);
    }

    private String column(String name) {
        if (!caseInsensitiveDataAttributes.containsKey(name)) {
            return name;
        }
        return switch (modeOf(caseInsensitiveDataAttributes.get(name))) {
            case LOWER -> "lower(" + name + ")";
            case UPPER -> "upper(" + name + ")";
            case NONE -> name;
        };
    }

    /**
     * The columns that are compared in another case, with the SQL function lower or upper. Set the
     * attributes with {@link #setCaseInsensitiveQueryAttributes(Map)} too, so that the value has
     * the same case. No value takes the default mode.
     */
    public void setCaseInsensitiveDataAttributes(Map<String, @Nullable CaseMode> columns) {
        caseInsensitiveDataAttributes = columns;
    }

    public void setCaseInsensitiveDataAttributesAsCollection(Collection<String> columns) {
        caseInsensitiveDataAttributes = inDefaultMode(columns);
    }
}
