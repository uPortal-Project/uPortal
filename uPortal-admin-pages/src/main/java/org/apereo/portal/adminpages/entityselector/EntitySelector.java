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
package org.apereo.portal.adminpages.entityselector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The server's side of {@code entity-selector/selector.html}. A page's controller gives it the
 * {@link EntitySelection} of a draft, puts the {@link View} into the model as {@code selector}, and
 * passes on what the user adds and removes.
 *
 * <p>A user finds and chooses only what they have permission to view, as in the REST API that the
 * portlets' selector uses. {@link #getSelected} checks this once more before a page stores
 * anything.
 */
@Component
public class EntitySelector {

    private static final Comparator<JsonEntityBean> BY_NAME =
            Comparator.comparing(EntitySelector::nameOf, String.CASE_INSENSITIVE_ORDER);

    /** The group stores that PagsService can add a group to. */
    private static final List<String> CUSTOM_GROUP_PARENTS = List.of("local.", "pags.");

    private final IGroupListHelper groupListHelper;
    private final IAuthorizationService authorizationService;
    private final PersonAttributeSource personAttributeDao;

    public EntitySelector(
            IGroupListHelper groupListHelper,
            IAuthorizationService authorizationService,
            @Qualifier("personAttributeDao") PersonAttributeSource personAttributeDao) {
        this.groupListHelper = groupListHelper;
        this.authorizationService = authorizationService;
        this.personAttributeDao = personAttributeDao;
    }

    /**
     * What the selector shows.
     *
     * @param entity the key of the group to browse, or {@code null} for the selection's root
     * @param query what the user searches for, or {@code null}
     */
    public View view(
            EntitySelection selection,
            @Nullable String entity,
            @Nullable String query,
            IPerson person) {
        final boolean atRoot = entity == null || entity.equals(selection.getRoot());
        final JsonEntityBean browsed = find(entity == null ? selection.getRoot() : entity, true);
        if ((browsed == null || !browsed.getEntityType().isGroup()) && !atRoot) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (browsed != null && !canView(person, browsed)) {
            if (!atRoot) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            // Someone who may view only some groups can still search for them
            return newView(selection, null, atRoot, query, person);
        }
        return newView(selection, browsed, atRoot, query, person);
    }

    /** Adds or removes what the user asked for, once it was checked that they may. */
    public void apply(Change change, EntitySelection selection, IPerson person) {
        final String remove = change.remove;
        if (remove != null) {
            final JsonEntityBean entity = selection.isStored(remove) ? find(remove, false) : null;
            if (entity != null && !canView(person, entity)) {
                // The page only counts it
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            selection.remove(remove);
        }
        final String add = change.add;
        if (add != null) {
            final JsonEntityBean entity = find(add, false);
            if (entity == null || !selection.canSelect(entity) || !exists(entity)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            if (!canView(person, entity)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            selection.add(entity);
        }
    }

    /**
     * The entities to store. What was deleted since it was chosen is left out, and so is what the
     * user chose and may not view any more. What was stored before stays, or the user would remove
     * it without knowing.
     */
    public List<JsonEntityBean> getSelected(EntitySelection selection, IPerson person) {
        final List<JsonEntityBean> result = new ArrayList<>();
        for (final String key : selection.getKeys()) {
            final JsonEntityBean entity = find(key, false);
            if (entity != null
                    && (selection.isStored(key) || exists(entity) && canView(person, entity))) {
                result.add(entity);
            }
        }
        return result;
    }

    /**
     * What the user added to what was stored before. With {@link #getRemoved}, a page can change
     * only this in what is stored now, and keep what others have changed since.
     */
    public List<JsonEntityBean> getAdded(EntitySelection selection, IPerson person) {
        return getSelected(selection, person).stream()
                .filter(entity -> !selection.wasStored(EntitySelection.keyOf(entity)))
                .collect(Collectors.toList());
    }

    /** What the user took out of what was stored before, without what was deleted since. */
    public List<JsonEntityBean> getRemoved(EntitySelection selection) {
        return selection.getRemovedKeys().stream()
                .map(key -> find(key, false))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /** The names of what the user chose and {@link #getSelected} leaves out. */
    public List<String> getLostNames(EntitySelection selection, IPerson person) {
        final Map<String, String> lost = new LinkedHashMap<>(selection.getNamesByKey());
        getSelected(selection, person)
                .forEach(entity -> lost.remove(EntitySelection.keyOf(entity)));
        return new ArrayList<>(lost.values());
    }

    private View newView(
            EntitySelection selection,
            @Nullable JsonEntityBean entity,
            boolean atRoot,
            @Nullable String query,
            IPerson person) {
        final List<JsonEntityBean> children =
                entity == null
                        ? List.of()
                        : entity.getChildren().stream()
                                .filter(child -> canView(person, child))
                                .sorted(BY_NAME)
                                .collect(Collectors.toList());
        final Map<String, String> chosen = new LinkedHashMap<>();
        for (final Map.Entry<String, String> entry : selection.getNamesByKey().entrySet()) {
            // The user has seen what they chose, but not always what was stored before
            final JsonEntityBean stored =
                    selection.isStored(entry.getKey()) ? find(entry.getKey(), false) : null;
            if (stored == null || canView(person, stored)) {
                chosen.put(entry.getKey(), entry.getValue());
            }
        }
        return new View(
                selection,
                entity,
                atRoot,
                children,
                chosen,
                search(selection.getTypes(), query, person),
                query,
                selection.hasCustomGroups()
                        && entity != null
                        && entity.getEntityType() == EntityEnum.GROUP
                        && canCreateCustomGroupIn(person, entity.getId()));
    }

    /**
     * Whether the entity is more than a key. The group service makes a member for every user name,
     * also when there is no such person.
     */
    public boolean exists(JsonEntityBean entity) {
        return entity.getEntityType() != EntityEnum.PERSON
                || personAttributeDao.getPerson(entity.getId()) != null;
    }

    /**
     * Whether the user can create a custom group in the group with this key. The group is made
     * first and gets its rules in a second step, which needs EDIT_GROUP on it. Nobody can have that
     * on a group that doesn't exist yet, except for all groups.
     */
    public boolean canCreateCustomGroupIn(IPerson person, String parentKey) {
        final IAuthorizationPrincipal principal = getPrincipal(person);
        return CUSTOM_GROUP_PARENTS.stream().anyMatch(parentKey::startsWith)
                && principal.hasPermission(
                        IPermission.PORTAL_GROUPS, IPermission.CREATE_GROUP_ACTIVITY, parentKey)
                && principal.hasPermission(
                        IPermission.PORTAL_GROUPS,
                        IPermission.EDIT_GROUP_ACTIVITY,
                        IPermission.ALL_GROUPS_TARGET);
    }

    private IAuthorizationPrincipal getPrincipal(IPerson person) {
        return authorizationService.newPrincipal(
                person.getEntityIdentifier().getKey(), person.getEntityIdentifier().getType());
    }

    /** What the user may view and has the text in its name, for a page that shows its own list. */
    public List<JsonEntityBean> search(
            Collection<EntityEnum> types, @Nullable String query, IPerson person) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return types.stream()
                .map(type -> groupListHelper.search(type.toString(), query.trim()))
                .flatMap(Collection::stream)
                .filter(entity -> canView(person, entity))
                .sorted(BY_NAME)
                .collect(Collectors.toList());
    }

    private @Nullable JsonEntityBean find(String key, boolean withChildren) {
        final String[] parts = key.split(":", 2);
        final EntityEnum type = EntityEnum.getEntityEnum(parts[0]);
        return type == null || parts.length < 2
                ? null
                : groupListHelper.getEntity(type.toString(), parts[1], withChildren);
    }

    /** The same rules as PortalPermissionEvaluator has for the REST API. */
    public boolean canView(IPerson person, JsonEntityBean entity) {
        final IAuthorizationPrincipal principal = getPrincipal(person);
        final String target = entity.getTargetString();
        switch (entity.getEntityType()) {
            case PERSON:
                return principal.hasPermission(
                        IPermission.PORTAL_USERS, IPermission.VIEW_USER_ACTIVITY, target);
            case PORTLET:
                return principal.hasPermission(
                        IPermission.PORTAL_SUBSCRIBE,
                        IPermission.PORTLET_SUBSCRIBER_ACTIVITY,
                        target);
            default:
                return principal.hasPermission(
                        IPermission.PORTAL_GROUPS, IPermission.VIEW_GROUP_ACTIVITY, target);
        }
    }

    private static String nameOf(JsonEntityBean entity) {
        final String name = entity.getName();
        return name != null ? name : entity.getId();
    }

    /** What the template shows. */
    public static final class View {

        private final EntitySelection selection;
        private final @Nullable JsonEntityBean entity;
        private final boolean atRoot;
        private final List<JsonEntityBean> children;
        private final Map<String, String> chosen;
        private final List<JsonEntityBean> results;
        private final @Nullable String query;
        private final boolean customGroups;

        private View(
                EntitySelection selection,
                @Nullable JsonEntityBean entity,
                boolean atRoot,
                List<JsonEntityBean> children,
                Map<String, String> chosen,
                List<JsonEntityBean> results,
                @Nullable String query,
                boolean customGroups) {
            this.selection = selection;
            this.entity = entity;
            this.atRoot = atRoot;
            this.children = children;
            this.chosen = chosen;
            this.results = results;
            this.query = query;
            this.customGroups = customGroups;
        }

        public EntitySelection getSelection() {
            return selection;
        }

        /** The group that is browsed, or {@code null} when the user may not view the root. */
        public @Nullable JsonEntityBean getEntity() {
            return entity;
        }

        public boolean isAtRoot() {
            return atRoot;
        }

        /** The names of the chosen entities that the user may view, by key. */
        public Map<String, String> getChosen() {
            return chosen;
        }

        /** How many entities were stored before that the user may not view. */
        public int getHiddenCount() {
            return selection.getNamesByKey().size() - chosen.size();
        }

        /** Whether the user can create a custom group in the browsed group. */
        public boolean isCustomGroups() {
            return customGroups;
        }

        /**
         * What the browsed group contains and the user may view, by type. A type without members
         * has an empty list.
         */
        public Map<String, List<JsonEntityBean>> getMembers() {
            final Map<String, List<JsonEntityBean>> result = new LinkedHashMap<>();
            if (entity != null) {
                for (final EntityEnum type : selection.getTypes()) {
                    result.put(
                            type.toString(),
                            children.stream()
                                    .filter(child -> child.getEntityType() == type)
                                    .collect(Collectors.toList()));
                }
            }
            return result;
        }

        public List<JsonEntityBean> getResults() {
            return results;
        }

        public @Nullable String getQuery() {
            return query;
        }

        public String key(JsonEntityBean member) {
            return EntitySelection.keyOf(member);
        }

        public String name(JsonEntityBean member) {
            return nameOf(member);
        }
    }

    /** What a form of the selector sent: the button that was used, and what was on the page. */
    public static final class Change {

        private @Nullable String add;
        private @Nullable String remove;
        private boolean next;
        private boolean back;
        private boolean cancel;
        private @Nullable String entity;
        private @Nullable String q;

        public void setAdd(String add) {
            this.add = add;
        }

        public void setRemove(String remove) {
            this.remove = remove;
        }

        public void setNext(String next) {
            this.next = true;
        }

        public void setBack(String back) {
            this.back = true;
        }

        public void setCancel(String cancel) {
            this.cancel = true;
        }

        public void setEntity(String entity) {
            this.entity = entity;
        }

        public void setQ(String q) {
            this.q = q;
        }

        public boolean goesOn() {
            return next;
        }

        public boolean goesBack() {
            return back;
        }

        public boolean cancels() {
            return cancel;
        }

        /** Shows the same group and search again, with the keyboard focus where the user was. */
        public void addTo(RedirectAttributes redirectAttributes) {
            if (entity != null) {
                redirectAttributes.addAttribute("entity", entity);
            }
            if (q != null) {
                redirectAttributes.addAttribute("q", q);
            }
            if (next) {
                // Next with nothing chosen
                redirectAttributes.addFlashAttribute("selectionMissing", true);
            }
            redirectAttributes.addFlashAttribute("lastChoice", add != null ? add : remove);
        }
    }
}
