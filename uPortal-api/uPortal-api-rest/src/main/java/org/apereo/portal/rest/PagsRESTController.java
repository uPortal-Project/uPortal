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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupDefinitionImpl;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.RuntimeAuthorizationException;
import org.apereo.portal.services.GroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * REST Controller that leverages PagsAdministrationHelper and related form classes to provide a
 * RESTful API for AJAX management of PAGS.
 */
@Controller
public class PagsRESTController {
    /*
     Tried to use ResponseEntities but the ran into conflicts when using <mvc:annotation-driven/>
    */

    private static final String SERVER_ERROR =
            "The server could not complete the request. Its log has the cause.";

    @Autowired private PagsService pagsService;

    @Autowired private IPersonManager personManager;

    @Autowired private ObjectMapper objectMapper;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @RequestMapping(
            value = "/v4-3/pags/{pagsGroupName}.json",
            produces = {MediaType.APPLICATION_JSON_VALUE},
            method = RequestMethod.GET)
    public @ResponseBody String findPagsGroup(
            HttpServletRequest request,
            HttpServletResponse res,
            @PathVariable("pagsGroupName") String pagsGroupName) {

        res.setContentType(MediaType.APPLICATION_JSON_VALUE);

        /*
         * This step is necessary;  the incoming URLs will sometimes have '+'
         * characters for spaces, and the @PathVariable magic doesn't convert them.
         */
        String decodedPagsGroupName;
        try {
            decodedPagsGroupName = URLDecoder.decode(pagsGroupName, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return serverError(res, SERVER_ERROR, e);
        }

        IPerson person = personManager.getPerson(request);
        IPersonAttributesGroupDefinition pagsGroup =
                this.pagsService.getPagsDefinitionByName(person, decodedPagsGroupName);
        return respondPagsGroupJson(res, pagsGroup, person, HttpServletResponse.SC_FOUND);
    }

    // Parent group name is expected to be case sensitive.
    @RequestMapping(
            value = "/v4-3/pags/{parentGroupName}.json",
            produces = MediaType.APPLICATION_JSON_VALUE,
            method = RequestMethod.POST)
    public @ResponseBody String createPagsGroup(
            HttpServletRequest request,
            HttpServletResponse res,
            @PathVariable("parentGroupName") String parentGroupName,
            @RequestBody String json) {

        res.setContentType(MediaType.APPLICATION_JSON_VALUE);

        /*
         * This step is necessary;  the incoming URLs will sometimes have '+'
         * characters for spaces, and the @PathVariable magic doesn't convert them.
         */
        String decodedParentGroupName;
        try {
            decodedParentGroupName = URLDecoder.decode(parentGroupName, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return error("The group name could not be read");
        }

        IPersonAttributesGroupDefinition inpt;
        try {
            inpt = objectMapper.readValue(json, PersonAttributesGroupDefinitionImpl.class);
        } catch (Exception e) {
            return unreadableJson(res, e);
        }

        // Obtain a real reference to the parent group
        EntityIdentifier[] eids =
                GroupService.searchForGroups(
                        decodedParentGroupName,
                        IGroupConstants.SearchMethod.DISCRETE,
                        IPerson.class);
        if (eids.length == 0) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return error("Parent group does not exist: " + decodedParentGroupName);
        }
        IEntityGroup parentGroup =
                (IEntityGroup) GroupService.getGroupMember(eids[0]); // Names must be unique

        IPerson person = personManager.getPerson(request);
        IPersonAttributesGroupDefinition result;
        try {
            // A little weird that we need to do both;
            // need some PAGS DAO/Service refactoring
            result =
                    pagsService.createPagsDefinition(
                            person, parentGroup, inpt.getName(), inpt.getDescription());
            // NOTE:  We are also obligated to establish the backlink
            // testGroupDef --> groupDef;  arguably this backlink serves
            // little purpose and could be removed.
            for (IPersonAttributesGroupTestGroupDefinition testGroupDef : inpt.getTestGroups()) {
                // NOTE:  The deserializer handles testDef --> testGroupDef
                testGroupDef.setGroup(result);
            }
            result.setTestGroups(inpt.getTestGroups());
            result.setMembers(inpt.getMembers());
            pagsService.updatePagsDefinition(person, result);
        } catch (RuntimeAuthorizationException rae) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return error("not authorized");
        } catch (IllegalArgumentException iae) {
            res.setStatus(HttpServletResponse.SC_CONFLICT);
            return error(iae.getMessage());
        } catch (Exception e) {
            return serverError(res, SERVER_ERROR, e);
        }
        return respondPagsGroupJson(res, result, person, HttpServletResponse.SC_CREATED);
    }

    @RequestMapping(
            value = "/v4-3/pags/{pagsGroupName}.json",
            produces = MediaType.APPLICATION_JSON_VALUE,
            method = RequestMethod.PUT)
    public @ResponseBody String updatePagsGroup(
            HttpServletRequest req,
            HttpServletResponse res,
            @PathVariable("pagsGroupName") String pagsGroupName,
            @RequestBody String json) {

        res.setContentType(MediaType.APPLICATION_JSON_VALUE);

        /*
         * This step is necessary;  the incoming URLs will sometimes have '+'
         * characters for spaces, and the @PathVariable magic doesn't convert them.
         */
        String name;
        try {
            name = URLDecoder.decode(pagsGroupName, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return serverError(res, SERVER_ERROR, e);
        }

        IPersonAttributesGroupDefinition inpt;
        try {
            inpt = objectMapper.readValue(json, PersonAttributesGroupDefinitionImpl.class);
        } catch (Exception e) {
            return unreadableJson(res, e);
        }
        if (inpt == null) {
            res.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return error("Not found");
        }
        if (!name.equals(inpt.getName())) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return error("Group name in URL parameter must match name in JSON payload");
        }

        IPerson person = personManager.getPerson(req);
        IPersonAttributesGroupDefinition result;
        try {
            IPersonAttributesGroupDefinition currentDef =
                    pagsService.getPagsDefinitionByName(person, name);
            if (currentDef == null) {
                res.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return error("Not found");
            }
            /*
             * Copy over the information being passed in to the JPA-managed
             * instance;  the following do not support updates (currently):
             *   - Name
             *   - Members
             */
            currentDef.setDescription(inpt.getDescription());
            // NOTE:  We are also obligated to establish the backlink
            // testGroupDef --> groupDef;  arguably this backlink serves
            // little purpose and could be removed.
            for (IPersonAttributesGroupTestGroupDefinition testGroupDef : inpt.getTestGroups()) {
                // NOTE:  The deserializer handles testDef --> testGroupDef
                testGroupDef.setGroup(currentDef);
            }
            currentDef.setTestGroups(inpt.getTestGroups());
            result = pagsService.updatePagsDefinition(person, currentDef);
        } catch (IllegalArgumentException iae) {
            res.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return error(iae.getMessage());
        } catch (RuntimeAuthorizationException rae) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return error("not authorized");
        } catch (Exception e) {
            return serverError(res, SERVER_ERROR, e);
        }
        return respondPagsGroupJson(res, result, person, HttpServletResponse.SC_ACCEPTED);
    }

    /*
     * Implementation
     */

    private String respondPagsGroupJson(
            HttpServletResponse response,
            IPersonAttributesGroupDefinition pagsGroup,
            IPerson person,
            int status) {
        if (pagsGroup == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return error("Not Found");
        }
        try {
            response.setStatus(status);
            return objectMapper.writeValueAsString(pagsGroup);
        } catch (Exception e) {
            return serverError(response, SERVER_ERROR, e);
        }
    }

    private static String error(String message) {
        return JsonNodeFactory.instance.objectNode().put("error", message).toString();
    }

    private String unreadableJson(HttpServletResponse response, Exception e) {
        logger.warn("Failed to read the JSON of a PAGS request", e);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return error("The JSON of the group could not be read");
    }

    /** Logs the exception, and answers 500 with a text that doesn't depend on it */
    private String serverError(HttpServletResponse response, String message, Exception e) {
        logger.error("Failed to answer a PAGS request", e);
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        return error(message);
    }
}
