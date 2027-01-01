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
package org.apereo.portal.permission.assignment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.groups.CompositeEntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.rest.permissions.JsonPermission;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.utils.ReadAhead;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Lists the permissions that a person or group has, and those that others have on it. */
@Service
public class PermissionAssignments {

    private final Logger log = LoggerFactory.getLogger(getClass());

    private final IPermissionOwnerDao permissionOwnerDao;
    private final IPermissionTargetProviderRegistry targetProviderRegistry;
    private final IPermissionStore permissionStore;
    private final IGroupListHelper groupListHelper;
    private final IAuthorizationService authorizationService;

    @Autowired
    public PermissionAssignments(
            IPermissionOwnerDao permissionOwnerDao,
            IPermissionTargetProviderRegistry targetProviderRegistry,
            IPermissionStore permissionStore,
            IGroupListHelper groupListHelper,
            IAuthorizationService authorizationService) {
        this.permissionOwnerDao = permissionOwnerDao;
        this.targetProviderRegistry = targetProviderRegistry;
        this.permissionStore = permissionStore;
        this.groupListHelper = groupListHelper;
        this.authorizationService = authorizationService;
    }

    /**
     * The permissions that people and groups have on a target.
     *
     * @param target the principal string of a person or group, such as {@code 3.local.0}
     * @param includeInherited whether to add the ones on a group that the target belongs to
     */
    public List<JsonPermission> getAssignmentsOnTarget(String target, boolean includeInherited) {
        Set<UniquePermission> directAssignments = new HashSet<>();

        JsonEntityBean entity = groupListHelper.getEntityForPrincipal(target);
        Set<UniquePermission> inheritedAssignments = new HashSet<>();
        List<JsonPermission> permissions = new ArrayList<>();
        if (entity != null) {
            IAuthorizationPrincipal p = getPrincipal(entity);

            // A permission is stored with the key of its target, not with the principal string
            for (IPermission permission :
                    permissionStore.select(null, null, null, p.getKey(), null)) {
                directAssignments.add(
                        new UniquePermission(
                                permission.getOwner(),
                                permission.getActivity(),
                                permission.getPrincipal(),
                                false));
            }

            if (includeInherited) {
                IGroupMember member = GroupService.getGroupMember(p.getKey(), p.getType());
                for (IEntityGroup parent : member.getAncestorGroups()) {
                    IAuthorizationPrincipal parentPrincipal =
                            this.authorizationService.newPrincipal(parent);
                    IPermission[] parentPermissions =
                            permissionStore.select(
                                    null, null, null, parentPrincipal.getKey(), null);
                    for (IPermission permission : parentPermissions) {
                        inheritedAssignments.add(
                                new UniquePermission(
                                        permission.getOwner(),
                                        permission.getActivity(),
                                        permission.getPrincipal(),
                                        true));
                    }
                }
            }

            final List<UniquePermission> assignments = new ArrayList<>(directAssignments);
            assignments.addAll(inheritedAssignments);
            int withoutHolder = 0;
            // Each check and each name reads the holder and its groups
            try (ReadAhead ahead = ReadAhead.of(getHolderKeys(assignments))) {
                for (UniquePermission permission : assignments) {
                    JsonEntityBean holder =
                            groupListHelper.getEntityForPrincipal(permission.getIdentifier());
                    if (holder == null) {
                        // A group that was deleted leaves its permissions behind
                        withoutHolder++;
                    } else if (getPrincipal(holder)
                            .hasPermission(
                                    permission.getOwner(), permission.getActivity(), p.getKey())) {
                        permissions.add(getPermissionOnTarget(permission, entity));
                    }
                }
            }
            if (withoutHolder > 0) {
                log.warn(
                        "Skipped {} permissions of people or groups that don't exist any more",
                        withoutHolder);
            }
            Collections.sort(permissions);
        }
        return permissions;
    }

    /**
     * The permissions that the person or group has.
     *
     * @param includeInherited whether to add the ones that it has through a group it belongs to
     */
    public List<JsonPermission> getAssignmentsForEntity(
            JsonEntityBean entity, boolean includeInherited) {

        Set<UniquePermission> directAssignments = new HashSet<>();

        IAuthorizationPrincipal p = getPrincipal(entity);

        // first get the permissions explicitly set for this principal
        IPermission[] directPermissions =
                permissionStore.select(null, p.getPrincipalString(), null, null, null);
        for (IPermission permission : directPermissions) {
            directAssignments.add(
                    new UniquePermission(
                            permission.getOwner(),
                            permission.getActivity(),
                            permission.getTarget(),
                            false));
        }

        Set<UniquePermission> inheritedAssignments = new HashSet<>();
        if (includeInherited) {
            IGroupMember member = GroupService.getGroupMember(p.getKey(), p.getType());
            for (IEntityGroup parent : member.getAncestorGroups()) {
                IAuthorizationPrincipal parentPrincipal =
                        this.authorizationService.newPrincipal(parent);
                IPermission[] parentPermissions =
                        permissionStore.select(
                                null, parentPrincipal.getPrincipalString(), null, null, null);
                for (IPermission permission : parentPermissions) {
                    inheritedAssignments.add(
                            new UniquePermission(
                                    permission.getOwner(),
                                    permission.getActivity(),
                                    permission.getTarget(),
                                    true));
                }
            }
        }

        List<JsonPermission> result = new ArrayList<>();

        final List<UniquePermission> assignments = new ArrayList<>(directAssignments);
        assignments.addAll(inheritedAssignments);
        // Each check and each name reads the target and its groups
        try (ReadAhead ahead = ReadAhead.of(getTargetKeys(assignments))) {
            for (UniquePermission permission : assignments) {
                if (p.hasPermission(
                        permission.getOwner(),
                        permission.getActivity(),
                        permission.getIdentifier())) {
                    result.add(getPermissionForPrincipal(permission, entity));
                }
            }
        }
        Collections.sort(result);

        return result;
    }

    /** The keys of the targets in their group service, such as 14 for local.14 or PORTLET_ID.14. */
    private static List<String> getTargetKeys(List<UniquePermission> assignments) {
        final Set<String> keys = new LinkedHashSet<>();
        for (UniquePermission permission : assignments) {
            final String target = permission.getIdentifier();
            if (target != null) {
                keys.add(new CompositeEntityIdentifier(target, IEntityGroup.class).getLocalKey());
            }
        }
        return new ArrayList<>(keys);
    }

    /**
     * The keys of the holders, such as {@code sam} for {@code 2.sam}. For a group it is the key in
     * its group service, and a person's key can have a dot too, so this gives both.
     */
    private static List<String> getHolderKeys(List<UniquePermission> assignments) {
        final Set<String> keys = new LinkedHashSet<>();
        for (UniquePermission permission : assignments) {
            final String key = StringUtils.substringAfter(permission.getIdentifier(), ".");
            keys.add(key);
            keys.add(new CompositeEntityIdentifier(key, IEntityGroup.class).getLocalKey());
        }
        return new ArrayList<>(keys);
    }

    /** The class of a group's entity type is the class of its members, such as {@code IPerson}. */
    private IAuthorizationPrincipal getPrincipal(JsonEntityBean entity) {
        final EntityEnum type = entity.getEntityType();
        return authorizationService.newPrincipal(
                entity.getId(), type.isGroup() ? IEntityGroup.class : type.getClazz());
    }

    private JsonPermission getPermissionForPrincipal(
            UniquePermission permission, JsonEntityBean entity) {

        JsonPermission perm = new JsonPermission();
        perm.setOwnerKey(permission.getOwner());
        perm.setActivityKey(permission.getActivity());
        perm.setTargetKey(permission.getIdentifier());
        perm.setPrincipalKey(entity.getId());
        perm.setPrincipalName(entity.getName());
        perm.setInherited(permission.isInherited());

        try {

            IPermissionOwner owner = permissionOwnerDao.getPermissionOwner(permission.getOwner());
            if (owner != null) {
                perm.setOwnerName(owner.getName());
            }

            IPermissionActivity activity =
                    permissionOwnerDao.getPermissionActivity(
                            permission.getOwner(), permission.getActivity());
            if (activity != null) {
                perm.setActivityName(activity.getName());

                IPermissionTargetProvider targetProvider =
                        targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey());
                if (targetProvider != null) {
                    IPermissionTarget target = targetProvider.getTarget(permission.getIdentifier());
                    if (target != null) {
                        perm.setTargetName(target.getName());
                    }
                }
            }

        } catch (RuntimeException e) {
            log.warn("Exception while adding permission", e);
        }
        return perm;
    }

    private JsonPermission getPermissionOnTarget(
            UniquePermission permission, JsonEntityBean entity) {

        JsonPermission perm = new JsonPermission();
        perm.setOwnerKey(permission.getOwner());
        perm.setActivityKey(permission.getActivity());
        perm.setTargetKey(entity.getId());
        perm.setTargetName(entity.getName());
        perm.setInherited(permission.isInherited());

        try {

            IPermissionOwner owner = permissionOwnerDao.getPermissionOwner(permission.getOwner());
            if (owner != null) {
                perm.setOwnerName(owner.getName());
            } else {
                perm.setOwnerName(permission.getOwner());
            }

            IPermissionActivity activity =
                    permissionOwnerDao.getPermissionActivity(
                            permission.getOwner(), permission.getActivity());
            if (activity != null) {
                perm.setActivityName(activity.getName());
            } else {
                perm.setActivityName(permission.getActivity());
            }

            JsonEntityBean principal =
                    groupListHelper.getEntityForPrincipal(permission.getIdentifier());
            if (principal != null) {
                perm.setPrincipalKey(principal.getId());
                perm.setPrincipalName(principal.getName());
            }

        } catch (RuntimeException e) {
            log.warn("Exception while adding permission", e);
        }
        return perm;
    }

    private static final class UniquePermission {

        private final String owner;
        private final String activity;
        private final String identifier;
        private final boolean inherited;

        public UniquePermission(
                String owner, String activity, String identifier, boolean inherited) {
            this.owner = owner;
            this.activity = activity;
            this.identifier = identifier;
            this.inherited = inherited;
        }

        public String getOwner() {
            return owner;
        }

        public String getActivity() {
            return activity;
        }

        public String getIdentifier() {
            return identifier;
        }

        public boolean isInherited() {
            return inherited;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + ((this.activity == null) ? 0 : this.activity.hashCode());
            result = prime * result + ((this.identifier == null) ? 0 : this.identifier.hashCode());
            result = prime * result + (this.inherited ? 1231 : 1237);
            result = prime * result + ((this.owner == null) ? 0 : this.owner.hashCode());
            return result;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (obj == null) return false;
            if (getClass() != obj.getClass()) return false;
            UniquePermission other = (UniquePermission) obj;
            if (this.activity == null) {
                if (other.activity != null) return false;
            } else if (!this.activity.equals(other.activity)) return false;
            if (this.identifier == null) {
                if (other.identifier != null) return false;
            } else if (!this.identifier.equals(other.identifier)) return false;
            if (this.inherited != other.inherited) return false;
            if (this.owner == null) {
                if (other.owner != null) return false;
            } else if (!this.owner.equals(other.owner)) return false;
            return true;
        }
    }
}
