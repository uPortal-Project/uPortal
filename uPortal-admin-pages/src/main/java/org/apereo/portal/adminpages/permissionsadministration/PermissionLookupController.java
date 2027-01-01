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
package org.apereo.portal.adminpages.permissionsadministration;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.adminpages.permissioneditor.AllPermissions;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

/**
 * Answers whether a person or group has a permission, and on which targets. The user types a part
 * of both names and chooses among what was found.
 */
@AdminPage("permissions-administration")
public class PermissionLookupController {

    private final PermissionCatalog catalog;
    private final PermissionAssignments permissionAssignments;
    private final EntitySelector entitySelector;
    private final IGroupListHelper groupListHelper;
    private final AllPermissions allPermissions;

    PermissionLookupController(
            PermissionCatalog catalog,
            PermissionAssignments permissionAssignments,
            EntitySelector entitySelector,
            IGroupListHelper groupListHelper,
            AllPermissions allPermissions) {
        this.catalog = catalog;
        this.permissionAssignments = permissionAssignments;
        this.entitySelector = entitySelector;
        this.groupListHelper = groupListHelper;
        this.allPermissions = allPermissions;
    }

    @GetMapping("/lookup")
    public String find(
            @RequestParam(defaultValue = "") String who,
            @RequestParam(defaultValue = "") String what,
            AdminPageFrame page,
            Model model) {
        catalog.checkMayView(page.getPerson());
        final List<JsonEntityBean> principals =
                entitySelector.search(
                        List.of(EntityEnum.GROUP, EntityEnum.PERSON), who, page.getPerson());
        final List<Permission> permissions = search(what);
        if (principals.size() == 1 && permissions.size() == 1) {
            return "redirect:"
                    + page.getPath()
                    + pathOf(EntitySelection.keyOf(principals.get(0)), permissions.get(0).getKey());
        }
        model.addAttribute("who", who.trim());
        model.addAttribute("what", what.trim());
        model.addAttribute("principals", principals);
        model.addAttribute("permissions", permissions);
        return "permissions-administration/lookup";
    }

    /**
     * @param principal the type and id of a person or group ({@link EntitySelection#keyOf})
     * @param permission the owner and the activity. Without it, every permission of the principal
     */
    @GetMapping("/lookup/answer")
    public String answer(
            @RequestParam String principal,
            @RequestParam(defaultValue = "") String permission,
            AdminPageFrame page,
            Model model) {
        catalog.checkMayView(page.getPerson());
        final JsonEntityBean entity = findPrincipal(principal, page);
        List<JsonPermission> assignments =
                permissionAssignments.getAssignmentsForEntity(entity, true);
        if (!permission.isEmpty()) {
            final String[] parts = permission.split(Permission.SEPARATOR, 2);
            if (parts.length < 2) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            model.addAttribute("activity", catalog.getActivity(parts[0], parts[1]));
            assignments =
                    assignments.stream()
                            .filter(
                                    found ->
                                            parts[0].equals(found.getOwnerKey())
                                                    && parts[1].equals(found.getActivityKey()))
                            .collect(Collectors.toList());
        }
        model.addAttribute("principal", principal);
        model.addAttribute("name", entity.getName() != null ? entity.getName() : entity.getId());
        model.addAttribute("assignments", assignments);
        model.addAttribute(
                "allFrom",
                String.join(
                        ", ",
                        allPermissions.getSources(groupListHelper.getPrincipalForEntity(entity))));
        model.addAttribute("back", pathOf(principal, permission));
        return "permissions-administration/answer";
    }

    private JsonEntityBean findPrincipal(String key, AdminPageFrame page) {
        final String[] parts = key.split(":", 2);
        final EntityEnum type = EntityEnum.getEntityEnum(parts[0]);
        final JsonEntityBean entity =
                parts.length == 2 && (type == EntityEnum.PERSON || type == EntityEnum.GROUP)
                        ? groupListHelper.getEntity(type.toString(), parts[1], false)
                        : null;
        if (entity == null
                || !entitySelector.exists(entity)
                || !entitySelector.canView(page.getPerson(), entity)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return entity;
    }

    private List<Permission> search(String text) {
        final String lower = text.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) {
            return List.of();
        }
        return catalog.getOwners().stream()
                .flatMap(
                        owner ->
                                owner.getActivities().stream()
                                        .sorted()
                                        .map(activity -> new Permission(owner, activity)))
                .filter(permission -> permission.name.toLowerCase(Locale.ROOT).contains(lower))
                .collect(Collectors.toList());
    }

    private static String pathOf(String principal, String permission) {
        return "/lookup/answer?principal="
                + UriUtils.encode(principal, StandardCharsets.UTF_8)
                + "&permission="
                + UriUtils.encode(permission, StandardCharsets.UTF_8);
    }

    /** A permission that was found, with its owner, because several owners can use one name. */
    public static final class Permission {

        private static final String SEPARATOR = ":";

        private final String key;
        private final String name;
        private final String ownerName;

        private Permission(IPermissionOwner owner, IPermissionActivity activity) {
            this.key = owner.getFname() + SEPARATOR + activity.getFname();
            this.name = activity.getName();
            this.ownerName = owner.getName();
        }

        public String getKey() {
            return key;
        }

        public String getName() {
            return name;
        }

        public String getOwnerName() {
            return ownerName;
        }
    }
}
