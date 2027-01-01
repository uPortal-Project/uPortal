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
package org.apereo.portal.adminpages.usermanager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apereo.portal.portletpublishing.xml.MultiChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.MultiChoicePreferenceInput;
import org.apereo.portal.portletpublishing.xml.MultiTextPreferenceInput;
import org.apereo.portal.portletpublishing.xml.Option;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portletpublishing.xml.PreferenceInputType;
import org.apereo.portal.portletpublishing.xml.SingleChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.SingleChoicePreferenceInput;
import org.apereo.portal.portletpublishing.xml.SingleTextPreferenceInput;
import org.apereo.portal.portletpublishing.xml.TextDisplay;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * An attribute of a local account in the form. {@code accountEditAttributes} in {@code
 * userContext.xml} says which attributes the form has, and with which input.
 */
public final class AccountField {

    /** The column {@code UP_PERSON_ATTR_VALUES.ATTR_VALUE}. */
    static final int MAX_LENGTH = 255;

    /** The parameter that lists the attributes in a form, also those that were left empty. */
    static final String SHOWN = "shown";

    static final String PARAMETER_PREFIX = "attribute.";

    /** The inputs that {@code user-manager/account.html} has. */
    enum Input {
        TEXT,
        TEXTAREA,
        TEXTS,
        SELECT,
        RADIO,
        SELECT_MULTIPLE,
        CHECKBOX
    }

    private final String name;
    private final String label;
    private final Input input;
    private final Map<String, String> options = new LinkedHashMap<>();
    private final List<String> stored;
    private List<String> values;

    /**
     * @param stored the values that the account has
     */
    AccountField(Preference preference, List<String> stored) {
        name = preference.getName();
        label = preference.getLabel();
        this.stored = List.copyOf(stored);
        values = this.stored;

        final PreferenceInputType type = preference.getPreferenceInput().getValue();
        if (type instanceof SingleTextPreferenceInput) {
            input =
                    ((SingleTextPreferenceInput) type).getDisplay() == TextDisplay.TEXTAREA
                            ? Input.TEXTAREA
                            : Input.TEXT;
        } else if (type instanceof MultiTextPreferenceInput) {
            input = Input.TEXTS;
        } else if (type instanceof SingleChoicePreferenceInput) {
            final SingleChoicePreferenceInput choice = (SingleChoicePreferenceInput) type;
            input = choice.getDisplay() == SingleChoiceDisplay.RADIO ? Input.RADIO : Input.SELECT;
            addOptions(choice.getOptions());
        } else if (type instanceof MultiChoicePreferenceInput) {
            final MultiChoicePreferenceInput choice = (MultiChoicePreferenceInput) type;
            input =
                    choice.getDisplay() == MultiChoiceDisplay.CHECKBOX
                            ? Input.CHECKBOX
                            : Input.SELECT_MULTIPLE;
            addOptions(choice.getOptions());
        } else {
            throw new IllegalArgumentException("No input for the attribute " + name);
        }
    }

    private void addOptions(List<Option> choices) {
        choices.forEach(option -> options.put(option.getValue(), option.getLabel()));
        // A stored value that is no longer offered stays until the administrator changes it
        stored.forEach(value -> options.putIfAbsent(value, value));
    }

    /**
     * Takes the values from the form. A field with one input shows only the first of several stored
     * values, so the others stay when it comes back unchanged.
     *
     * @throws ResponseStatusException 400 for a value that the field doesn't offer
     */
    void submit(List<String> submitted) {
        final List<String> entered =
                submitted.stream().filter(value -> !value.isBlank()).collect(Collectors.toList());
        if (!options.isEmpty() && !options.keySet().containsAll(entered)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (isMultiple() || !entered.equals(getFirst(stored))) {
            values = isMultiple() ? entered : getFirst(entered);
        }
    }

    private static List<String> getFirst(List<String> values) {
        return values.isEmpty() ? values : values.subList(0, 1);
    }

    boolean isTooLong() {
        return !values.equals(stored)
                && values.stream().anyMatch(value -> value.length() > MAX_LENGTH);
    }

    private boolean isMultiple() {
        return input == Input.TEXTS || input == Input.SELECT_MULTIPLE || input == Input.CHECKBOX;
    }

    public String getName() {
        return name;
    }

    /** The name of the field's parameter. */
    public String getParameter() {
        return PARAMETER_PREFIX + name;
    }

    /** A message key. */
    public String getLabel() {
        return label;
    }

    public String getInput() {
        return input.name();
    }

    /** Whether the field is a group of inputs, each with a label of its own. */
    public boolean isGroup() {
        return input == Input.TEXTS || input == Input.RADIO || input == Input.CHECKBOX;
    }

    /** The choices with their labels, which can be message keys. */
    public Map<String, String> getOptions() {
        return options;
    }

    public List<String> getValues() {
        return values;
    }

    public String getValue() {
        return values.isEmpty() ? "" : values.get(0);
    }
}
