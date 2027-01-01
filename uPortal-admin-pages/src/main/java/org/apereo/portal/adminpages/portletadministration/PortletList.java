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

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Lists the portlets that a user may manage, a page at a time. {@code /api/portlets.json} has the
 * same ones.
 */
@Component
class PortletList {

    /** The state of a portlet that was never fully created. */
    private static final String UNKNOWN = "UNKNOWN";

    private final IPortletDefinitionRegistry definitions;
    private final IAuthorizationService authorizationService;
    private final PortletAccess access;
    private final MessageSource messageSource;

    PortletList(
            IPortletDefinitionRegistry definitions,
            IAuthorizationService authorizationService,
            PortletAccess access,
            MessageSource messageSource) {
        this.definitions = definitions;
        this.authorizationService = authorizationService;
        this.access = access;
        this.messageSource = messageSource;
    }

    View find(PortletQuery query, IPerson person, Locale locale) {
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(
                        person.getEntityIdentifier().getKey(),
                        person.getEntityIdentifier().getType());
        final List<Row> all =
                definitions.getAllPortletDefinitions().stream()
                        .filter(
                                portlet ->
                                        principal.canManage(
                                                portlet.getPortletDefinitionId().getStringId()))
                        .map(portlet -> new Row(portlet, access.getCategories(portlet), locale))
                        .collect(Collectors.toList());

        final Map<String, String> states = new LinkedHashMap<>();
        Stream.concat(
                        Arrays.stream(PortletLifecycleState.values()).map(Enum::name),
                        Stream.of(UNKNOWN))
                .filter(state -> all.stream().anyMatch(row -> state.equals(row.state)))
                .forEach(state -> states.put(state, nameOf(state, locale)));
        final Map<String, String> categories = new TreeMap<>();
        all.forEach(row -> categories.putAll(row.categories));

        final List<Row> found =
                all.stream()
                        .filter(row -> row.matches(query))
                        .sorted(order(query))
                        .collect(Collectors.toList());
        final int pages = Math.max(1, (found.size() + query.getSize() - 1) / query.getSize());
        final int page = Math.min(pages, parsePage(query.getPage()));
        final int start = (page - 1) * query.getSize();
        final List<Row> shown =
                found.subList(start, Math.min(found.size(), start + query.getSize()));
        for (final Row row : shown) {
            row.editable = access.canEdit(person, row.definition);
            row.deletable = access.canChange(person, row.definition);
        }
        return new View(query, shown, start, found.size(), page, pages, states, categories);
    }

    private String nameOf(String state, Locale locale) {
        return messageSource.getMessage("lifecycle.name." + state, null, locale);
    }

    private static Comparator<Row> order(PortletQuery query) {
        final Comparator<Row> byName =
                Comparator.comparing(Row::getName, String.CASE_INSENSITIVE_ORDER);
        final Comparator<Row> order;
        switch (query.getSort()) {
            case "type":
                order =
                        Comparator.comparing(Row::getType, String.CASE_INSENSITIVE_ORDER)
                                .thenComparing(byName);
                break;
            case "state":
                order = Comparator.comparing(Row::getStateName).thenComparing(byName);
                break;
            default:
                order = byName;
        }
        return query.isDescending() ? order.reversed() : order;
    }

    private static int parsePage(String page) {
        try {
            return Math.max(1, Integer.parseInt(page));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** A portlet in the list. */
    public final class Row {

        private final IPortletDefinition definition;
        private final String state;
        private final String stateName;
        private final Map<String, String> categories = new LinkedHashMap<>();
        private boolean editable;
        private boolean deletable;

        private Row(
                IPortletDefinition definition,
                Collection<JsonEntityBean> categories,
                Locale locale) {
            this.definition = definition;
            this.state = Objects.toString(definition.getLifecycleState(), UNKNOWN);
            this.stateName = nameOf(state, locale);
            categories.forEach(
                    category -> this.categories.put(category.getId(), category.getName()));
        }

        private boolean matches(PortletQuery query) {
            final String text =
                    String.join(" ", getName(), getType(), stateName).toLowerCase(Locale.ROOT);
            return (query.getState().isEmpty() || state.equals(query.getState()))
                    && (query.getCategory().isEmpty()
                            || query.getCategory().stream().anyMatch(categories::containsKey))
                    && Arrays.stream(query.getQ().toLowerCase(Locale.ROOT).trim().split("\\s+"))
                            .allMatch(text::contains);
        }

        public String getId() {
            return definition.getPortletDefinitionId().getStringId();
        }

        public String getName() {
            return definition.getName();
        }

        public String getType() {
            return definition.getType().getName();
        }

        public String getStateName() {
            return stateName;
        }

        public boolean isEditable() {
            return editable;
        }

        public boolean isDeletable() {
            return deletable;
        }
    }

    /** What the template shows. */
    public static final class View {

        private final PortletQuery query;
        private final List<Row> rows;
        private final int start;
        private final int total;
        private final int page;
        private final int pages;
        private final Map<String, String> states;
        private final Map<String, String> categories;

        private View(
                PortletQuery query,
                List<Row> rows,
                int start,
                int total,
                int page,
                int pages,
                Map<String, String> states,
                Map<String, String> categories) {
            this.query = query;
            this.rows = rows;
            this.start = start;
            this.total = total;
            this.page = page;
            this.pages = pages;
            this.states = states;
            this.categories =
                    categories.entrySet().stream()
                            .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                            .collect(
                                    Collectors.toMap(
                                            Map.Entry::getKey,
                                            Map.Entry::getValue,
                                            (first, second) -> first,
                                            LinkedHashMap::new));
        }

        public PortletQuery getQuery() {
            return query;
        }

        public List<Row> getRows() {
            return rows;
        }

        /** The number of the first portlet on the page, from 1. */
        public int getFirst() {
            return start + 1;
        }

        public int getLast() {
            return start + rows.size();
        }

        public int getTotal() {
            return total;
        }

        public int getPage() {
            return page;
        }

        public int getPages() {
            return pages;
        }

        /** The names of the states that the user's portlets have. */
        public Map<String, String> getStates() {
            return states;
        }

        /** The names of the categories that the user's portlets are in, by key. */
        public Map<String, String> getCategories() {
            return categories;
        }

        public List<Integer> getSizes() {
            return PortletQuery.SIZES;
        }
    }
}
