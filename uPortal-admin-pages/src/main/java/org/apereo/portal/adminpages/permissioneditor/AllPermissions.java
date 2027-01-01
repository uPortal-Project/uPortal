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

import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.springframework.stereotype.Component;

/**
 * The permission to do everything. Whoever has it has every other permission too, without an
 * assignment for it.
 */
@Component
public class AllPermissions {

    private static final String OWNER = IPermission.PORTAL_SYSTEM;
    private static final String ACTIVITY = IPermission.ALL_PERMISSIONS_ACTIVITY;

    private final IPermissionStore permissionStore;
    private final IAuthorizationService authorizationService;
    private final IGroupListHelper groupListHelper;

    AllPermissions(
            IPermissionStore permissionStore,
            IAuthorizationService authorizationService,
            IGroupListHelper groupListHelper) {
        this.permissionStore = permissionStore;
        this.authorizationService = authorizationService;
        this.groupListHelper = groupListHelper;
    }

    public static boolean isActivity(String owner, String activity) {
        return OWNER.equals(owner) && ACTIVITY.equals(activity);
    }

    /** The names of the people and groups whose assignment gives this principal everything. */
    public List<String> getSources(IAuthorizationPrincipal principal) {
        return findGrants(principal, Map.of()).stream()
                .map(this::nameOf)
                .collect(Collectors.toList());
    }

    /**
     * Whether the principal has the permission now and not after these changes.
     *
     * @param changes what each principal string is granted or denied then. A type that is neither
     *     leaves the principal with what it inherits
     */
    public boolean isLostWith(
            IAuthorizationPrincipal principal, Map<String, Assignment.Type> changes) {
        return !findGrants(principal, Map.of()).isEmpty()
                && findGrants(principal, changes).isEmpty();
    }

    /**
     * The principal strings among the changes that are granted the permission now and not after, or
     * that inherit it now and lose it.
     */
    List<String> getLosers(Map<String, Assignment.Type> changes) {
        final Map<String, String> types = getTypes();
        if (!types.containsValue(IPermission.PERMISSION_TYPE_GRANT)) {
            return List.of();
        }
        return changes.keySet().stream()
                .filter(key -> changes.get(key) != Assignment.Type.GRANT)
                .filter(
                        key ->
                                IPermission.PERMISSION_TYPE_GRANT.equals(types.get(key))
                                        || isLostWith(key, changes))
                .collect(Collectors.toList());
    }

    private boolean isLostWith(String principal, Map<String, Assignment.Type> changes) {
        final JsonEntityBean entity = groupListHelper.getEntityForPrincipal(principal);
        return entity != null && isLostWith(groupListHelper.getPrincipalForEntity(entity), changes);
    }

    /** As the permission policy does, a deny ends the way up through the groups. */
    private Set<String> findGrants(
            IAuthorizationPrincipal principal, Map<String, Assignment.Type> changes) {
        final Map<String, String> types = getTypes();
        changes.forEach(
                (key, type) -> {
                    if (PermissionEditorController.isOwn(type)) {
                        types.put(key, type.toString());
                    } else {
                        types.remove(key);
                    }
                });
        final Set<String> grants = new TreeSet<>();
        if (types.containsValue(IPermission.PERMISSION_TYPE_GRANT)) {
            findGrants(principal, types, new HashSet<>(), grants);
        }
        return grants;
    }

    /** What each principal is granted or denied now. */
    private Map<String, String> getTypes() {
        final Map<String, String> types = new HashMap<>();
        final Date now = new Date();
        for (final IPermission permission :
                permissionStore.select(OWNER, null, ACTIVITY, IPermission.ALL_TARGET, null)) {
            final boolean active =
                    (permission.getEffective() == null || !permission.getEffective().after(now))
                            && (permission.getExpires() == null
                                    || permission.getExpires().after(now));
            if (active) {
                types.merge(
                        permission.getPrincipal(),
                        permission.getType(),
                        (one, other) -> one.equals(other) ? one : IPermission.PERMISSION_TYPE_DENY);
            }
        }
        return types;
    }

    private void findGrants(
            IAuthorizationPrincipal principal,
            Map<String, String> types,
            Set<String> seen,
            Set<String> grants) {
        final String key = principal.getPrincipalString();
        if (!seen.add(key)) {
            return;
        }
        final String type = types.get(key);
        if (IPermission.PERMISSION_TYPE_GRANT.equals(type)) {
            grants.add(key);
        } else if (type == null) {
            final IGroupMember member = authorizationService.getGroupMember(principal);
            for (final IEntityGroup group : member.getParentGroups()) {
                findGrants(authorizationService.newPrincipal(group), types, seen, grants);
            }
        }
    }

    String nameOf(String principal) {
        final JsonEntityBean entity = groupListHelper.getEntityForPrincipal(principal);
        return entity != null && entity.getName() != null ? entity.getName() : principal;
    }
}
