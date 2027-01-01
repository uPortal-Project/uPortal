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
package org.apereo.portal.adminpages.attributeswapper;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import javax.portlet.PortletPreferences;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.personlookup.PersonLookup;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.jspecify.annotations.Nullable;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Lets users try the portal with other values of their own attributes, which they type or copy from
 * another person. The URL has that person's user name.
 */
@AdminPage("attribute-swapper")
public class AttributeSwapperController {

    /** The field of an attribute is this and the attribute's name. */
    private static final String FIELD = "value.";

    private final AttributeSwapper swapper;
    private final PersonLookup personLookup;
    private final IPersonManager personManager;

    public AttributeSwapperController(
            AttributeSwapper swapper, PersonLookup personLookup, IPersonManager personManager) {
        this.swapper = swapper;
        this.personLookup = personLookup;
        this.personManager = personManager;
    }

    @GetMapping
    public String show(
            @RequestParam(required = false) @Nullable String username,
            PortletPreferences preferences,
            HttpServletRequest request,
            Model model) {
        final IPerson user = getUser(request);
        final PersonAttributes other = find(username, user);
        final Map<String, List<Object>> stored = swapper.getStoredValues(user);
        final Map<String, List<Object>> current = swapper.getCurrentValues(user);
        final List<Row> rows = new ArrayList<>();
        for (final String name : swapper.getSwappableAttributes(preferences, user)) {
            rows.add(
                    new Row(
                            name,
                            AttributeSwapper.first(stored, name),
                            AttributeSwapper.first(current, name),
                            other != null
                                    ? AttributeSwapper.first(other.getAttributes(), name)
                                    : ""));
        }
        model.addAttribute("rows", rows);
        model.addAttribute("other", other != null ? other.getName() : null);
        return "attribute-swapper/show";
    }

    @GetMapping("/person")
    public String lookUp(
            @RequestParam(required = false) @Nullable String attribute,
            @RequestParam(required = false) @Nullable String q,
            PortletPreferences preferences,
            HttpServletRequest request,
            Model model) {
        model.addAttribute(
                "lookup", personLookup.view(preferences, attribute, q, getUser(request)));
        return "attribute-swapper/person";
    }

    @PostMapping(params = "!reset")
    public String update(
            @RequestParam Map<String, String> parameters,
            @RequestParam(required = false) @Nullable Set<String> copy,
            @RequestParam(required = false) @Nullable String username,
            AdminPageFrame page,
            PortletPreferences preferences,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {
        final IPerson user = getUser(request);
        final Map<String, String> values = new HashMap<>();
        parameters.forEach(
                (name, value) -> {
                    if (name.startsWith(FIELD)) {
                        values.put(name.substring(FIELD.length()), value);
                    }
                });
        final PersonAttributes other = find(username, user);
        if (copy != null && other != null) {
            for (final String name : copy) {
                values.put(name, AttributeSwapper.first(other.getAttributes(), name));
            }
        }

        final Set<String> unknown = new TreeSet<>(values.keySet());
        unknown.removeAll(swapper.getSwappableAttributes(preferences, user));
        if (!unknown.isEmpty()) {
            model.addAttribute("unknown", unknown);
            return show(username, preferences, request, model);
        }

        swapper.swap(user, values);
        Notice.success(redirectAttributes, "admin.attribute-swapper.updated");
        if (other != null) {
            redirectAttributes.addAttribute("username", other.getName());
        }
        return "redirect:" + page.getPath();
    }

    @PostMapping(params = "reset")
    public String reset(
            AdminPageFrame page,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {
        swapper.reset(getUser(request));
        Notice.success(redirectAttributes, "admin.attribute-swapper.reset");
        return "redirect:" + page.getPath();
    }

    private @Nullable PersonAttributes find(@Nullable String username, IPerson user) {
        return username != null && !username.isEmpty() ? personLookup.find(username, user) : null;
    }

    private IPerson getUser(HttpServletRequest request) {
        // AdminPageAccessInterceptor has let this person in
        return Objects.requireNonNull(personManager.getPerson(request));
    }

    /** An attribute on the page. A value that is missing is an empty text. */
    public static final class Row {
        private final String name;
        private final String stored;
        private final String current;
        private final String other;

        private Row(String name, String stored, String current, String other) {
            this.name = name;
            this.stored = stored;
            this.current = current;
            this.other = other;
        }

        public String getName() {
            return name;
        }

        public String getStored() {
            return stored;
        }

        public String getCurrent() {
            return current;
        }

        /** The value of the person who was looked up. */
        public String getOther() {
            return other;
        }
    }
}
