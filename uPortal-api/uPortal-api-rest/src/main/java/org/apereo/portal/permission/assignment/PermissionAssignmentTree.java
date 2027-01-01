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
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.provider.PermissionImpl;
import org.apereo.portal.services.GroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Who has one permission, for one target. The people and groups are in a tree with the groups that
 * contain them, because an assignment to a group is inherited by its members. The callers check
 * whether the user may see or change permissions.
 */
@Service
public class PermissionAssignmentTree {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final IGroupListHelper groupListHelper;
    private final IPermissionStore permissionStore;
    private final IAuthorizationService authorizationService;

    public PermissionAssignmentTree(
            IGroupListHelper groupListHelper,
            IPermissionStore permissionStore,
            IAuthorizationService authorizationService) {
        this.groupListHelper = groupListHelper;
        this.permissionStore = permissionStore;
        this.authorizationService = authorizationService;
    }

    /**
     * The roots of the tree that holds these principals, in the order of the page. An unknown
     * principal is left out. A group is below each group that it is in, but only the first place on
     * the page has its members. The other ones say {@link Assignment#isMembersAbove()}.
     */
    public List<Assignment> getAssignments(
            Collection<String> principals, String owner, String activity, String target) {
        final List<Assignment> assignments = new ArrayList<>();
        final Map<String, Assignment> placed = new HashMap<>();
        for (final String principal : principals) {
            final JsonEntityBean bean = groupListHelper.getEntityForPrincipal(principal);
            if (bean == null) {
                logUnknown();
                continue;
            }
            final Assignment.Type type =
                    getAssignmentType(
                            groupListHelper.getPrincipalForEntity(bean), owner, activity, target);
            placeInHierarchy(
                    new Assignment(principal, bean, type),
                    assignments,
                    placed,
                    owner,
                    activity,
                    target);
        }
        final Set<Assignment> listed = new HashSet<>();
        return assignments.stream()
                .sorted()
                .map(root -> listMembersOnce(root, listed))
                .collect(Collectors.toList());
    }

    /**
     * Copies the tree in the order of the page. In the original a group is the same object at each
     * place.
     */
    private Assignment listMembersOnce(Assignment original, Set<Assignment> listed) {
        final Assignment result =
                new Assignment(
                        original.getPrincipalId(), original.getPrincipal(), original.getType());
        final Set<Assignment> members = original.getChildren();
        if (listed.add(original)) {
            for (Assignment member : members) {
                result.addChild(listMembersOnce(member, listed));
            }
        } else {
            result.setMembersAbove(!members.isEmpty());
        }
        return result;
    }

    /**
     * Replaces what the principal has been granted or denied itself.
     *
     * @param type {@code GRANT} or {@code DENY}. Any other type leaves the principal with what it
     *     inherits
     * @return false when there is no such principal
     */
    public boolean assign(
            String principal, String owner, String activity, String target, Assignment.Type type) {
        final JsonEntityBean bean = groupListHelper.getEntityForPrincipal(principal);
        if (bean == null) {
            logUnknown();
            return false;
        }
        final String principalString =
                groupListHelper.getPrincipalForEntity(bean).getPrincipalString();
        authorizationService.removePermissions(
                permissionStore.select(owner, principalString, activity, target, null));
        if (type == Assignment.Type.GRANT || type == Assignment.Type.DENY) {
            final IPermission permission = new PermissionImpl(owner);
            permission.setActivity(activity);
            permission.setPrincipal(bean.getPrincipalString());
            permission.setTarget(target);
            permission.setType(type.toString());
            authorizationService.addPermissions(new IPermission[] {permission});
        }
        return true;
    }

    private void logUnknown() {
        // The principal comes from the request, so it stays out of the log (CRLF injection)
        logger.warn("No person or group for a requested principal, so it is left out");
    }

    /**
     * @param placed the people and groups in the tree, by {@link #keyOf}
     */
    private void placeInHierarchy(
            Assignment a,
            List<Assignment> hierarchy,
            Map<String, Assignment> placed,
            String owner,
            String activity,
            String target) {

        // Assertions.
        if (a == null) {
            String msg = "Argument 'a' [Assignment] cannot be null";
            throw new IllegalArgumentException(msg);
        }
        if (hierarchy == null) {
            String msg = "Argument 'hierarchy' cannot be null";
            throw new IllegalArgumentException(msg);
        }

        // Don't add another node if the specified Assignment
        // is already in the hierarchy somewhere...
        if (placed.containsKey(keyOf(a.getPrincipal()))) {
            return;
        }

        // To proceed, we need to know about the containing
        // groups (if any) for this principal...
        IGroupMember member = null;
        EntityEnum entityEnum = a.getPrincipal().getEntityType();
        if (entityEnum.isGroup()) {
            member = GroupService.findGroup(a.getPrincipal().getId());
        } else {
            member = GroupService.getGroupMember(a.getPrincipal().getId(), entityEnum.getClazz());
        }

        Iterator<?> it = GroupService.getCompositeGroupService().findParentGroups(member);
        if (it.hasNext()) {
            // This member must be nested within its parent(s)...
            while (it.hasNext()) {
                IEntityGroup group = (IEntityGroup) it.next();

                EntityEnum beanType = EntityEnum.getEntityEnum(group.getLeafType(), true);

                JsonEntityBean bean = new JsonEntityBean(group, beanType);
                Assignment parent = placed.get(keyOf(bean));
                if (parent != null) {
                    // We found one...
                    parent.addChild(a);
                } else {
                    // We weren't able to integrate this node into the existing
                    // hierarchy;  we have to dig deeper, until we either (1)
                    // find a match, or (2) reach a root;  type is INHERIT,
                    // unless (by chance) there's something specified in an
                    // entry on grantOrDenyMap.
                    IAuthorizationPrincipal principal = authorizationService.newPrincipal(group);
                    Assignment.Type assignmentType =
                            getAssignmentType(principal, owner, activity, target);
                    parent = new Assignment(principal.getPrincipalString(), bean, assignmentType);
                    parent.addChild(a);
                    placeInHierarchy(parent, hierarchy, placed, owner, activity, target);
                }
            }
        } else {
            // This member is a root...
            hierarchy.add(a);
        }
        placed.put(keyOf(a.getPrincipal()), a);
    }

    private static String keyOf(JsonEntityBean principal) {
        return principal.getEntityTypeAsString() + "." + principal.getId();
    }

    private Assignment.Type getAssignmentType(
            IAuthorizationPrincipal principal, String owner, String activity, String target) {
        IPermission[] directPermissions =
                permissionStore.select(
                        owner, principal.getPrincipalString(), activity, target, null);
        Assignment.Type type;
        if (directPermissions.length > 0) {
            type =
                    directPermissions[0].getType().equals(IPermission.PERMISSION_TYPE_GRANT)
                            ? Assignment.Type.GRANT
                            : Assignment.Type.DENY;
        } else if (principal.hasPermission(owner, activity, target)) {
            type = Assignment.Type.INHERIT_GRANT;
        } else {
            type = Assignment.Type.INHERIT_DENY;
        }
        return type;
    }
}
