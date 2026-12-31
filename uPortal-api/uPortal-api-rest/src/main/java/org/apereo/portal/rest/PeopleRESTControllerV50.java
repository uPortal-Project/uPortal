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
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.portlets.lookup.PersonLookupHelperImpl;
import org.apereo.portal.rest.utils.JsonAnswer;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * @since 5.0
 */
@Controller
@RequestMapping("/v5-0/people")
public final class PeopleRESTControllerV50 {

    private ObjectMapper jsonMapper;
    private IPersonManager personManager;
    private PersonLookupHelperImpl lookupHelper;

    @Autowired
    public void setJsonMapper(ObjectMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Autowired
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    @Autowired(required = true)
    public void setPersonLookupHelper(PersonLookupHelperImpl lookupHelper) {
        this.lookupHelper = lookupHelper;
    }

    @RequestMapping(method = RequestMethod.GET)
    public void searchPeople(
            @RequestParam Map<String, Object> query,
            HttpServletRequest request,
            HttpServletResponse response)
            throws IOException {

        final IPerson user = personManager.getPerson((HttpServletRequest) request);
        if (user == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        List<PersonAttributes> people = lookupHelper.searchForPeople(user, query);

        if (people == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        // Unwrap attributes
        List<Object> results = new ArrayList<>();
        for (PersonAttributes p : people) {
            results.add(p.getAttributes());
        }

        response.setHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), results);
    }

    @RequestMapping(value = "/{username}", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getPerson(
            @PathVariable String username,
            HttpServletRequest request,
            HttpServletResponse response) {

        final IPerson searcher = personManager.getPerson(request);
        if (searcher == null) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }

        final PersonAttributes person = lookupHelper.findPerson(searcher, username);
        if (person == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }

        return JsonAnswer.of(HttpStatus.OK, person.getAttributes());
    }

    @RequestMapping(value = "/me", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> getMe(
            HttpServletRequest request, HttpServletResponse response) {
        final IPerson me = personManager.getPerson(request);

        if (me == null) {
            // If null, this person does not have a proper portal session.
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }

        final PersonAttributes person = lookupHelper.findPerson(me, me.getUserName());
        if (person == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }

        return JsonAnswer.of(HttpStatus.OK, person.getAttributes());
    }
}
