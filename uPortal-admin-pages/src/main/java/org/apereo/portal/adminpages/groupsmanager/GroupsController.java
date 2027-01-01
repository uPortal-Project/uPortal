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
package org.apereo.portal.adminpages.groupsmanager;

import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

/** Finds a group, shows it, and changes its details or deletes it. */
@AdminPage("groups-manager")
public class GroupsController {

    private static final Set<EntityEnum> GROUP_TYPES =
            Set.of(EntityEnum.GROUP, EntityEnum.CATEGORY);

    private final GroupAccess access;
    private final GroupAdministrationHelper helper;
    private final IGroupListHelper groupListHelper;
    private final EntitySelector entitySelector;
    private final Drafts drafts;
    private final PermissionAssignments permissionAssignments;
    private final IAuthorizationService authorizationService;

    GroupsController(
            GroupAccess access,
            GroupAdministrationHelper helper,
            IGroupListHelper groupListHelper,
            EntitySelector entitySelector,
            Drafts drafts,
            PermissionAssignments permissionAssignments,
            IAuthorizationService authorizationService) {
        this.access = access;
        this.helper = helper;
        this.groupListHelper = groupListHelper;
        this.entitySelector = entitySelector;
        this.drafts = drafts;
        this.permissionAssignments = permissionAssignments;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    public String start() {
        return "groups-manager/start";
    }

    /* Choosing a group */

    @GetMapping("/select")
    public String startSelection(
            @RequestParam String type, AdminPageFrame page, HttpSession session) {
        final EntityEnum groupType = EntityEnum.getEntityEnum(type);
        if (groupType == null || !GROUP_TYPES.contains(groupType)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        final EntitySelection selection =
                new EntitySelection(
                                List.of(groupType),
                                false,
                                groupListHelper.getRootEntity(groupType.toString()))
                        .withCustomGroups();
        return "redirect:"
                + page.getPath()
                + "/select/"
                + drafts.add(session, new GroupChoice(selection));
    }

    @GetMapping("/select/{draft}")
    public String select(
            @PathVariable String draft,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final EntitySelection selection = drafts.get(session, draft, GroupChoice.class).selection;
        model.addAttribute("path", "/select/" + draft);
        model.addAttribute("selector", entitySelector.view(selection, entity, q, page.getPerson()));
        return "groups-manager/select";
    }

    @PostMapping("/select/{draft}")
    public String changeSelection(
            @PathVariable String draft,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        if (change.cancels() || change.goesBack()) {
            drafts.remove(session, draft);
            return "redirect:" + page.getPath();
        }
        final IPerson person = page.getPerson();
        drafts.change(
                session,
                draft,
                GroupChoice.class,
                choice -> entitySelector.apply(change, choice.selection, person));
        final EntitySelection selection = drafts.get(session, draft, GroupChoice.class).selection;
        if (change.goesOn() && !selection.isEmpty()) {
            final JsonEntityBean group =
                    entitySelector.getSelected(selection, page.getPerson()).stream()
                            .findFirst()
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            drafts.remove(session, draft);
            return redirectToGroup(page, redirectAttributes, group.getId());
        }
        change.addTo(redirectAttributes);
        return "redirect:" + page.getPath() + "/select/" + draft;
    }

    /* A group */

    @GetMapping("/group")
    public String show(@RequestParam String key, AdminPageFrame page, Model model) {
        final GroupForm group = access.getViewableGroup(page.getPerson(), key);
        final IPerson person = page.getPerson();
        model.addAttribute("group", group);
        final List<JsonEntityBean> members =
                group.getMembers().stream()
                        .filter(member -> entitySelector.canView(page.getPerson(), member))
                        .collect(Collectors.toList());
        model.addAttribute("members", members);
        model.addAttribute("hiddenCount", group.getMembers().size() - members.size());
        model.addAttribute("canEdit", access.canEdit(person, key));
        model.addAttribute("canDelete", access.canDelete(person, key));
        model.addAttribute("canCreateMember", access.canCreateMember(person, key));
        model.addAttribute("canViewPermissions", canViewPermissions(person));
        return "groups-manager/group";
    }

    @GetMapping("/group/details")
    public String editDetails(@RequestParam String key, AdminPageFrame page, Model model) {
        final GroupForm group = access.getEditableGroup(page.getPerson(), key);
        model.addAttribute("group", group);
        model.addAttribute(
                "details",
                new GroupDetails(
                        nullToEmpty(group.getName()), nullToEmpty(group.getDescription())));
        return "groups-manager/details";
    }

    @PostMapping("/group/details")
    public String saveDetails(
            @RequestParam String key,
            @ModelAttribute("details") GroupDetails details,
            BindingResult errors,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final GroupForm group = access.getEditableGroup(page.getPerson(), key);
        details.validate(errors);
        if (errors.hasErrors()) {
            model.addAttribute("group", group);
            return "groups-manager/details";
        }
        group.setName(details.getName());
        group.setDescription(details.getDescription());
        helper.updateGroupDetails(group, page.getPerson());
        Notice.success(redirectAttributes, "admin.groups-manager.saved", details.getName());
        return redirectToGroup(page, redirectAttributes, key);
    }

    @GetMapping("/group/permissions")
    public String showPermissions(@RequestParam String key, AdminPageFrame page, Model model) {
        final GroupForm group = access.getViewableGroup(page.getPerson(), key);
        if (!canViewPermissions(page.getPerson())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        final JsonEntityBean entity = groupListHelper.getEntity(group.getType(), key, false);
        model.addAttribute("group", group);
        model.addAttribute(
                "back", "/group/permissions?key=" + UriUtils.encode(key, StandardCharsets.UTF_8));
        model.addAttribute(
                "assignedTo", permissionAssignments.getAssignmentsForEntity(entity, true));
        model.addAttribute(
                "assignedOn",
                permissionAssignments.getAssignmentsOnTarget(entity.getPrincipalString(), true));
        return "groups-manager/permissions";
    }

    @GetMapping("/group/delete")
    public String confirmDelete(@RequestParam String key, AdminPageFrame page, Model model) {
        model.addAttribute("group", access.getDeletableGroup(page.getPerson(), key));
        return "groups-manager/delete";
    }

    @PostMapping("/group/delete")
    public String delete(
            @RequestParam String key, AdminPageFrame page, RedirectAttributes redirectAttributes) {
        final GroupForm group = access.getDeletableGroup(page.getPerson(), key);
        helper.deleteGroup(key, page.getPerson());
        Notice.success(redirectAttributes, "admin.groups-manager.deleted", group.getName());
        return "redirect:" + page.getPath();
    }

    /** As the REST API asks for permission assignments. */
    private boolean canViewPermissions(IPerson person) {
        return authorizationService
                .newPrincipal(
                        person.getEntityIdentifier().getKey(),
                        person.getEntityIdentifier().getType())
                .hasPermission(
                        IPermission.PORTAL_PERMISSIONS,
                        IPermission.VIEW_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET);
    }

    /** A group's key can have any character, so it is a parameter and not a part of the path. */
    static String redirectToGroup(
            AdminPageFrame page, RedirectAttributes redirectAttributes, String key) {
        redirectAttributes.addAttribute("key", key);
        return "redirect:" + page.getPath() + "/group";
    }

    static String nullToEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }

    /** The draft of the step that finds a group. */
    static final class GroupChoice implements Serializable {
        private static final long serialVersionUID = 1L;
        private final EntitySelection selection;

        GroupChoice(EntitySelection selection) {
            this.selection = selection;
        }
    }
}
