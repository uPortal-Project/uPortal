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
import java.util.Map;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.permissioneditor.AllPermissions;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

/** Finds a permission by its category, and shows and deletes its assignments. */
@AdminPage("permissions-administration")
public class PermissionsController {

    static final int PAGE_SIZE = 50;

    private final PermissionCatalog catalog;
    private final AllPermissions allPermissions;
    private final IAuthorizationService authorizationService;

    PermissionsController(
            PermissionCatalog catalog,
            AllPermissions allPermissions,
            IAuthorizationService authorizationService) {
        this.catalog = catalog;
        this.allPermissions = allPermissions;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    public String showOwners(Model model) {
        model.addAttribute("owners", catalog.getOwners());
        return "permissions-administration/owners";
    }

    @GetMapping("/owner")
    public String showActivities(@RequestParam String owner, Model model) {
        model.addAttribute("owner", catalog.getOwner(owner));
        return "permissions-administration/activities";
    }

    @GetMapping("/activity")
    public String showAssignments(
            @RequestParam String owner,
            @RequestParam String activity,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "1") int number,
            AdminPageFrame page,
            Model model) {
        catalog.checkMayView(page.getPerson());
        final IPermissionActivity found = addActivity(owner, activity, model);
        final String text = q.trim();
        final List<StoredAssignment> assignments =
                catalog.getAssignments(owner, found).stream()
                        .filter(assignment -> assignment.contains(text))
                        .collect(Collectors.toList());
        final int numbers = Math.max(1, (assignments.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        final int shown = Math.min(Math.max(number, 1), numbers);
        final int start = (shown - 1) * PAGE_SIZE;
        model.addAttribute(
                "assignments",
                assignments.subList(start, Math.min(start + PAGE_SIZE, assignments.size())));
        model.addAttribute("total", assignments.size());
        model.addAttribute("q", text);
        model.addAttribute("number", shown);
        model.addAttribute("numbers", numbers);
        model.addAttribute("canEdit", catalog.mayEdit(page.getPerson()));
        model.addAttribute("back", pathOf(owner, activity));
        return "permissions-administration/assignments";
    }

    /** Chooses the target of a new assignment. The permission editor does the rest. */
    @GetMapping("/activity/target")
    public String chooseTarget(
            @RequestParam String owner,
            @RequestParam String activity,
            @RequestParam(defaultValue = "") String q,
            AdminPageFrame page,
            Model model) {
        catalog.checkMayEdit(page.getPerson());
        final IPermissionActivity found = addActivity(owner, activity, model);
        model.addAttribute("q", q.trim());
        model.addAttribute("targets", catalog.searchTargets(found, q));
        model.addAttribute("back", pathOf(owner, activity));
        return "permissions-administration/target";
    }

    @GetMapping("/activity/delete")
    public String confirmDelete(
            @RequestParam String owner,
            @RequestParam String activity,
            @RequestParam String principal,
            @RequestParam String target,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        catalog.checkMayEdit(page.getPerson());
        final IPermissionActivity found = catalog.getActivity(owner, activity);
        final StoredAssignment assignment = catalog.findAssignment(owner, found, principal, target);
        if (assignment == null) {
            return showCurrentList(owner, activity, page, redirectAttributes);
        }
        addActivity(owner, activity, model);
        model.addAttribute("assignment", assignment);
        model.addAttribute("removesAll", removesAll(owner, activity, assignment));
        model.addAttribute("removesOwn", removesOwn(owner, activity, assignment, page.getPerson()));
        return "permissions-administration/delete";
    }

    @PostMapping("/activity/delete")
    public String delete(
            @RequestParam String owner,
            @RequestParam String activity,
            @RequestParam String principal,
            @RequestParam String target,
            @RequestParam String type,
            @RequestParam(defaultValue = "false") boolean own,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        catalog.checkMayEdit(page.getPerson());
        final IPermissionActivity found = catalog.getActivity(owner, activity);
        final StoredAssignment assignment = catalog.findAssignment(owner, found, principal, target);
        if (assignment == null || !assignment.getType().equals(type)) {
            // Not what the user has confirmed
            return showCurrentList(owner, activity, page, redirectAttributes);
        }
        if (!own && removesOwn(owner, activity, assignment, page.getPerson())) {
            // It wasn't so when the user confirmed. The page says it now
            redirectAttributes.addAttribute("owner", owner);
            redirectAttributes.addAttribute("activity", activity);
            redirectAttributes.addAttribute("principal", principal);
            redirectAttributes.addAttribute("target", target);
            return "redirect:" + page.getPath() + "/activity/delete";
        }
        catalog.delete(owner, found, assignment);
        Notice.success(
                redirectAttributes,
                "admin.permissions-administration.deleted",
                assignment.getPrincipalName());
        return "redirect:" + page.getPath() + pathOf(owner, activity);
    }

    private static boolean removesAll(String owner, String activity, StoredAssignment assignment) {
        return AllPermissions.isActivity(owner, activity)
                && IPermission.PERMISSION_TYPE_GRANT.equals(assignment.getType());
    }

    /** Whether the user would lose the permission to do everything too. */
    private boolean removesOwn(
            String owner, String activity, StoredAssignment assignment, IPerson person) {
        return removesAll(owner, activity, assignment)
                && allPermissions.isLostWith(
                        getPrincipal(person),
                        Map.of(assignment.getPrincipal(), Assignment.Type.INHERIT_DENY));
    }

    private static String showCurrentList(
            String owner,
            String activity,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        Notice.warning(redirectAttributes, "admin.permissions-administration.changed");
        return "redirect:" + page.getPath() + pathOf(owner, activity);
    }

    private IAuthorizationPrincipal getPrincipal(IPerson person) {
        return authorizationService.newPrincipal(
                person.getEntityIdentifier().getKey(), person.getEntityIdentifier().getType());
    }

    private IPermissionActivity addActivity(String owner, String activity, Model model) {
        final IPermissionActivity found = catalog.getActivity(owner, activity);
        model.addAttribute("owner", catalog.getOwner(owner));
        model.addAttribute("activity", found);
        return found;
    }

    /** The assignments of a permission, after the page's own path. */
    private static String pathOf(String owner, String activity) {
        return "/activity?owner="
                + UriUtils.encode(owner, StandardCharsets.UTF_8)
                + "&activity="
                + UriUtils.encode(activity, StandardCharsets.UTF_8);
    }
}
