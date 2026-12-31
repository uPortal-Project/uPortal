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
package org.apereo.portal.rest.permissions;

import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.assignment.PermissionAssignments;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.rest.utils.JsonAnswer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

/** PermissionsRESTController provides a REST endpoing for permission owners and activities. */
@Controller
public class PermissionsRESTController {

    private IPermissionOwnerDao permissionOwnerDao;

    @Autowired
    public void setPermissionOwnerDao(IPermissionOwnerDao permissionOwnerDao) {
        this.permissionOwnerDao = permissionOwnerDao;
    }

    private IPermissionTargetProviderRegistry targetProviderRegistry;

    @Autowired
    public void setPermissionTargetProviderRegistry(IPermissionTargetProviderRegistry registry) {
        this.targetProviderRegistry = registry;
    }

    private IGroupListHelper groupListHelper;

    @Autowired
    public void setGroupListHelper(IGroupListHelper groupListHelper) {
        this.groupListHelper = groupListHelper;
    }

    private PermissionAssignments permissionAssignments;

    @Autowired
    public void setPermissionAssignments(PermissionAssignments permissionAssignments) {
        this.permissionAssignments = permissionAssignments;
    }

    /** Provide a JSON view of all known permission owners registered with uPortal. */
    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/permissions/owners.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getOwners() {

        // get a list of all currently defined permission owners
        List<IPermissionOwner> owners = permissionOwnerDao.getAllPermissionOwners();

        return JsonAnswer.of("owners", owners);
    }

    /**
     * Provide a detailed view of the specified IPermissionOwner. This view should contain a list of
     * the owner's defined activities.
     */
    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/permissions/owners/{owner}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getOwners(
            @PathVariable("owner") String ownerParam, HttpServletResponse response) {

        IPermissionOwner owner;

        if (StringUtils.isNumeric(ownerParam)) {
            long id = Long.valueOf(ownerParam);
            owner = permissionOwnerDao.getPermissionOwner(id);
        } else {
            owner = permissionOwnerDao.getPermissionOwner(ownerParam);
        }

        // if the IPermissionOwner was found, add it to the JSON model
        if (owner != null) {
            return JsonAnswer.of("owner", owner);
        }

        // otherwise return a 404 not found error code
        else {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
    }

    /**
     * Provide a list of all registered IPermissionActivities. If an optional search string is
     * provided, the returned list will be restricted to activities matching the query.
     */
    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/permissions/activities.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getActivities(
            @RequestParam(value = "q", required = false) String query) {

        if (StringUtils.isNotBlank(query)) {
            query = query.toLowerCase(Locale.ROOT);
        }

        List<IPermissionActivity> activities = new ArrayList<>();
        Collection<IPermissionOwner> owners = permissionOwnerDao.getAllPermissionOwners();

        for (IPermissionOwner owner : owners) {
            for (IPermissionActivity activity : owner.getActivities()) {
                if (StringUtils.isBlank(query)
                        || activity.getName().toLowerCase(Locale.ROOT).contains(query)) {
                    activities.add(activity);
                }
            }
        }
        Collections.sort(activities);

        return JsonAnswer.of("activities", activities);
    }

    /**
     * Return a list of targets defined for a particular IPermissionActivity matching the specified
     * search query.
     */
    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/permissions/{activity}/targets.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getTargets(
            @PathVariable("activity") Long activityId, @RequestParam("q") String query) {

        IPermissionActivity activity = permissionOwnerDao.getPermissionActivity(activityId);
        Collection<IPermissionTarget> targets = Collections.emptyList();
        if (activity != null) {
            IPermissionTargetProvider provider =
                    targetProviderRegistry.getTargetProvider(activity.getTargetProviderKey());

            SortedSet<IPermissionTarget> matchingTargets = new TreeSet<>();
            // add matching results for this identifier provider to the set
            targets = provider.searchTargets(query);
            for (IPermissionTarget target : targets) {
                if ((StringUtils.isNotBlank(target.getName())
                                && target.getName().toLowerCase(Locale.ROOT).contains(query))
                        || target.getKey().toLowerCase(Locale.ROOT).contains(query)) {
                    matchingTargets.addAll(targets);
                }
            }
        }
        return JsonAnswer.of("targets", targets);
    }

    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/assignments/principal/{principal}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getAssignmentsForPrincipal(
            @PathVariable("principal") String principal,
            @RequestParam(value = "includeInherited", required = false) boolean includeInherited,
            HttpServletResponse response) {

        JsonEntityBean entity = groupListHelper.getEntityForPrincipal(principal);
        if (entity == null) {
            return notFound(response);
        }
        List<JsonPermission> permissions =
                permissionAssignments.getAssignmentsForEntity(entity, includeInherited);

        return JsonAnswer.of("assignments", permissions);
    }

    /**
     * Provides the collection of permission assignments that apply to the specified user,
     * optionally including inherited assignments.
     *
     * @since 5.5
     */
    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(
            value = "/v5-5/permissions/assignments/users/{username}",
            method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getAssignmentsForUser(
            @PathVariable("username") String username,
            @RequestParam(value = "includeInherited", required = false, defaultValue = "false")
                    boolean includeInherited,
            HttpServletResponse response) {

        final JsonEntityBean entity =
                groupListHelper.getEntity(EntityEnum.PERSON.toString(), username, false);
        if (entity == null) {
            return notFound(response);
        }
        final List<JsonPermission> permissions =
                permissionAssignments.getAssignmentsForEntity(entity, includeInherited);

        return JsonAnswer.of("assignments", permissions);
    }

    @PreAuthorize(
            "(#entityType == 'person' and #id == authentication.name) or hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/assignments/{entityType}/{id}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getAssignmentsForEntity(
            @PathVariable("entityType") String entityType,
            @PathVariable("id") String id,
            @RequestParam(value = "includeInherited", required = false) boolean includeInherited,
            HttpServletResponse response) {

        JsonEntityBean entity = groupListHelper.getEntity(entityType, id, false);
        if (entity == null) {
            return notFound(response);
        }
        List<JsonPermission> permissions =
                permissionAssignments.getAssignmentsForEntity(entity, includeInherited);

        return JsonAnswer.of("assignments", permissions);
    }

    @PreAuthorize(
            "hasPermission('ALL', 'java.lang.String', new org.apereo.portal.spring.security.evaluator.AuthorizableActivity('UP_PERMISSIONS', 'VIEW_PERMISSIONS'))")
    @RequestMapping(value = "/assignments/target/{target}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getAssignmentsOnTarget(
            @PathVariable("target") String target,
            @RequestParam(value = "includeInherited", required = false) boolean includeInherited,
            HttpServletResponse response) {

        if (groupListHelper.getEntityForPrincipal(target) == null) {
            return notFound(response);
        }
        List<JsonPermission> permissions =
                permissionAssignments.getAssignmentsOnTarget(target, includeInherited);

        return JsonAnswer.of("assignments", permissions);
    }

    private static ResponseEntity<Map<String, ?>> notFound(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        return null;
    }
}
