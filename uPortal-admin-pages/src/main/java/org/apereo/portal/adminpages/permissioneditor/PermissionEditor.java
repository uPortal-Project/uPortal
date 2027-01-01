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
package org.apereo.portal.adminpages.permissioneditor;

import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.customgroup.CustomGroups;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * What the {@link PermissionEditorController} of every page does. Each method that shows or changes
 * assignments checks that the user may view or edit permissions, whatever the page has checked.
 */
@Component
public class PermissionEditor {

    /** The number of an entity type and a key, such as {@code 3.local.1}. */
    private static final Pattern PRINCIPAL = Pattern.compile("\\d{1,9}\\..+");

    final EntitySelector entitySelector;
    final Drafts drafts;
    final CustomGroups customGroups;
    private final AllPermissions allPermissions;
    private final IAuthorizationService authorizationService;
    private final IPermissionOwnerDao permissionOwnerDao;
    private final IPermissionTargetProviderRegistry targetProviderRegistry;
    private final IPermissionAdministrationHelper helper;
    private final PermissionAssignmentTree assignmentTree;
    private final IGroupListHelper groupListHelper;

    public PermissionEditor(
            EntitySelector entitySelector,
            Drafts drafts,
            CustomGroups customGroups,
            AllPermissions allPermissions,
            IAuthorizationService authorizationService,
            IPermissionOwnerDao permissionOwnerDao,
            IPermissionTargetProviderRegistry targetProviderRegistry,
            IPermissionAdministrationHelper helper,
            PermissionAssignmentTree assignmentTree,
            IGroupListHelper groupListHelper) {
        this.entitySelector = entitySelector;
        this.drafts = drafts;
        this.customGroups = customGroups;
        this.allPermissions = allPermissions;
        this.authorizationService = authorizationService;
        this.permissionOwnerDao = permissionOwnerDao;
        this.targetProviderRegistry = targetProviderRegistry;
        this.helper = helper;
        this.assignmentTree = assignmentTree;
        this.groupListHelper = groupListHelper;
    }

    /**
     * The people and groups with an assignment, and the others that the user has chosen.
     *
     * @param shown the id of the draft with the {@link ShownPrincipals}. Without the draft, only
     *     the ones with an assignment are left
     */
    View view(
            PermissionReference permission,
            @Nullable String shown,
            HttpSession session,
            IPerson person) {
        checkMayView(permission, person);
        final Found found = find(permission);
        return new View(
                permission,
                shown,
                found.activity.getName(),
                found.target.getName(),
                assignmentTree.getAssignments(
                        getPrincipals(found, permission, shown, session),
                        permission.getOwner(),
                        permission.getActivity(),
                        permission.getTarget()),
                helper.canEditPermission(person, permission.getTarget()));
    }

    private Set<String> getPrincipals(
            Found found,
            PermissionReference permission,
            @Nullable String shown,
            HttpSession session) {
        final Set<String> result =
                new LinkedHashSet<>(
                        helper.getCurrentPrincipals(
                                found.owner, found.activity, permission.getTarget()));
        result.addAll(getShown(shown, session));
        return result;
    }

    private Set<String> getShown(@Nullable String shown, HttpSession session) {
        if (shown == null) {
            return Set.of();
        }
        try {
            return drafts.get(session, shown, ShownPrincipals.class).getPrincipals();
        } catch (Drafts.DraftGoneException e) {
            return Set.of();
        }
    }

    /** Keeps the principals in a draft with those that were shown before, and returns its id. */
    String show(Collection<String> principals, @Nullable String shown, HttpSession session) {
        final Set<String> all = new LinkedHashSet<>(getShown(shown, session));
        all.addAll(principals);
        if (shown != null) {
            drafts.remove(session, shown);
        }
        return drafts.add(session, new ShownPrincipals(all));
    }

    /** Checks that the user may change the assignments of this permission, and that it exists. */
    void checkMayEdit(PermissionReference permission, IPerson person) {
        checkMayView(permission, person);
        if (!helper.canEditPermission(person, permission.getTarget())) {
            throw new RuntimeAuthorizationException(person, "EDIT_PERMISSIONS", "ALL");
        }
        find(permission);
    }

    /**
     * What the user has to confirm before these changes, because it takes every permission away.
     *
     * @return {@code null} when there is nothing to confirm
     */
    @Nullable Loss findLoss(
            PermissionReference permission, Map<String, Assignment.Type> changes, IPerson person) {
        checkMayEdit(permission, person);
        if (!AllPermissions.isActivity(permission.getOwner(), permission.getActivity())) {
            return null;
        }
        final Map<String, Assignment.Type> losers = new LinkedHashMap<>();
        final List<String> names = new ArrayList<>();
        for (final String principal : allPermissions.getLosers(changes)) {
            losers.put(principal, changes.get(principal));
            names.add(allPermissions.nameOf(principal));
        }
        final IAuthorizationPrincipal user =
                authorizationService.newPrincipal(
                        person.getEntityIdentifier().getKey(),
                        person.getEntityIdentifier().getType());
        final boolean own = allPermissions.isLostWith(user, changes);
        return losers.isEmpty() && !own ? null : new Loss(losers, names, own);
    }

    /**
     * Grants or denies the permission, or leaves a principal with what it inherits. Nothing is
     * stored when one of the principals can't be found.
     */
    void assign(
            PermissionReference permission, Map<String, Assignment.Type> changes, IPerson person) {
        checkMayEdit(permission, person);
        changes.forEach(
                (principal, type) -> {
                    final JsonEntityBean entity = findEntity(principal);
                    // What a person has can be taken away after the person has left
                    if (entity == null
                            || PermissionEditorController.isOwn(type)
                                    && !entitySelector.exists(entity)) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
                    }
                });
        changes.forEach(
                (principal, type) ->
                        assignmentTree.assign(
                                principal,
                                permission.getOwner(),
                                permission.getActivity(),
                                permission.getTarget(),
                                type));
    }

    /** A selection of people and groups that starts with the ones that the editor shows. */
    EntitySelection newSelection(
            PermissionReference permission, @Nullable String shown, HttpSession session) {
        final EntitySelection selection =
                new EntitySelection(
                                List.of(EntityEnum.GROUP, EntityEnum.PERSON),
                                true,
                                groupListHelper.getRootEntity(EntityEnum.GROUP.toString()))
                        .withCustomGroups();
        for (final String principal : getPrincipals(find(permission), permission, shown, session)) {
            final JsonEntityBean entity = findEntity(principal);
            if (entity != null) {
                selection.addStored(entity);
            }
        }
        return selection;
    }

    private @Nullable JsonEntityBean findEntity(String principal) {
        return PRINCIPAL.matcher(principal).matches()
                ? groupListHelper.getEntityForPrincipal(principal)
                : null;
    }

    private void checkMayView(PermissionReference permission, IPerson person) {
        if (!helper.canViewPermission(person, permission.getTarget())) {
            throw new RuntimeAuthorizationException(person, "VIEW_PERMISSIONS", "ALL");
        }
    }

    private Found find(PermissionReference permission) {
        final IPermissionOwner owner = permissionOwnerDao.getPermissionOwner(permission.getOwner());
        final IPermissionActivity activity =
                owner != null
                        ? permissionOwnerDao.getPermissionActivity(
                                permission.getOwner(), permission.getActivity())
                        : null;
        final IPermissionTargetProvider provider =
                activity != null
                        ? targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey())
                        : null;
        final IPermissionTarget target =
                provider != null ? provider.getTarget(permission.getTarget()) : null;
        if (owner == null || activity == null || target == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new Found(owner, activity, target);
    }

    private static final class Found {

        private final IPermissionOwner owner;
        private final IPermissionActivity activity;
        private final IPermissionTarget target;

        private Found(
                IPermissionOwner owner, IPermissionActivity activity, IPermissionTarget target) {
            this.owner = owner;
            this.activity = activity;
            this.target = target;
        }
    }

    /** Who loses the permission to do everything. */
    public static final class Loss {

        private final Map<String, Assignment.Type> losers;
        private final List<String> names;
        private final boolean own;

        private Loss(Map<String, Assignment.Type> losers, List<String> names, boolean own) {
            this.losers = losers;
            this.names = names;
            this.own = own;
        }

        /** The names of those who lose it by a change to them. */
        public List<String> getNames() {
            return names;
        }

        /** What each of the {@link #getNames()} gets, in the same order. */
        public List<Assignment.Type> getTypes() {
            return new ArrayList<>(losers.values());
        }

        /** What the user confirms. It differs when someone else loses it, or the user does. */
        public String getKey() {
            return own + " " + losers;
        }

        /** Whether the user loses it too. */
        public boolean isOwn() {
            return own;
        }
    }

    /** What the template shows. */
    public static final class View {

        private final PermissionReference permission;
        private final @Nullable String shown;
        private final String activityName;
        private final String targetName;
        private final List<Assignment> assignments;
        private final boolean editable;

        private View(
                PermissionReference permission,
                @Nullable String shown,
                String activityName,
                String targetName,
                List<Assignment> assignments,
                boolean editable) {
            this.permission = permission;
            this.shown = shown;
            this.activityName = activityName;
            this.targetName = targetName;
            this.assignments = assignments;
            this.editable = editable;
        }

        public PermissionReference getPermission() {
            return permission;
        }

        public @Nullable String getShown() {
            return shown;
        }

        public String getActivityName() {
            return activityName;
        }

        public String getTargetName() {
            return targetName;
        }

        /** The roots of the tree of people and groups. */
        public List<Assignment> getAssignments() {
            return assignments;
        }

        /** Whether the user may change the assignments. */
        public boolean isEditable() {
            return editable;
        }

        /** Whether the principal has {@code GRANT}, {@code DENY} or {@code INHERIT} itself. */
        public boolean has(Assignment assignment, String type) {
            return type.equals(
                    PermissionEditorController.isOwn(assignment.getType())
                            ? assignment.getType().toString()
                            : PermissionEditorController.INHERIT);
        }

        /**
         * What the form sends for a choice. It is empty for the one that the principal has, so a
         * choice that the user leaves alone changes nothing.
         */
        public String change(Assignment assignment, String type) {
            return has(assignment, type) ? "" : type + ":" + assignment.getPrincipalId();
        }
    }
}
