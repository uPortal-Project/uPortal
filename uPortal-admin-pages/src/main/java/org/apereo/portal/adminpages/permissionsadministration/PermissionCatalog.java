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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The permissions that exist, and who was granted or denied them. A method that finds something
 * answers 404 when it doesn't exist.
 */
@Component
class PermissionCatalog {

    private static final Comparator<IPermissionTarget> TARGETS_BY_NAME =
            Comparator.comparing(PermissionCatalog::nameOf, String.CASE_INSENSITIVE_ORDER);

    /** The number of the entity type, then the key. The store can't read anything else. */
    private static final Pattern PRINCIPAL = Pattern.compile("\\d{1,9}\\..+", Pattern.DOTALL);

    private final IPermissionOwnerDao permissionOwnerDao;
    private final IPermissionTargetProviderRegistry targetProviderRegistry;
    private final IPermissionStore permissionStore;
    private final IPermissionAdministrationHelper helper;
    private final IGroupListHelper groupListHelper;
    private final IAuthorizationService authorizationService;

    PermissionCatalog(
            IPermissionOwnerDao permissionOwnerDao,
            IPermissionTargetProviderRegistry targetProviderRegistry,
            IPermissionStore permissionStore,
            IPermissionAdministrationHelper helper,
            IGroupListHelper groupListHelper,
            IAuthorizationService authorizationService) {
        this.permissionOwnerDao = permissionOwnerDao;
        this.targetProviderRegistry = targetProviderRegistry;
        this.permissionStore = permissionStore;
        this.helper = helper;
        this.groupListHelper = groupListHelper;
        this.authorizationService = authorizationService;
    }

    /** Checks that the user may see who has a permission. */
    void checkMayView(IPerson person) {
        if (!helper.canViewPermission(person, IPermission.ALL_TARGET)) {
            throw new RuntimeAuthorizationException(
                    person, IPermission.VIEW_PERMISSIONS_ACTIVITY, IPermission.ALL_TARGET);
        }
    }

    boolean mayEdit(IPerson person) {
        return helper.canEditPermission(person, IPermission.ALL_TARGET);
    }

    void checkMayEdit(IPerson person) {
        checkMayView(person);
        if (!mayEdit(person)) {
            throw new RuntimeAuthorizationException(
                    person, IPermission.EDIT_PERMISSIONS_ACTIVITY, IPermission.ALL_TARGET);
        }
    }

    List<IPermissionOwner> getOwners() {
        return permissionOwnerDao.getAllPermissionOwners().stream()
                .sorted(
                        Comparator.comparing(
                                IPermissionOwner::getName, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    IPermissionOwner getOwner(String owner) {
        return found(permissionOwnerDao.getPermissionOwner(owner));
    }

    IPermissionActivity getActivity(String owner, String activity) {
        getOwner(owner);
        return found(permissionOwnerDao.getPermissionActivity(owner, activity));
    }

    /** The targets whose name or key contains the text. */
    List<IPermissionTarget> searchTargets(IPermissionActivity activity, String text) {
        final String lower = text.trim().toLowerCase(Locale.ROOT);
        final IPermissionTargetProvider provider =
                targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey());
        if (provider == null || lower.isEmpty()) {
            return List.of();
        }
        final Collection<IPermissionTarget> targets = provider.searchTargets(lower);
        return targets.stream()
                .filter(
                        target ->
                                nameOf(target).toLowerCase(Locale.ROOT).contains(lower)
                                        || target.getKey().toLowerCase(Locale.ROOT).contains(lower))
                .sorted(TARGETS_BY_NAME)
                .collect(Collectors.toList());
    }

    /** Everything that is stored for the permission. */
    List<StoredAssignment> getAssignments(String owner, IPermissionActivity activity) {
        final List<StoredAssignment> result = new ArrayList<>();
        for (final IPermission permission :
                permissionStore.select(owner, null, activity.getFname(), null, null)) {
            result.add(toAssignment(permission, activity));
        }
        result.sort(StoredAssignment.BY_NAME);
        return result;
    }

    @Nullable StoredAssignment findAssignment(
            String owner, IPermissionActivity activity, String principal, String target) {
        if (!PRINCIPAL.matcher(principal).matches()) {
            return null;
        }
        final IPermission[] stored =
                permissionStore.select(owner, principal, activity.getFname(), target, null);
        return Arrays.stream(stored)
                .findFirst()
                .map(permission -> toAssignment(permission, activity))
                .orElse(null);
    }

    /** Works also for a principal or a target that was deleted. */
    void delete(String owner, IPermissionActivity activity, StoredAssignment assignment) {
        authorizationService.removePermissions(
                permissionStore.select(
                        owner,
                        assignment.getPrincipal(),
                        activity.getFname(),
                        assignment.getTarget(),
                        null));
    }

    private StoredAssignment toAssignment(IPermission permission, IPermissionActivity activity) {
        final String principal = permission.getPrincipal();
        final JsonEntityBean entity = groupListHelper.getEntityForPrincipal(principal);
        final String principalName = entity != null ? entity.getName() : null;
        final IPermissionTargetProvider provider =
                targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey());
        final IPermissionTarget target =
                provider != null ? provider.getTarget(permission.getTarget()) : null;
        return new StoredAssignment(
                principal,
                principalName != null ? principalName : principal,
                permission.getTarget(),
                target != null ? nameOf(target) : permission.getTarget(),
                permission.getType());
    }

    private static String nameOf(IPermissionTarget target) {
        final String name = target.getName();
        return name != null ? name : target.getKey();
    }

    private static <T> T found(@Nullable T value) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return value;
    }
}
