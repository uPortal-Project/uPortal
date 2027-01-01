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
package org.apereo.portal.dbmigrate.convert;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.Table;
import org.apereo.portal.io.xml.portlet.WebComponentConversion;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Turns the definitions of framework portlets that web components replaced into Web Component
 * definitions while they are copied (the rule {@code convert-portlets}).
 *
 * <p>The rows to change are worked out from the source before the copy, and set on the table
 * mappings. The copy and the verification both read the source through the mappings, so the
 * verification compares the target with the converted rows, also in a later verify-only run. IDs,
 * and so layouts, permissions, categories and users' preferences, don't change.
 */
@SuppressFBWarnings(
        value = "SQL_INJECTION_SPRING_JDBC",
        justification =
                "The SQL has only quoted names from the database's own metadata; values are bound")
public final class WebComponentConverter {

    private static final String DEFINITIONS = "UP_PORTLET_DEF";
    private static final String PARAMETERS = "UP_PORTLET_DEF_PARAM";
    private static final String TYPES = "UP_PORTLET_TYPE";
    private static final String PREFERENCES = "UP_PORTLET_PREF";
    private static final String PREFERENCE_VALUES = "UP_PORTLET_PREF_VALUES";

    private final MigrationPlan plan;
    private final JdbcTemplate source;
    private final Dialect dialect;

    private WebComponentConverter(MigrationPlan plan, JdbcTemplate source) {
        this.plan = plan;
        this.source = source;
        this.dialect = plan.source().dialect();
    }

    /** Sets the conversion on the plan, with a warning for each setting it can't keep. */
    public static void apply(MigrationPlan plan, JdbcTemplate source) {
        if (plan.table(DEFINITIONS) != null) {
            new WebComponentConverter(plan, source).apply();
        }
    }

    /** One definition to convert. */
    private static final class Definition {
        final long id;
        final String fname;
        final String portlet;
        final Object preferencesId;
        final Map<String, String> parameters = new HashMap<>();
        final Map<String, Long> parameterIds = new HashMap<>();
        final Map<String, List<String>> preferences = new HashMap<>();

        Definition(long id, String fname, String portlet, Object preferencesId) {
            this.id = id;
            this.fname = fname;
            this.portlet = portlet;
            this.preferencesId = preferencesId;
        }
    }

    private void apply() {
        Map<Long, Definition> definitions = definitions();
        if (definitions.isEmpty()) {
            return;
        }
        TableMapping defs = plan.table(DEFINITIONS);
        TableMapping params = plan.table(PARAMETERS);
        TableMapping types = plan.table(TYPES);
        if (params == null || types == null) {
            plan.error(
                    "The definitions of "
                            + definitions.size()
                            + " portlets that web components replaced must be converted, which also"
                            + " changes "
                            + PARAMETERS
                            + " and "
                            + TYPES
                            + "; copy these tables too");
            return;
        }

        long nextParameter = nextId(PARAMETERS, "PARAM_ID");
        List<Long> dropped = new ArrayList<>();
        for (Definition d : definitions.values()) {
            read(d);
            Optional<WebComponentConversion> found =
                    WebComponentConversion.of(d.portlet, d.parameters, d.preferences);
            WebComponentConversion c = found.orElseThrow();
            for (Map.Entry<String, Long> p : d.parameterIds.entrySet()) {
                if (c.getRemovedParameters().contains(p.getKey())
                        || c.getAddedParameters().containsKey(p.getKey())) {
                    dropped.add(p.getValue());
                }
            }
            for (Map.Entry<String, String> p : c.getAddedParameters().entrySet()) {
                Map<String, Object> row = new HashMap<>();
                row.put("PARAM_ID", nextParameter++);
                row.put("PARAM_NAME", p.getKey());
                row.put("PARAM_VAL", p.getValue());
                row.put("PORTLET_DEF_ID", d.id);
                params.addRow(row(params, row));
            }
            defs.note(
                    "portlet "
                            + d.fname
                            + " named the "
                            + d.portlet
                            + " portlet and now shows the web component "
                            + c.getTagName());
            for (String setting : c.getUnsupported()) {
                plan.warn(
                        "portlet "
                                + d.fname
                                + " was converted to the web component "
                                + c.getTagName()
                                + ", which can't honor this setting: "
                                + setting);
            }
        }
        if (!dropped.isEmpty()) {
            StringBuilder ids = new StringBuilder();
            for (Long id : dropped) {
                ids.append(ids.length() == 0 ? "" : ", ").append(id);
            }
            String kept = column(PARAMETERS, "PARAM_ID") + " NOT IN (" + ids + ")";
            params.sourceFilter(
                    params.sourceFilter() == null
                            ? kept
                            : "(" + params.sourceFilter() + ") AND " + kept);
        }

        long typeId = typeId(types);
        int id = index(defs, "PORTLET_DEF_ID");
        int type = index(defs, "PORTLET_TYPE_ID");
        int name = index(defs, "PORTLET_APPLICATION_NAME");
        defs.editRows(
                values -> {
                    if (definitions.containsKey(((Number) values[id]).longValue())) {
                        values[type] = typeId;
                        values[name] = WebComponentConversion.PORTLET_NAME;
                    }
                    return values;
                });
    }

    private Map<Long, Definition> definitions() {
        Map<Long, Definition> found = new TreeMap<>();
        source.query(
                "SELECT "
                        + columns(
                                DEFINITIONS,
                                "PORTLET_DEF_ID",
                                "PORTLET_FNAME",
                                "PORTLET_APPLICATION_NAME",
                                "PORTLET_PREFS_ID",
                                "PORTLET_FRAMEWORK")
                        + " FROM "
                        + table(DEFINITIONS),
                rs -> {
                    if (rs.getBoolean(5)
                            && WebComponentConversion.replacedPortlets()
                                    .contains(rs.getString(3))) {
                        found.put(
                                rs.getLong(1),
                                new Definition(
                                        rs.getLong(1),
                                        rs.getString(2),
                                        rs.getString(3),
                                        rs.getLong(4)));
                    }
                });
        return found;
    }

    private void read(Definition d) {
        source.query(
                "SELECT "
                        + columns(PARAMETERS, "PARAM_ID", "PARAM_NAME", "PARAM_VAL")
                        + " FROM "
                        + table(PARAMETERS)
                        + " WHERE "
                        + column(PARAMETERS, "PORTLET_DEF_ID")
                        + " = ?",
                rs -> {
                    d.parameterIds.put(rs.getString(2), rs.getLong(1));
                    d.parameters.put(rs.getString(2), rs.getString(3));
                },
                d.id);
        Map<Long, String> names = new HashMap<>();
        source.query(
                "SELECT "
                        + columns(PREFERENCES, "PORTLET_PREF_ID", "PREF_NAME")
                        + " FROM "
                        + table(PREFERENCES)
                        + " WHERE "
                        + column(PREFERENCES, "PORTLET_PREFS_ID")
                        + " = ?",
                rs -> {
                    names.put(rs.getLong(1), rs.getString(2));
                },
                d.preferencesId);
        for (Map.Entry<Long, String> name : names.entrySet()) {
            List<String> values = new ArrayList<>();
            source.query(
                    "SELECT "
                            + column(PREFERENCE_VALUES, "PREF_VALUE")
                            + " FROM "
                            + table(PREFERENCE_VALUES)
                            + " WHERE "
                            + column(PREFERENCE_VALUES, "PORTLET_PREF_ID")
                            + " = ? ORDER BY "
                            + column(PREFERENCE_VALUES, "VALUE_ORDER"),
                    rs -> {
                        values.add(preferenceValue(rs.getString(1)));
                    },
                    name.getKey());
            d.preferences.put(name.getValue(), values);
        }
    }

    /** uPortal writes "_" before each value that isn't null (NullSafeStringColumnMapper). */
    private static String preferenceValue(String stored) {
        return stored != null && stored.startsWith("_") ? stored.substring(1) : stored;
    }

    /** The Web Component type of the source, or a new row with the next free ID. */
    private long typeId(TableMapping types) {
        List<Long> existing =
                source.queryForList(
                        "SELECT "
                                + column(TYPES, "TYPE_ID")
                                + " FROM "
                                + table(TYPES)
                                + " WHERE "
                                + column(TYPES, "TYPE_NAME")
                                + " = ?",
                        Long.class,
                        WebComponentConversion.TYPE_NAME);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        long id = nextId(TYPES, "TYPE_ID");
        Map<String, Object> row = new HashMap<>();
        row.put("TYPE_ID", id);
        row.put("ENTITY_VERSION", 0L);
        row.put("TYPE_NAME", WebComponentConversion.TYPE_NAME);
        row.put("TYPE_DESCR", WebComponentConversion.TYPE_DESCRIPTION);
        row.put("TYPE_DEF_URI", WebComponentConversion.TYPE_URI);
        types.addRow(row(types, row));
        types.note("added the portlet type " + WebComponentConversion.TYPE_NAME);
        return id;
    }

    /** The next free ID. The generators are positioned after the copy, above every target ID. */
    private long nextId(String table, String idColumn) {
        Long max =
                source.queryForObject(
                        "SELECT MAX(" + column(table, idColumn) + ") FROM " + table(table),
                        Long.class);
        return max == null ? 1 : max + 1;
    }

    /** A new row as the copy reads one: a value for each sourced column, in mapping order. */
    private static Object[] row(TableMapping m, Map<String, Object> values) {
        List<ColumnMapping> sourced = m.sourcedColumns();
        Object[] row = new Object[sourced.size()];
        for (int i = 0; i < row.length; i++) {
            row[i] = values.get(sourced.get(i).source().key());
        }
        return row;
    }

    private static int index(TableMapping m, String column) {
        List<ColumnMapping> sourced = m.sourcedColumns();
        for (int i = 0; i < sourced.size(); i++) {
            if (sourced.get(i).source().key().equals(column)) {
                return i;
            }
        }
        throw new IllegalStateException(m.source().name() + "." + column + " is not copied");
    }

    private String table(String name) {
        return dialect.qualify(sourceTable(name).name());
    }

    private String columns(String table, String... columns) {
        Collection<String> quoted = new ArrayList<>();
        for (String c : columns) {
            quoted.add(column(table, c));
        }
        return String.join(", ", quoted);
    }

    private String column(String table, String column) {
        return dialect.quote(sourceTable(table).column(column).name());
    }

    private Table sourceTable(String name) {
        Table t = plan.source().table(name);
        if (t == null) {
            throw new IllegalStateException("The source has no table " + name);
        }
        return t;
    }
}
