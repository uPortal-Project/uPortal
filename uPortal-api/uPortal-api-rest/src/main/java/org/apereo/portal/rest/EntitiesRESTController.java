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
package org.apereo.portal.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.rest.utils.JsonAnswer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

/** EntitiesRESTController */
@Controller
public class EntitiesRESTController {

    private IGroupListHelper groupListHelper;
    private PermissionEvaluator permissionEvaluator;

    /**
     * For injection of the group list helper.
     *
     * @param groupListHelper IGroupListHelper instance
     */
    @Autowired
    public void setGroupListHelper(IGroupListHelper groupListHelper) {
        this.groupListHelper = groupListHelper;
    }

    @Autowired
    public void setPermissionEvaluator(PermissionEvaluator permissionEvaluator) {
        this.permissionEvaluator = permissionEvaluator;
    }

    /**
     * @param request
     * @param response
     * @param entityType
     * @param entityId
     * @return
     */
    @RequestMapping(value = "/entities/{entityType}/{entityId}.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> findEntity(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable("entityType") String entityType,
            @PathVariable("entityId") String entityId) {

        final JsonEntityBean result = groupListHelper.getEntity(entityType, entityId, true);
        // An unknown entity is refused too
        if (!mayView(result)) {
            throw new AccessDeniedException("The user may not view this entity");
        }
        return JsonAnswer.of("jsonEntityBean", result);
    }

    /**
     * @param request
     * @param response
     * @param query
     * @param entityTypes
     * @return
     */
    @RequestMapping(value = "/entities.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> doSearch(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestParam("q") String query,
            @RequestParam("entityType[]") List<String> entityTypes) {

        // initialize a set of entity beans
        Set<JsonEntityBean> results = new HashSet<JsonEntityBean>();

        // search each entity type for matching entities
        for (String entityType : entityTypes) {
            Set<JsonEntityBean> entities = groupListHelper.search(entityType, query);
            results.addAll(entities);
        }

        results.removeIf(entity -> !mayView(entity));
        return JsonAnswer.of("jsonEntityBeanList", results);
    }

    private boolean mayView(JsonEntityBean entity) {
        return permissionEvaluator.hasPermission(
                SecurityContextHolder.getContext().getAuthentication(), entity, "VIEW");
    }
}
