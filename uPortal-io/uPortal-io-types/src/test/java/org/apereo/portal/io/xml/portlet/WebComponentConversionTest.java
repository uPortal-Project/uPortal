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
package org.apereo.portal.io.xml.portlet;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.xml.bind.JAXBContext;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.apereo.portal.xml.PortletDescriptor;
import org.junit.jupiter.api.Test;

/** Converts the definitions that uPortal-start published with uPortal 5.17. */
public class WebComponentConversionTest {

    private static final List<String> FILES =
            Arrays.asList(
                    "background-preference",
                    "favorites",
                    "passwordmgr",
                    "popular-portlets",
                    "reset-my-layout",
                    "search",
                    "searchlauncher",
                    "session-timeout",
                    "user-locales-selector");

    private static ExternalPortletDefinition read(String file) throws Exception {
        try (InputStream in =
                WebComponentConversionTest.class.getResourceAsStream(
                        "5.17/" + file + ".portlet-definition.xml")) {
            return (ExternalPortletDefinition)
                    JAXBContext.newInstance(ExternalPortletDefinition.class)
                            .createUnmarshaller()
                            .unmarshal(in);
        }
    }

    private static Map<String, String> parameters(ExternalPortletDefinition definition) {
        final Map<String, String> result = new TreeMap<>();
        definition.getParameters().forEach(p -> result.put(p.getName(), p.getValue()));
        return result;
    }

    private static Map<String, List<String>> preferences(ExternalPortletDefinition definition) {
        final Map<String, List<String>> result = new TreeMap<>();
        definition.getPortletPreferences().forEach(p -> result.put(p.getName(), p.getValues()));
        return result;
    }

    private static ExternalPortletDefinition convert(String file) throws Exception {
        final ExternalPortletDefinition definition = read(file);
        assertTrue(
                new ExternalPortletDefinitionUnmarshaller().convertReplacedPortlet(definition),
                file);
        return definition;
    }

    private static List<String> unsupported(
            String portlet, Map<String, String> parameters, String preference, String... values) {
        return WebComponentConversion.of(
                        portlet,
                        parameters,
                        Collections.singletonMap(preference, Arrays.asList(values)))
                .get()
                .getUnsupported();
    }

    @Test
    public void keepsEverythingButTypeDescriptorAndModeParameters() throws Exception {
        for (final String file : FILES) {
            final ExternalPortletDefinition before = read(file);
            final ExternalPortletDefinition after = convert(file);

            assertEquals("Web Component", after.getType(), file);
            assertEquals("WebComponent", after.getPortletDescriptor().getPortletName(), file);
            assertTrue(after.getPortletDescriptor().isIsFramework(), file);

            assertEquals(before.getTitle(), after.getTitle(), file);
            assertEquals(before.getName(), after.getName(), file);
            assertEquals(before.getFname(), after.getFname(), file);
            assertEquals(before.getDesc(), after.getDesc(), file);
            assertEquals(before.getTimeout(), after.getTimeout(), file);
            assertEquals(before.getCategories(), after.getCategories(), file);
            assertEquals(before.getGroups(), after.getGroups(), file);
            assertEquals(before.getPermissions() == null, after.getPermissions() == null, file);
            assertEquals(preferences(before), preferences(after), file);

            final Map<String, String> kept = parameters(after);
            kept.keySet().removeIf(name -> name.startsWith("webComponent."));
            final Map<String, String> expected = parameters(before);
            expected.remove("editable", "true");
            assertEquals(expected, kept, file);
        }
    }

    @Test
    public void addsTheParametersOfTheComponent() throws Exception {
        final Map<String, String> added = new TreeMap<>();
        for (final String file : FILES) {
            final Map<String, String> p = parameters(convert(file));
            added.put(
                    file,
                    p.get("webComponent.tagName")
                            + " "
                            + p.get("webComponent.moduleUrl")
                            + " "
                            + p.get("webComponent.preferenceAttributes"));
        }
        final Map<String, String> expected = new TreeMap<>();
        expected.put(
                "background-preference", "up-background-preference up-background-preference null");
        expected.put(
                "favorites",
                "up-favorites up-favorites"
                        + " max-height-pixels=FavoritesController.maxHeightPixels");
        expected.put("passwordmgr", "up-self-edit-account up-self-edit-account null");
        expected.put("popular-portlets", "up-popular-portlets up-popular-portlets null");
        expected.put("reset-my-layout", "up-reset-my-layout up-reset-my-layout null");
        expected.put("search", "up-search up-search result-types=RESTSearch.type");
        expected.put(
                "searchlauncher", "up-search-launcher up-search search-fname=searchLaunchFname");
        expected.put(
                "session-timeout",
                "up-session-timeout up-session-timeout enabled=enabled\n"
                        + "dialog-display-seconds=dialogDisplaySeconds\n"
                        + "logout-url=logoutURLFragment");
        expected.put("user-locales-selector", "up-user-locale up-user-locale null");
        assertEquals(expected, added);
    }

    @Test
    public void reportsNothingForTheDefinitionsOf517() throws Exception {
        for (final String file : FILES) {
            final ExternalPortletDefinition definition = read(file);
            assertEquals(
                    Collections.emptyList(),
                    WebComponentConversion.of(
                                    definition.getPortletDescriptor().getPortletName(),
                                    parameters(definition),
                                    preferences(definition))
                            .get()
                            .getUnsupported(),
                    file);
        }
    }

    @Test
    public void leavesOtherDefinitionsAlone() throws Exception {
        final ExternalPortletDefinition other = read("favorites");
        other.getPortletDescriptor().setPortletName("PortletMarketplace");
        final ExternalPortletDefinition elsewhere = read("favorites");
        final PortletDescriptor descriptor = elsewhere.getPortletDescriptor();
        descriptor.setIsFramework(null);
        descriptor.setWebAppName("/SomePortletApp");
        final ExternalPortletDefinition done = convert("favorites");

        final ExternalPortletDefinitionUnmarshaller unmarshaller =
                new ExternalPortletDefinitionUnmarshaller();
        for (final ExternalPortletDefinition definition : Arrays.asList(other, elsewhere, done)) {
            final Map<String, String> before = parameters(definition);
            final String type = definition.getType();
            assertFalse(unmarshaller.convertReplacedPortlet(definition));
            assertEquals(before, parameters(definition));
            assertEquals(type, definition.getType());
        }
    }

    @Test
    public void reportsWhatTheComponentCannotHonor() {
        final Map<String, String> none = Collections.emptyMap();
        assertEquals(
                Collections.singletonList("preference myOwn=[a, b] is not read"),
                unsupported("PopularPortlets", none, "myOwn", "a", "b"));
        assertEquals(
                Collections.singletonList(
                        "preference logoutURLFragment=https://sso.example.edu/logout must be a path"
                                + " in the portal; the component goes to /Logout instead"),
                unsupported(
                        "SessionTimeout",
                        none,
                        "logoutURLFragment",
                        "https://sso.example.edu/logout"));
        assertEquals(1, unsupported("SessionTimeout", none, "logoutURLFragment", "//x").size());
        assertEquals(0, unsupported("SessionTimeout", none, "logoutURLFragment", "/out").size());
        assertEquals(
                Collections.singletonList(
                        "preference resetSessionURLFragment=/my/keep-alive is not read"),
                unsupported("SessionTimeout", none, "resetSessionURLFragment", "/my/keep-alive"));
        assertEquals(1, unsupported("Search", none, "RESTSearch", "false").size());
        assertEquals(0, unsupported("Search", none, "RESTSearch", "true").size());
        assertEquals(1, unsupported("Search", none, "autocompleteMaxTextSize", "10").size());
    }

    @Test
    public void removesAndReportsPortletModes() {
        final Map<String, String> parameters = new TreeMap<>();
        parameters.put("editable", "true");
        parameters.put("hasHelp", "true");
        parameters.put("hasAbout", "false");

        final WebComponentConversion favorites =
                WebComponentConversion.of("Favorites", parameters, Collections.emptyMap()).get();
        assertEquals(
                Arrays.asList("editable", "hasHelp"),
                new ArrayList<>(favorites.getRemovedParameters()));
        assertEquals(
                Collections.singletonList(
                        "parameter hasHelp=true: a web component has no portlet modes"),
                favorites.getUnsupported());

        assertEquals(
                2,
                WebComponentConversion.of("UserLocale", parameters, Collections.emptyMap())
                        .get()
                        .getUnsupported()
                        .size());
    }

    @Test
    public void convertsEveryReplacedPortlet() {
        assertEquals(
                "Favorites PopularPortlets ResetMyLayout Search SelfEditAccount SessionTimeout"
                        + " UserLocale backgroundPreference",
                WebComponentConversion.replacedPortlets().stream()
                        .collect(Collectors.joining(" ")));
        assertFalse(
                WebComponentConversion.of(null, Collections.emptyMap(), Collections.emptyMap())
                        .isPresent());
    }
}
