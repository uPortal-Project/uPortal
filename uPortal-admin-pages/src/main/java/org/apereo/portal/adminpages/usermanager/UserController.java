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

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.portlet.PortletPreferences;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.adminpages.personlookup.PersonLookup;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.layout.IUserLayoutHelper;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.account.UserAccountHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IdentitySwapperManager;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

/**
 * Finds a user, shows the user, and does what can be done with any user: list the permissions,
 * reset the layout, sign in as the user, and delete the local account. The users of an LDAP server
 * or CAS have no local account.
 *
 * <p>Each step answers 404 for a user whom the administrator may not view, and then checks the
 * permission of its own.
 */
@AdminPage("user-manager")
public class UserController {

    /** The fname of Groups Administration, which delete.html links to. */
    private static final String GROUPS_FNAME = "groupsmanager";

    private final PersonLookup personLookup;
    private final UserAccountHelper accounts;
    private final EntitySelector entitySelector;
    private final IGroupListHelper groupListHelper;
    private final PermissionAssignments permissionAssignments;
    private final IAuthorizationService authorizationService;
    private final IdentitySwapperManager identitySwapperManager;
    private final IUserLayoutStore userLayoutStore;
    private final IUserLayoutHelper userLayoutHelper;
    private final IUserIdentityStore userIdentityStore;
    private final IPermissionStore permissionStore;
    private final IPortletDefinitionRegistry portletDefinitionRegistry;

    UserController(
            PersonLookup personLookup,
            UserAccountHelper accounts,
            EntitySelector entitySelector,
            IGroupListHelper groupListHelper,
            PermissionAssignments permissionAssignments,
            IAuthorizationService authorizationService,
            IdentitySwapperManager identitySwapperManager,
            IUserLayoutStore userLayoutStore,
            IUserLayoutHelper userLayoutHelper,
            IUserIdentityStore userIdentityStore,
            IPermissionStore permissionStore,
            IPortletDefinitionRegistry portletDefinitionRegistry) {
        this.personLookup = personLookup;
        this.accounts = accounts;
        this.entitySelector = entitySelector;
        this.groupListHelper = groupListHelper;
        this.permissionAssignments = permissionAssignments;
        this.authorizationService = authorizationService;
        this.identitySwapperManager = identitySwapperManager;
        this.userLayoutStore = userLayoutStore;
        this.userLayoutHelper = userLayoutHelper;
        this.userIdentityStore = userIdentityStore;
        this.permissionStore = permissionStore;
        this.portletDefinitionRegistry = portletDefinitionRegistry;
    }

    @GetMapping
    public String start() {
        return "user-manager/start";
    }

    @GetMapping("/find")
    public String find(
            @RequestParam(required = false) @Nullable String attribute,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            PortletPreferences preferences,
            Model model) {
        model.addAttribute(
                "lookup", personLookup.view(preferences, attribute, q, page.getPerson()));
        return "user-manager/find";
    }

    @GetMapping("/user")
    public String show(
            @RequestParam String username,
            AdminPageFrame page,
            HttpServletRequest request,
            Model model) {
        final IPerson admin = page.getPerson();
        final PersonAttributes user = personLookup.find(username, admin);
        final String name = user.getName();
        model.addAttribute("username", name);
        model.addAttribute(
                "attributes",
                accounts.groupPersonAttributes(withoutInternalAttributes(user), request));
        final List<JsonEntityBean> groups = accounts.getParentGroups(name);
        final List<JsonEntityBean> visibleGroups =
                groups.stream()
                        .filter(group -> entitySelector.canView(admin, group))
                        .collect(Collectors.toList());
        model.addAttribute("groups", visibleGroups);
        model.addAttribute("hiddenGroupCount", groups.size() - visibleGroups.size());
        model.addAttribute("canEdit", accounts.canEditUser(admin, name));
        model.addAttribute("canDelete", accounts.canDeleteUser(admin, name));
        model.addAttribute("canResetLayout", accounts.hasEditPermission(admin, name));
        model.addAttribute("canViewPermissions", canViewPermissions(admin));
        if (canImpersonate(request, admin, name)) {
            model.addAttribute("profiles", getProfiles());
        }
        return "user-manager/user";
    }

    @GetMapping("/user/permissions")
    public String showPermissions(@RequestParam String username, AdminPageFrame page, Model model) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        require(canViewPermissions(page.getPerson()));
        final JsonEntityBean entity =
                groupListHelper.getEntity(EntityEnum.PERSON.toString(), name, false);
        model.addAttribute("username", name);
        model.addAttribute(
                "back",
                "/user/permissions?username=" + UriUtils.encode(name, StandardCharsets.UTF_8));
        model.addAttribute(
                "assignedTo", permissionAssignments.getAssignmentsForEntity(entity, true));
        model.addAttribute(
                "assignedOn",
                permissionAssignments.getAssignmentsOnTarget(entity.getPrincipalString(), true));
        return "user-manager/permissions";
    }

    @GetMapping("/user/layout")
    public String confirmResetLayout(
            @RequestParam String username, AdminPageFrame page, Model model) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        require(accounts.hasEditPermission(page.getPerson(), name));
        model.addAttribute("username", name);
        return "user-manager/layout";
    }

    @PostMapping("/user/layout")
    public String resetLayout(
            @RequestParam String username,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        require(accounts.hasEditPermission(page.getPerson(), name));
        if (userIdentityStore.getPortalUserId(name) == null) {
            // The portal makes a user's layout when they sign in for the first time
            Notice.warning(redirectAttributes, "admin.user-manager.no-layout", name);
        } else {
            userLayoutHelper.resetUserLayoutAllProfiles(
                    new SimplePersonAttributes(name, Map.of(IPerson.USERNAME, List.of(name))));
            Notice.success(redirectAttributes, "layout.for.name.has.been.reset", name);
        }
        return redirectToUser(page, redirectAttributes, name);
    }

    /** Signs the administrator in as the user, until they sign out. */
    @PostMapping("/user/impersonate")
    public String impersonate(
            @RequestParam String username,
            @RequestParam(defaultValue = IUserProfile.DEFAULT_PROFILE_FNAME) String profile,
            AdminPageFrame page,
            HttpServletRequest request) {
        final IPerson admin = page.getPerson();
        final String name = personLookup.find(username, admin).getName();
        require(canImpersonate(request, admin, name));
        if (!profile.equals(IUserProfile.DEFAULT_PROFILE_FNAME)
                && !getProfiles().containsKey(profile)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        identitySwapperManager.impersonateUser(
                request.getSession(), admin.getUserName(), name, profile);
        return "redirect:/Login";
    }

    @GetMapping("/user/delete")
    public String confirmDelete(@RequestParam String username, AdminPageFrame page, Model model) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        final IPerson admin = page.getPerson();
        require(accounts.canDeleteUser(admin, name));
        model.addAttribute("username", name);
        // Somebody of the same name can still be in a directory, so the page says what stays
        final JsonEntityBean entity =
                groupListHelper.getEntity(EntityEnum.PERSON.toString(), name, false);
        model.addAttribute(
                "permissionCount",
                permissionStore.select(null, entity.getPrincipalString(), null, null, null).length);
        model.addAttribute("canViewPermissions", canViewPermissions(admin));
        model.addAttribute("groupCount", accounts.countStoredMemberships(name));
        model.addAttribute("canOpenGroups", canOpenGroups(admin));
        return "user-manager/delete";
    }

    @PostMapping("/user/delete")
    public String delete(
            @RequestParam String username,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        require(accounts.canDeleteUser(page.getPerson(), name));
        accounts.deleteAccount(page.getPerson(), name);
        Notice.success(redirectAttributes, "admin.user-manager.deleted", name);
        return "redirect:" + page.getPath();
    }

    /**
     * Somebody who acts as another user already can't go on to a third one, because their next
     * sign-in returns them to their own account.
     */
    private boolean canImpersonate(HttpServletRequest request, IPerson admin, String username) {
        return !identitySwapperManager.isImpersonating(request)
                && identitySwapperManager.canImpersonateUser(admin, username);
    }

    private boolean canOpenGroups(IPerson admin) {
        final IPortletDefinition groups =
                portletDefinitionRegistry.getPortletDefinitionByFname(GROUPS_FNAME);
        return groups != null
                && getPrincipal(admin).canRender(groups.getPortletDefinitionId().getStringId());
    }

    private IAuthorizationPrincipal getPrincipal(IPerson admin) {
        return authorizationService.newPrincipal(
                admin.getEntityIdentifier().getKey(), admin.getEntityIdentifier().getType());
    }

    /** As the REST API asks for permission assignments. */
    private boolean canViewPermissions(IPerson admin) {
        return getPrincipal(admin)
                .hasPermission(
                        IPermission.PORTAL_PERMISSIONS,
                        IPermission.VIEW_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET);
    }

    /** The names of the portal's profiles by their fname, without the default one. */
    private Map<String, String> getProfiles() {
        final Map<?, ?> profiles = userLayoutStore.getSystemProfileList();
        return profiles.values().stream()
                .map(IUserProfile.class::cast)
                .filter(
                        profile ->
                                !IUserProfile.DEFAULT_PROFILE_FNAME.equals(
                                        profile.getProfileFname()))
                .sorted(Comparator.comparing(IUserProfile::getProfileName))
                .collect(
                        Collectors.toMap(
                                IUserProfile::getProfileFname,
                                IUserProfile::getProfileName,
                                (first, second) -> first,
                                LinkedHashMap::new));
    }

    private static PersonAttributes withoutInternalAttributes(PersonAttributes user) {
        final Map<String, List<Object>> attributes = new HashMap<>(user.getAttributes());
        attributes.keySet().removeAll(UserAccountHelper.INTERNAL_ATTRIBUTES);
        return new SimplePersonAttributes(user.getName(), attributes);
    }

    static void require(boolean allowed) {
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    /** A user name can have any character, so it is a parameter and not a part of the path. */
    static String redirectToUser(
            AdminPageFrame page, RedirectAttributes redirectAttributes, String username) {
        redirectAttributes.addAttribute("username", username);
        return "redirect:" + page.getPath() + "/user";
    }
}
