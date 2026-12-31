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

import static org.junit.jupiter.api.Assertions.*;

import jakarta.xml.bind.JAXBContext;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.portletadministration.SettingField.Kind;
import org.apereo.portal.portletpublishing.xml.PortletPublishingDefinition;
import org.apereo.portal.portlets.Attribute;
import org.apereo.portal.portlets.BooleanAttribute;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.BeanPropertyBindingResult;

/** The fields of a type that has one of every kind. */
public class PortletSettingsTest {

    private final PortletDefinitionForm form = new PortletDefinitionForm();
    private final MultiValueMap<String, String> request = new LinkedMultiValueMap<>();
    private PortletPublishingDefinition type;

    static PortletPublishingDefinition everyField() throws Exception {
        try (InputStream xml =
                PortletSettingsTest.class.getResourceAsStream(
                        "/portletadministration/every-field.cpd.xml")) {
            return (PortletPublishingDefinition)
                    JAXBContext.newInstance(PortletPublishingDefinition.class)
                            .createUnmarshaller()
                            .unmarshal(xml);
        }
    }

    @BeforeEach
    public void setUp() throws Exception {
        type = everyField();
        form.setChannelPublishingDefinition(type);
    }

    private void send(String field, String... values) {
        request.add(PortletSettings.SHOWN, field);
        for (final String value : values) {
            request.add(field, value);
        }
    }

    private void apply() {
        new PortletSettings(form, type).apply(request);
        request.clear();
    }

    private List<String> preference(String name) {
        return form.getPortletPreferences().get(name).getValue();
    }

    @Test
    public void hasAFieldForEachSettingButTheHiddenOnes() {
        final List<PortletSettings.Section> sections =
                new PortletSettings(form, type).getSections();

        assertEquals(
                List.of("iconUrl TEXT", "notes TEXTAREA", "chromeStyle SELECT", "quick RADIOS"),
                describe(sections.get(0).getFields()));
        assertEquals(
                List.of("url TEXT", "feeds TEXTS", "view SELECT", "days CHECKBOXES"),
                describe(sections.get(1).getFields()));
        assertEquals(List.of("a", "b"), sections.get(1).getFields().get(1).getValues());
        assertEquals("tab", sections.get(1).getFields().get(2).getValue());
    }

    private static List<String> describe(List<SettingField> fields) {
        return fields.stream()
                .map(field -> field.getKey() + " " + field.getKind())
                .collect(Collectors.toList());
    }

    @Test
    public void takesWhatTheUserEntered() {
        send("parameters['iconUrl'].value", "/icon.png");
        send("parameters['quick'].value", "y");
        send("portletPreferences['feeds'].value", "b", "", "\u00e9 \u65b0\u805e \ud83d\udcf0", "");
        send("portletPreferences['days'].value");
        request.add("portletPreferenceReadOnly['days'].value", "true");
        apply();

        assertEquals("/icon.png", form.getParameters().get("iconUrl").getValue());
        assertEquals("y", form.getParameters().get("quick").getValue());
        assertEquals(List.of("b", "\u00e9 \u65b0\u805e \ud83d\udcf0"), preference("feeds"));
        // Nothing is checked
        assertEquals(List.of(), preference("days"));
        assertTrue(form.getPortletPreferenceReadOnly().get("days").getValue());
        assertFalse(form.getPortletPreferenceReadOnly().get("feeds").getValue());
    }

    @Test
    public void keepsWhatTheFormDidNotShow() {
        form.getPortletPreferences().put("extra", new StringListAttribute(new String[] {"1"}));
        request.add("parameters['secret'].value", "changed");
        send("portletPreferences['hidden'].value", "changed");
        // A field without the note that the form showed it
        request.add("portletPreferences['extra'].value", "2");
        send("portletPreferences['unknown'].value", "3");
        apply();

        assertEquals("kept", form.getParameters().get("secret").getValue());
        assertEquals(List.of("also kept"), preference("hidden"));
        assertEquals(List.of("1"), preference("extra"));
        assertFalse(form.getPortletPreferences().containsKey("unknown"));
    }

    @Test
    public void listsThePreferencesThatTheTypeDoesNotDescribe() {
        final String name = "it's [\"odd\"].value";
        form.getPortletPreferences().put(name, new StringListAttribute(new String[] {"1"}));
        form.getPortletPreferenceReadOnly().put(name, new BooleanAttribute(true));

        final SettingField field = new PortletSettings(form, type).getPreferences().get(0);
        assertEquals(name, field.getKey());
        assertEquals(Kind.TEXTS, field.getKind());
        assertTrue(field.isReadOnly());

        send(field.getName(), "2");
        apply();
        assertEquals(List.of("2"), preference(name));
        assertFalse(form.getPortletPreferenceReadOnly().get(name).getValue());
    }

    @Test
    public void keepsTheLineBreaksOfAnUnchangedValue() {
        form.getPortletPreferences()
                .put("content", new StringListAttribute(new String[] {"a\nb", "c\r\nd"}));

        send("portletPreferences['content'].value", "a\r\nb", "c\r\nd", "e\r\nf");
        apply();

        assertEquals(List.of("a\nb", "c\r\nd", "e\nf"), preference("content"));
    }

    /** The first choice of a list is what the browser sends when nothing is selected. */
    @Test
    public void storesNothingForAListWithoutAChoice() {
        form.getParameters().remove("chromeStyle");
        final SettingField field =
                new PortletSettings(form, type).getSections().get(0).getFields().get(2);
        assertTrue(field.isMissingBlank());

        send(field.getName(), "");
        apply();

        assertEquals("", form.getParameters().get("chromeStyle").getValue());
    }

    @Test
    public void keepsTheOrderOfUnchangedChoices() {
        form.getPortletPreferences()
                .put("days", new StringListAttribute(new String[] {"tue", "mon"}));
        send("portletPreferences['days'].value", "mon", "tue");
        apply();
        assertEquals(List.of("tue", "mon"), preference("days"));
    }

    @Test
    public void keepsEachOfTheValuesThatASingleFieldHas() {
        form.getPortletPreferences().put("url", new StringListAttribute(new String[] {"a", "b"}));
        form.getPortletPreferences()
                .put("view", new StringListAttribute(new String[] {"tab", "other"}));
        final List<SettingField> fields =
                new PortletSettings(form, type).getSections().get(1).getFields();
        assertEquals(Kind.TEXTS, fields.get(0).getKind());
        assertEquals(Kind.CHECKBOXES, fields.get(2).getKind());

        send("portletPreferences['url'].value", "a", "b", "");
        send("portletPreferences['view'].value", "tab", "other");
        apply();

        assertEquals(List.of("a", "b"), preference("url"));
        assertEquals(List.of("tab", "other"), preference("view"));
    }

    @Test
    public void keepsALineBreakThatATextFieldDoesNotShow() {
        form.getPortletPreferences().put("url", new StringListAttribute(new String[] {"a\nb"}));
        send("portletPreferences['url'].value", "ab");
        apply();
        assertEquals(List.of("a\nb"), preference("url"));
    }

    @Test
    public void offersAStoredValueThatTheTypeDoesNotHave() {
        form.getParameters().put("chromeStyle", new Attribute("our-own"));

        final SettingField field =
                new PortletSettings(form, type).getSections().get(0).getFields().get(2);

        assertEquals("[default, no-chrome, our-own]", field.getOptions().keySet().toString());
    }

    @Test
    public void rejectsAParameterThatIsTooLong() {
        send("parameters['notes'].value", "\ud83d\ude00".repeat(2001));
        apply();
        final BeanPropertyBindingResult errors = new BeanPropertyBindingResult(form, "form");

        new PortletSettings(form, type).validate(errors);

        assertEquals(1, errors.getGlobalErrorCount());
    }
}
