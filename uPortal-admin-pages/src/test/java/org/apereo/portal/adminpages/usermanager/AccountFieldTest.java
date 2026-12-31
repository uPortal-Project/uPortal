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

import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.AMY;
import static org.apereo.portal.adminpages.usermanager.UserManagerTestSupport.USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apereo.portal.portletpublishing.xml.MultiChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.Option;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portletpublishing.xml.SingleChoiceDisplay;
import org.apereo.portal.portletpublishing.xml.TextDisplay;
import org.apereo.portal.portlets.account.PersonForm;
import org.apereo.portal.portlets.account.PreferenceInputFactory;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** The inputs that a site can give an attribute in {@code userContext.xml}. */
public class AccountFieldTest {

    private static final List<Option> OPTIONS = List.of(option("a", "yes"), option("b", "Bee"));

    private static final Preference TEXTAREA =
            PreferenceInputFactory.createSingleTextPreference(
                    "address", "Address", TextDisplay.TEXTAREA, null);
    private static final Preference TEXTS =
            PreferenceInputFactory.createMultiTextPreference(
                    "phones", "Phones", TextDisplay.TEXT, List.of());
    private static final Preference SELECT =
            PreferenceInputFactory.createSingleChoicePreference(
                    "campus", "Campus", SingleChoiceDisplay.SELECT, OPTIONS, null);
    private static final Preference RADIO =
            PreferenceInputFactory.createSingleChoicePreference(
                    "status", "Status", SingleChoiceDisplay.RADIO, OPTIONS, null);
    private static final Preference SELECT_MULTIPLE =
            PreferenceInputFactory.createMultiChoicePreference(
                    "roles", "Roles", MultiChoiceDisplay.SELECT, OPTIONS, List.of());
    private static final Preference CHECKBOX =
            PreferenceInputFactory.createMultiChoicePreference(
                    "areas", "Areas", MultiChoiceDisplay.CHECKBOX, OPTIONS, List.of());

    private static Option option(String value, String label) {
        final Option option = new Option();
        option.setValue(value);
        option.setLabel(label);
        return option;
    }

    private static List<String> submit(Preference preference, List<String> stored, String... now) {
        final AccountField field = new AccountField(preference, stored);
        field.submit(List.of(now));
        return field.getValues();
    }

    @Test
    public void keepsTheValuesThatOneInputDoesNotShow() {
        assertEquals(List.of("x", "y"), submit(TEXTAREA, List.of("x", "y"), "x"));
        assertEquals(List.of("z"), submit(TEXTAREA, List.of("x", "y"), "z"));
        assertEquals(List.of(), submit(TEXTAREA, List.of("x", "y"), ""));
        assertEquals(List.of("b"), submit(RADIO, List.of("a"), "b"));
        assertEquals(List.of(), submit(RADIO, List.of("a")));
    }

    @Test
    public void takesSeveralValues() {
        assertEquals(List.of("1", "3"), submit(TEXTS, List.of("1", "2"), "1", "", "3"));
        assertEquals(List.of("a", "b"), submit(CHECKBOX, List.of(), "a", "b"));
        assertEquals(List.of(), submit(SELECT_MULTIPLE, List.of("a")));
    }

    @Test
    public void takesOnlyWhatItOffers() {
        for (final Preference choice : List.of(SELECT, RADIO, SELECT_MULTIPLE, CHECKBOX)) {
            assertThrows(
                    ResponseStatusException.class, () -> submit(choice, List.of("a"), "other"));
            // Stored before the site changed the choices
            assertEquals(List.of("old"), submit(choice, List.of("old"), "old"));
        }
    }

    @Test
    public void hasAnInputForEach() throws Exception {
        final UserManagerTestSupport users = new UserManagerTestSupport();
        when(users.accounts.getEditableUserAttributes(any()))
                .thenReturn(List.of(TEXTAREA, TEXTS, SELECT, RADIO, SELECT_MULTIPLE, CHECKBOX));
        when(users.accounts.getForm(AMY))
                .thenAnswer(
                        call -> {
                            final PersonForm form = new PersonForm(List.of());
                            form.getAttributes()
                                    .put("address", UserManagerTestSupport.values("1 <Road>"));
                            for (final String name :
                                    List.of("campus", "status", "roles", "areas")) {
                                form.getAttributes().put(name, UserManagerTestSupport.values("b"));
                            }
                            form.getAttributes()
                                    .put("phones", UserManagerTestSupport.values("1", "2"));
                            return form;
                        });

        final Document page = users.show(USER + "/edit", AMY);

        assertEquals("1 <Road>", page.select("textarea[name=attribute.address]").text());
        assertEquals(
                List.of("1", "2"), page.select("input[name=attribute.phones]").eachAttr("value"));
        assertEquals(3, page.select("input[name=attribute.phones]").size());
        assertEquals("Bee", page.select("select[name=attribute.campus] option[selected]").text());
        assertEquals("b", page.select("input[type=radio][checked]").val());
        assertEquals("Bee", page.select("select[multiple] option[selected]").text());
        assertEquals("b", page.select("input[type=checkbox][checked]").val());
        assertEquals(
                List.of("Phones", "Status", "Areas"), page.select("fieldset legend").eachText());
        assertEquals(6, page.select("input[name=shown]").size());
    }
}
