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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * How the definition of a framework portlet that a web component replaced becomes a Web Component
 * definition. Everything this class doesn't name (title, permissions, categories, lifecycle,
 * preferences, other parameters) stays as it is.
 *
 * <p>The portlet definition import and the database copy tool (uPortal-db-migrate) both use these
 * rules. The copy tool has none of the portal's libraries on its classpath, so this class uses the
 * JDK only.
 */
public final class WebComponentConversion {

    /** The portlet type of a converted definition, as uPortal-start's data defines it. */
    public static final String TYPE_NAME = "Web Component";

    public static final String TYPE_DESCRIPTION =
            "Renders a custom element and its ES module, without the portlet container";
    public static final String TYPE_URI =
            "/org/apereo/portal/portlets/webcomponent/WebComponent.cpd.xml";

    /** The framework portlet that a converted definition names. */
    public static final String PORTLET_NAME = "WebComponent";

    private static final String SEARCH_LAUNCH_FNAME = "searchLaunchFname";

    /** Menu items for portlet modes, which a web component channel doesn't have. */
    private static final List<String> MODE_PARAMETERS =
            Collections.unmodifiableList(
                    Arrays.asList("editable", "hasHelp", "hasAbout", "configurable"));

    private static final Map<String, Rule> RULES = new TreeMap<>();
    private static final Rule SEARCH_LAUNCHER;

    static {
        RULES.put(
                "Favorites",
                new Rule("up-favorites", "up-favorites")
                        .attribute("max-height-pixels", "FavoritesController.maxHeightPixels")
                        .editsInPlace());
        RULES.put("PopularPortlets", new Rule("up-popular-portlets", "up-popular-portlets"));
        RULES.put("ResetMyLayout", new Rule("up-reset-my-layout", "up-reset-my-layout"));
        RULES.put("SelfEditAccount", new Rule("up-self-edit-account", "up-self-edit-account"));
        RULES.put("UserLocale", new Rule("up-user-locale", "up-user-locale"));
        RULES.put(
                "SessionTimeout",
                new Rule("up-session-timeout", "up-session-timeout")
                        .attribute("enabled", "enabled")
                        .attribute("dialog-display-seconds", "dialogDisplaySeconds")
                        .attribute("logout-url", "logoutURLFragment")
                        .only(
                                "logoutURLFragment",
                                v -> v.isBlank() || v.startsWith("/") && !v.startsWith("//"),
                                "must be a path in the portal; the component goes to /Logout"
                                        + " instead")
                        .ignored("resetSessionURLFragment", "/api/ajax-success"));
        // Its REST API reads the preferences under their old names. The portlet's view never used
        // the two opacity preferences.
        final Rule background =
                new Rule("up-background-preference", "up-background-preference")
                        .read("backgroundImageCaptions", "applyOpacityTo", "opacityCssValue");
        for (final String prefix : Arrays.asList("default", "mobile")) {
            background.read(
                    prefix + "BackgroundImages",
                    prefix + "BackgroundThumbnailImages",
                    prefix + "BackgroundContainerSelector",
                    prefix + "SelectedBackgroundImage");
        }
        RULES.put("backgroundPreference", background);
        RULES.put(
                "Search",
                typeAhead(
                        new Rule("up-search", "up-search")
                                .attribute("result-types", "RESTSearch.type")
                                .only(
                                        "RESTSearch",
                                        Boolean::parseBoolean,
                                        "asked other portlets for results through portlet events,"
                                                + " which 6.0 no longer sends; a remote search"
                                                + " provider can take their place")));
        // The same portlet showed the search box of the page header when this preference was set
        SEARCH_LAUNCHER =
                typeAhead(
                        new Rule("up-search-launcher", "up-search")
                                .attribute("search-fname", SEARCH_LAUNCH_FNAME)
                                .read("RESTSearch", "RESTSearch.type"));
    }

    private final Rule rule;
    private final Map<String, String> addedParameters = new LinkedHashMap<>();
    private final Set<String> removedParameters = new LinkedHashSet<>();
    private final List<String> unsupported = new ArrayList<>();

    private WebComponentConversion(Rule rule) {
        this.rule = rule;
    }

    /** The framework portlets that were replaced, by their name in 5.17's {@code portlet.xml}. */
    public static Set<String> replacedPortlets() {
        return Collections.unmodifiableSet(RULES.keySet());
    }

    /**
     * Works out the conversion of one definition.
     *
     * @param frameworkPortlet the framework portlet the definition names
     * @param parameters the definition's parameters
     * @param preferences the definition's preferences, each with its values
     * @return empty when no web component replaced that portlet
     */
    public static Optional<WebComponentConversion> of(
            String frameworkPortlet,
            Map<String, String> parameters,
            Map<String, ? extends Collection<String>> preferences) {
        if (frameworkPortlet == null || !RULES.containsKey(frameworkPortlet)) {
            return Optional.empty();
        }
        final Collection<String> launch = preferences.get(SEARCH_LAUNCH_FNAME);
        final boolean launcher =
                "Search".equals(frameworkPortlet) && launch != null && !launch.isEmpty();
        final Rule rule = launcher ? SEARCH_LAUNCHER : RULES.get(frameworkPortlet);

        final WebComponentConversion result = new WebComponentConversion(rule);
        result.addedParameters.put("webComponent.tagName", rule.tagName);
        result.addedParameters.put("webComponent.moduleUrl", rule.moduleUrl);
        if (!rule.attributes.isEmpty()) {
            result.addedParameters.put(
                    "webComponent.preferenceAttributes", String.join("\n", rule.attributes));
        }
        for (final String name : MODE_PARAMETERS) {
            if (Boolean.parseBoolean(parameters.get(name))) {
                result.removedParameters.add(name);
                if (!("editable".equals(name) && rule.editsInPlace)) {
                    result.unsupported.add(
                            "parameter " + name + "=true: a web component has no portlet modes");
                }
            }
        }
        new TreeMap<>(preferences).forEach((name, values) -> result.checkPreference(name, values));
        return Optional.of(result);
    }

    private void checkPreference(String name, Collection<String> values) {
        if (!rule.preferences.containsKey(name)) {
            unsupported.add("preference " + name + "=" + values + " is not read");
            return;
        }
        final Limit limit = rule.preferences.get(name);
        for (final String value : values) {
            if (limit != null && value != null && !limit.accepts.test(value)) {
                unsupported.add("preference " + name + "=" + value + " " + limit.reason);
            }
        }
    }

    public String getTagName() {
        return rule.tagName;
    }

    /** Parameters to add, by name. */
    public Map<String, String> getAddedParameters() {
        return Collections.unmodifiableMap(addedParameters);
    }

    /** Names of the parameters to remove. */
    public Set<String> getRemovedParameters() {
        return Collections.unmodifiableSet(removedParameters);
    }

    /** What the site had set and the web component can't do, one phrase each, for the log. */
    public List<String> getUnsupported() {
        return Collections.unmodifiableList(unsupported);
    }

    /** The type-ahead now always suggests portlets, as uPortal-start's definitions set it up. */
    private static Rule typeAhead(Rule rule) {
        return rule.ignored("prepopulateAutoSuggestUrl", "", "/api/portletList")
                .ignored("prepopulateUrlPattern", "", "/p/$fname/max")
                .ignored("autoSuggestResultsProcessor", "default", "portletListProcessor")
                .ignored("autocompleteMaxTextSize", "92");
    }

    /** The values of a preference that keep their effect, and what happens to the others. */
    private static final class Limit {
        private final Predicate<String> accepts;
        private final String reason;

        Limit(Predicate<String> accepts, String reason) {
            this.accepts = accepts;
            this.reason = reason;
        }
    }

    private static final class Rule {
        private final String tagName;
        private final String moduleUrl;
        private final List<String> attributes = new ArrayList<>();
        // The preferences that need no report, with a limit (or null) on their values
        private final Map<String, Limit> preferences = new LinkedHashMap<>();
        private boolean editsInPlace;

        Rule(String tagName, String moduleUrl) {
            this.tagName = tagName;
            this.moduleUrl = moduleUrl;
        }

        /** A preference that the element receives as an attribute. */
        Rule attribute(String attribute, String preference) {
            attributes.add(attribute + "=" + preference);
            return read(preference);
        }

        Rule read(String... names) {
            for (final String name : names) {
                preferences.put(name, null);
            }
            return this;
        }

        Rule only(String name, Predicate<String> accepts, String reason) {
            preferences.put(name, new Limit(accepts, reason));
            return this;
        }

        /** A preference without effect, reported unless it has one of the usual values. */
        Rule ignored(String name, String... usualValues) {
            return only(name, Arrays.asList(usualValues)::contains, "is not read");
        }

        Rule editsInPlace() {
            editsInPlace = true;
            return this;
        }
    }
}
