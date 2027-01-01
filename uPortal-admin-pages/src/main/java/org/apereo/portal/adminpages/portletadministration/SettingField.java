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
package org.apereo.portal.adminpages.portletadministration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.portletpublishing.xml.Option;
import org.jspecify.annotations.Nullable;

/** A field for a parameter or a preference of a portlet. */
public final class SettingField {

    /** How the field looks. */
    enum Kind {
        /** The user doesn't see it. */
        HIDDEN,
        TEXT,
        TEXTAREA,
        /** Any number of texts. */
        TEXTS,
        SELECT,
        RADIOS,
        CHECKBOXES
    }

    private final boolean preference;
    private final String key;
    private final String label;
    private final @Nullable String description;
    private final Kind kind;
    private final Map<String, String> options = new LinkedHashMap<>();
    private final List<String> values;
    private final boolean readOnly;

    private SettingField(
            boolean preference,
            String key,
            String label,
            @Nullable String description,
            Kind kind,
            List<Option> options,
            List<String> values,
            boolean readOnly) {
        this.preference = preference;
        this.key = key;
        this.label = label;
        this.description = description;
        this.kind = kind;
        this.values = values;
        this.readOnly = readOnly;
        for (final Option option : options) {
            this.options.put(option.getValue(), option.getLabel());
        }
        // A value that the type doesn't offer would be lost at the next save
        if (!options.isEmpty()) {
            values.forEach(value -> this.options.putIfAbsent(value, value));
        }
    }

    static SettingField parameter(
            String key,
            String label,
            @Nullable String description,
            Kind kind,
            List<Option> options,
            List<String> values) {
        return new SettingField(false, key, label, description, kind, options, values, false);
    }

    static SettingField preference(
            String key,
            String label,
            @Nullable String description,
            Kind kind,
            List<Option> options,
            List<String> values,
            boolean readOnly) {
        return new SettingField(true, key, label, description, kind, options, values, readOnly);
    }

    /** What the user entered, without empty values and with the line breaks of the stored one. */
    List<String> read(List<String> sent) {
        // A browser sends the choices in the order of the form
        if (kind == Kind.CHECKBOXES && new HashSet<>(sent).equals(new HashSet<>(values))) {
            return new ArrayList<>(values);
        }
        final List<String> result = new ArrayList<>();
        for (final String text : sent) {
            final String value = normalize(text);
            if (!value.isEmpty()) {
                result.add(
                        values.stream()
                                .filter(stored -> value.equals(normalize(stored)))
                                .findFirst()
                                .orElse(value));
            }
        }
        return result;
    }

    /**
     * A browser sends a line break of a text area as CR and LF, and drops those of a text field.
     */
    private String normalize(String text) {
        return text.replaceAll("\\R", kind == Kind.TEXT ? "" : "\n");
    }

    boolean isPreference() {
        return preference;
    }

    /** The name of the parameter or preference. */
    public String getKey() {
        return key;
    }

    /** The name of the field in the form. */
    public String getName() {
        return (preference ? "portletPreferences" : "parameters") + "['" + key + "'].value";
    }

    public String getReadOnlyName() {
        return "portletPreferenceReadOnly['" + key + "'].value";
    }

    /** Whether the user can say that the portal's users may not change it. */
    public boolean isLockable() {
        return preference;
    }

    /** A message key or a text. */
    public String getLabel() {
        return label;
    }

    public @Nullable String getDescription() {
        return description;
    }

    public Kind getKind() {
        return kind;
    }

    /** The labels of the choices by value. A label is a message key or a text. */
    public Map<String, String> getOptions() {
        return options;
    }

    /** Whether a list needs a choice of its own for no value. */
    public boolean isMissingBlank() {
        return !options.containsKey("");
    }

    public List<String> getValues() {
        return values;
    }

    /** The first value, or an empty text. */
    public String getValue() {
        return values.isEmpty() ? "" : values.get(0);
    }

    /** The values, and an empty one for the user to fill. */
    public List<String> getValuesAndBlank() {
        final List<String> result = new ArrayList<>(values);
        result.add("");
        return result;
    }

    /** The value as the text of a text area, whose first line break the browser drops. */
    public String inTextArea(String value) {
        return "\n" + value;
    }

    /** How many rows a text area needs for the value, within reason. */
    public int rowsOf(String value) {
        return (int) Math.min(15, Math.max(1, value.lines().count()));
    }

    public boolean isReadOnly() {
        return readOnly;
    }
}
