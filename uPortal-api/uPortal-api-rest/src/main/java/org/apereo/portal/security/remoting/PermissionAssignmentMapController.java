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
package org.apereo.portal.security.remoting;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.apereo.portal.permission.assignment.PermissionAssignmentTree;
import org.apereo.portal.portlets.permissionsadmin.Assignment;
import org.apereo.portal.portlets.permissionsadmin.IPermissionAdministrationHelper;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/** */
@Controller
public class PermissionAssignmentMapController extends AbstractPermissionsController {

    private PermissionAssignmentTree assignmentTree;

    @Autowired
    public void setAssignmentTree(PermissionAssignmentTree assignmentTree) {
        this.assignmentTree = assignmentTree;
    }

    private IPermissionAdministrationHelper permissionAdministrationHelper;

    @Autowired(required = true)
    public void setPermissionAdministrationHelper(
            IPermissionAdministrationHelper permissionAdministrationHelper) {
        this.permissionAdministrationHelper = permissionAdministrationHelper;
    }

    private IPersonManager personManager;

    @Override
    @Autowired(required = true)
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    /** Changes a permission assignment. POST only, because it changes data. */
    @RequestMapping(value = "/updatePermission", method = RequestMethod.POST)
    public ModelAndView updatePermission(
            @RequestParam("principal") String principal,
            @RequestParam("assignment") String assignment,
            @RequestParam("principals[]") String[] principals,
            @RequestParam("owner") String owner,
            @RequestParam("activity") String activity,
            @RequestParam("target") String target,
            HttpServletRequest request,
            HttpServletResponse response)
            throws Exception {

        // ensure the current user is authorized to update and view permissions
        final IPerson currentUser = personManager.getPerson((HttpServletRequest) request);
        if (!permissionAdministrationHelper.canEditPermission(currentUser, target)
                || !permissionAdministrationHelper.canViewPermission(currentUser, target)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }

        assignmentTree.assign(principal, owner, activity, target, toType(assignment));

        return getOwners(principals, owner, activity, target, request, response);
    }

    /**
     * Deletes a specific permission
     *
     * @param principal
     * @param assignment
     * @param owner
     * @param activity
     * @param target
     * @param request
     * @param response
     * @throws Exception
     */
    @RequestMapping(value = "/deletePermission", method = RequestMethod.POST)
    public void deletePermission(
            @RequestParam("principal") String principal,
            @RequestParam("owner") String owner,
            @RequestParam("activity") String activity,
            @RequestParam("target") String target,
            HttpServletRequest request,
            HttpServletResponse response)
            throws Exception {

        // ensure the current user is authorized to update and view permissions
        final IPerson currentUser = personManager.getPerson((HttpServletRequest) request);

        if (!permissionAdministrationHelper.canEditPermission(currentUser, target)
                || !permissionAdministrationHelper.canViewPermission(currentUser, target)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        // Without an assignment of its own, the principal has what it inherits
        assignmentTree.assign(principal, owner, activity, target, Assignment.Type.INHERIT_DENY);

        response.setStatus(HttpServletResponse.SC_OK);
        return;
    }

    @RequestMapping(value = "/permissionAssignmentMap", method = RequestMethod.GET)
    public ModelAndView getOwners(
            @RequestParam("principals[]") String[] principals,
            @RequestParam("owner") String owner,
            @RequestParam("activity") String activity,
            @RequestParam("target") String target,
            HttpServletRequest request,
            HttpServletResponse response)
            throws Exception {

        // ensure the current user is authorized to view permissions
        final IPerson currentUser = personManager.getPerson((HttpServletRequest) request);
        if (!permissionAdministrationHelper.canViewPermission(currentUser, target)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }

        List<Assignment> assignments =
                assignmentTree.getAssignments(Arrays.asList(principals), owner, activity, target);

        Map<String, Object> model =
                Collections.<String, Object>singletonMap("assignments", assignments);
        return new ModelAndView("jsonView", model);
    }

    /** Every value but GRANT and DENY, such as INHERIT, takes the assignment away. */
    private static Assignment.Type toType(String assignment) {
        final String type = assignment.toUpperCase();
        return type.equals(Assignment.Type.GRANT.toString())
                ? Assignment.Type.GRANT
                : type.equals(Assignment.Type.DENY.toString())
                        ? Assignment.Type.DENY
                        : Assignment.Type.INHERIT_DENY;
    }
}
