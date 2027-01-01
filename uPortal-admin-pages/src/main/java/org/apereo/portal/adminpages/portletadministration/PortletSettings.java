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

import jakarta.xml.bind.JAXBElement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.apereo.portal.adminpages.portletadministration.SettingField.Kind;
import org.apereo.portal.portletpublishing.xml.MultiChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.MultiChoicePreferenceInput;
import org.apereo.portal.portletpublishing.xml.MultiTextPreferenceInput;
import org.apereo.portal.portletpublishing.xml.Option;
import org.apereo.portal.portletpublishing.xml.Parameter;
import org.apereo.portal.portletpublishing.xml.PortletPublishingDefinition;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portletpublishing.xml.SingleChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.SingleChoiceParameterInput;
import org.apereo.portal.portletpublishing.xml.SingleChoicePreferenceInput;
import org.apereo.portal.portletpublishing.xml.SingleTextParameterInput;
import org.apereo.portal.portletpublishing.xml.SingleTextPreferenceInput;
import org.apereo.portal.portletpublishing.xml.Step;
import org.apereo.portal.portletpublishing.xml.TextDisplay;
import org.apereo.portal.portlets.Attribute;
import org.apereo.portal.portlets.BooleanAttribute;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.jspecify.annotations.Nullable;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.Errors;

/**
 * The fields that depend on the portlet's type: the parameters and preferences that the type's
 * {@code .cpd.xml} file describes, and every other preference that the portlet has.
 *
 * <p>A form sends the name of each field that it showed as {@value #SHOWN}. Only these are changed,
 * so a browser's Back button doesn't take away what was added in the meantime.
 */
class PortletSettings {

    static final String SHOWN = "shown";

    private final PortletDefinitionForm form;
    private final List<Section> sections = new ArrayList<>();
    private final List<SettingField> preferences = new ArrayList<>();

    PortletSettings(PortletDefinitionForm form, PortletPublishingDefinition type) {
        this.form = form;
        final Set<String> described = new HashSet<>();
        for (final Step step : type.getSteps()) {
            final List<SettingField> fields = new ArrayList<>();
            for (final Parameter parameter : step.getParameters()) {
                fields.add(fieldOf(parameter));
            }
            for (final Preference preference : step.getPreferences()) {
                described.add(preference.getName());
                fields.add(fieldOf(preference));
            }
            // The server keeps the value of a hidden field
            fields.removeIf(field -> field.getKind() == Kind.HIDDEN);
            if (!fields.isEmpty()) {
                sections.add(new Section(step.getName(), step.getDescription(), fields));
            }
        }
        for (final String name : new TreeSet<>(form.getPortletPreferences().keySet())) {
            if (!described.contains(name)) {
                preferences.add(
                        SettingField.preference(
                                name,
                                name,
                                null,
                                Kind.TEXTS,
                                List.of(),
                                valuesOf(name),
                                isReadOnly(name)));
            }
        }
    }

    /** The groups of fields that the type describes. */
    List<Section> getSections() {
        return sections;
    }

    /** The preferences that the type doesn't describe. The user can add and remove them. */
    List<SettingField> getPreferences() {
        return preferences;
    }

    /** Puts what the user entered into the portlet's form. */
    void apply(MultiValueMap<String, String> request) {
        final List<String> shown = request.getOrDefault(SHOWN, List.of());
        for (final SettingField field : getFields()) {
            if (shown.contains(field.getName())) {
                final List<String> values =
                        field.read(request.getOrDefault(field.getName(), List.of()));
                if (field.isPreference()) {
                    form.getPortletPreferences()
                            .put(field.getKey(), new StringListAttribute(values));
                    form.getPortletPreferenceReadOnly()
                            .put(
                                    field.getKey(),
                                    new BooleanAttribute(
                                            request.containsKey(field.getReadOnlyName())));
                } else {
                    form.getParameters()
                            .put(
                                    field.getKey(),
                                    new Attribute(values.isEmpty() ? "" : values.get(0)));
                }
            }
        }
    }

    /** Rejects the parameters that don't fit into their column. */
    void validate(Errors errors) {
        for (final SettingField field : getFields()) {
            for (final String value : field.getValues()) {
                if (!field.isPreference()
                        && value.codePointCount(0, value.length()) > PortletDetails.MAX_PARAMETER) {
                    errors.reject(
                            "admin.portlet-administration.parameter.too.long",
                            new Object[] {field.getKey(), PortletDetails.MAX_PARAMETER},
                            null);
                }
            }
        }
    }

    private List<SettingField> getFields() {
        final List<SettingField> result = new ArrayList<>(preferences);
        sections.forEach(section -> result.addAll(section.getFields()));
        return result;
    }

    private SettingField fieldOf(Parameter parameter) {
        Kind kind = Kind.TEXT;
        List<Option> options = List.of();
        final Object input = valueOf(parameter.getParameterInput());
        if (input instanceof SingleTextParameterInput) {
            kind = kindOf(((SingleTextParameterInput) input).getDisplay());
        } else if (input instanceof SingleChoiceParameterInput) {
            kind = kindOf(((SingleChoiceParameterInput) input).getDisplay());
            options = ((SingleChoiceParameterInput) input).getOptions();
        }
        final Attribute value =
                form.getParameters().containsKey(parameter.getName())
                        ? form.getParameters().get(parameter.getName())
                        : null;
        return SettingField.parameter(
                parameter.getName(),
                parameter.getLabel(),
                parameter.getDescription(),
                kind,
                options,
                value != null && value.getValue() != null ? List.of(value.getValue()) : List.of());
    }

    private SettingField fieldOf(Preference preference) {
        Kind kind = Kind.TEXT;
        List<Option> options = List.of();
        final Object input = valueOf(preference.getPreferenceInput());
        if (input instanceof SingleTextPreferenceInput) {
            kind = kindOf(((SingleTextPreferenceInput) input).getDisplay());
        } else if (input instanceof MultiTextPreferenceInput) {
            kind =
                    ((MultiTextPreferenceInput) input).getDisplay() == TextDisplay.HIDDEN
                            ? Kind.HIDDEN
                            : Kind.TEXTS;
        } else if (input instanceof SingleChoicePreferenceInput) {
            kind = kindOf(((SingleChoicePreferenceInput) input).getDisplay());
            options = ((SingleChoicePreferenceInput) input).getOptions();
        } else if (input instanceof MultiChoicePreferenceInput) {
            final MultiChoiceDisplay display = ((MultiChoicePreferenceInput) input).getDisplay();
            kind = display == MultiChoiceDisplay.HIDDEN ? Kind.HIDDEN : Kind.CHECKBOXES;
            options = ((MultiChoicePreferenceInput) input).getOptions();
        }
        // One field can't show several values, and would store the first one only
        if (valuesOf(preference.getName()).size() > 1) {
            kind = severalOf(kind);
        }
        return SettingField.preference(
                preference.getName(),
                preference.getLabel(),
                preference.getDescription(),
                kind,
                options,
                valuesOf(preference.getName()),
                isReadOnly(preference.getName()));
    }

    private static @Nullable Object valueOf(@Nullable JAXBElement<?> input) {
        return input != null ? input.getValue() : null;
    }

    private static Kind severalOf(Kind kind) {
        switch (kind) {
            case TEXT:
            case TEXTAREA:
                return Kind.TEXTS;
            case SELECT:
            case RADIOS:
                return Kind.CHECKBOXES;
            default:
                return kind;
        }
    }

    private static Kind kindOf(@Nullable TextDisplay display) {
        return display == TextDisplay.HIDDEN
                ? Kind.HIDDEN
                : display == TextDisplay.TEXTAREA ? Kind.TEXTAREA : Kind.TEXT;
    }

    private static Kind kindOf(@Nullable SingleChoiceDisplay display) {
        return display == SingleChoiceDisplay.HIDDEN
                ? Kind.HIDDEN
                : display == SingleChoiceDisplay.RADIO ? Kind.RADIOS : Kind.SELECT;
    }

    // The maps create an entry for each key that get() asks for
    private List<String> valuesOf(String preference) {
        final Map<String, StringListAttribute> all = form.getPortletPreferences();
        return all.containsKey(preference)
                ? List.copyOf(all.get(preference).getValue())
                : List.of();
    }

    private boolean isReadOnly(String preference) {
        final Map<String, BooleanAttribute> all = form.getPortletPreferenceReadOnly();
        return all.containsKey(preference) && all.get(preference).getValue();
    }

    /** A step of the type's {@code .cpd.xml} file. */
    public static final class Section {

        private final String name;
        private final String description;
        private final List<SettingField> fields;

        private Section(String name, String description, List<SettingField> fields) {
            this.name = name;
            this.description = description;
            this.fields = fields;
        }

        /** A message key or a text. */
        public String getName() {
            return name;
        }

        public String getDescription() {
            return description;
        }

        public List<SettingField> getFields() {
            return fields;
        }
    }
}
