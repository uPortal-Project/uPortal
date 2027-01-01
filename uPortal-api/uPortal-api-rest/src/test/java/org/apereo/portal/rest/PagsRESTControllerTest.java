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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupDefinitionImpl;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class PagsRESTControllerTest {
    public static final String USER_NAME = "jdoe";

    private static final String SERVER_ERROR =
            "{\"error\":\"The server could not complete the request. Its log has the cause.\"}";

    private static final RuntimeException FAILURE =
            new DataIntegrityViolationException(
                    "could not execute statement", new SQLException("unique index"));

    @InjectMocks private PagsRESTController pagsRESTController;

    @Mock private IPersonManager personManager;

    private PagsService pagsService;

    private GroupService groupService;

    private MockHttpServletRequest req;

    private MockHttpServletResponse res;

    @Mock private ObjectMapper mapper;

    @BeforeEach
    public void setup() throws Exception {
        pagsRESTController = new PagsRESTController();

        pagsService = new PagsService();

        pagsService = Mockito.mock(PagsService.class);
        groupService = Mockito.mock(GroupService.class);

        req = new MockHttpServletRequest();
        res = new MockHttpServletResponse();
        MockitoAnnotations.initMocks(this);
    }

    @Test
    public void escapesTheNameInAnAnswer() throws Exception {
        final String name = "Tom's \"group\" \\ <b>";
        final IPersonAttributesGroupDefinition group = new PersonAttributesGroupDefinitionImpl();
        Mockito.when(
                        mapper.readValue(
                                Mockito.anyString(),
                                Mockito.eq(PersonAttributesGroupDefinitionImpl.class)))
                .thenReturn((PersonAttributesGroupDefinitionImpl) group);
        try (MockedStatic<GroupService> groups = Mockito.mockStatic(GroupService.class)) {
            groups.when(
                            () ->
                                    GroupService.searchForGroups(
                                            name,
                                            IGroupConstants.SearchMethod.DISCRETE,
                                            IPerson.class))
                    .thenReturn(new EntityIdentifier[0]);

            final String response = pagsRESTController.createPagsGroup(req, res, name, "{}");

            Assertions.assertEquals(400, res.getStatus());
            Assertions.assertEquals(
                    "Parent group does not exist: " + name,
                    new ObjectMapper().readTree(response).path("error").asText());
        }
    }

    @Test
    public void testFindPagsGroup404() {
        String groupName = "groupname";
        IPerson person = new PersonImpl();
        person.setUserName(USER_NAME);
        person.setFullName("john doe");

        Mockito.when(personManager.getPerson(req)).thenReturn(person);
        Mockito.when(pagsService.getPagsDefinitionByName(person, groupName)).thenReturn(null);
        String response = pagsRESTController.findPagsGroup(req, res, "groupname");
        String expectedResponse = "{\"error\":\"Not Found\"}";

        Assertions.assertEquals(expectedResponse, response);
        Assertions.assertEquals(404, res.getStatus());
    }

    @Test
    public void testFindPagsGroup() throws JsonProcessingException {
        String groupName = "groupname";
        IPerson person = new PersonImpl();
        person.setUserName(USER_NAME);
        person.setFullName("john doe");

        Mockito.when(personManager.getPerson(req)).thenReturn(person);
        IPersonAttributesGroupDefinition pagsGroup =
                new PersonAttributesGroupDefinitionImpl(groupName, "this is awesome");
        Mockito.when(pagsService.getPagsDefinitionByName(person, groupName)).thenReturn(pagsGroup);
        pagsRESTController.findPagsGroup(req, res, "groupname");

        Mockito.verify(mapper).writeValueAsString(pagsGroup);
    }

    @Test
    public void testUpdateGroup404() throws JsonProcessingException {
        String response = pagsRESTController.updatePagsGroup(req, res, "groupName", null);
        String expectedResponse = "{\"error\":\"Not found\"}";

        Assertions.assertEquals(expectedResponse, response);
        Assertions.assertEquals(404, res.getStatus());
    }

    /** web.xml sends an exception that leaves the controller to the static 500.html */
    @Test
    public void testFailedFindLeavesTheAnswerToTheErrorPage() throws Exception {
        Mockito.when(pagsService.getPagsDefinitionByName(null, "groupname")).thenThrow(FAILURE);

        Assertions.assertThrows(
                DataIntegrityViolationException.class,
                () -> pagsRESTController.findPagsGroup(req, res, "groupname"));

        Assertions.assertEquals("", res.getContentAsString());
    }

    @Test
    public void testFailedWriteOfTheJsonAnswersAFixedText() throws Exception {
        final IPersonAttributesGroupDefinition group =
                new PersonAttributesGroupDefinitionImpl("groupname", "this is awesome");
        Mockito.when(pagsService.getPagsDefinitionByName(null, "groupname")).thenReturn(group);
        Mockito.when(mapper.writeValueAsString(group)).thenThrow(FAILURE);

        assertServerError(SERVER_ERROR, pagsRESTController.findPagsGroup(req, res, "groupname"));
    }

    @Test
    public void testFailedUpdateAnswersAFixedText() throws Exception {
        final PersonAttributesGroupDefinitionImpl input =
                new PersonAttributesGroupDefinitionImpl("groupname", "this is awesome");
        Mockito.when(mapper.readValue("{}", PersonAttributesGroupDefinitionImpl.class))
                .thenReturn(input);
        Mockito.when(pagsService.getPagsDefinitionByName(null, "groupname")).thenThrow(FAILURE);

        assertServerError(
                SERVER_ERROR, pagsRESTController.updatePagsGroup(req, res, "groupname", "{}"));
    }

    @Test
    public void testFailedCreateAnswersAFixedText() throws Exception {
        final PersonAttributesGroupDefinitionImpl input =
                new PersonAttributesGroupDefinitionImpl("groupname", "this is awesome");
        final EntityIdentifier parentId = new EntityIdentifier("parent", IEntityGroup.class);
        final IEntityGroup parent = Mockito.mock(IEntityGroup.class);
        Mockito.when(mapper.readValue("{}", PersonAttributesGroupDefinitionImpl.class))
                .thenReturn(input);
        Mockito.when(pagsService.createPagsDefinition(null, parent, "groupname", "this is awesome"))
                .thenThrow(FAILURE);

        final String response;
        try (MockedStatic<GroupService> groups = Mockito.mockStatic(GroupService.class)) {
            groups.when(
                            () ->
                                    GroupService.searchForGroups(
                                            "parent",
                                            IGroupConstants.SearchMethod.DISCRETE,
                                            IPerson.class))
                    .thenReturn(new EntityIdentifier[] {parentId});
            groups.when(() -> GroupService.getGroupMember(parentId)).thenReturn(parent);
            response = pagsRESTController.createPagsGroup(req, res, "parent", "{}");
        }

        assertServerError(SERVER_ERROR, response);
    }

    @Test
    public void testUnreadableJsonAnswersAFixedText() throws Exception {
        Mockito.when(mapper.readValue("{}", PersonAttributesGroupDefinitionImpl.class))
                .thenThrow(FAILURE);
        final String expected = "{\"error\":\"The JSON of the group could not be read\"}";

        Assertions.assertEquals(
                expected, pagsRESTController.createPagsGroup(req, res, "parent", "{}"));
        Assertions.assertEquals(400, res.getStatus());
        res = new MockHttpServletResponse();
        Assertions.assertEquals(
                expected, pagsRESTController.updatePagsGroup(req, res, "groupname", "{}"));
        Assertions.assertEquals(400, res.getStatus());
    }

    @Test
    public void testUpdateWithTheNameOfAnotherGroupIsABadRequest() throws Exception {
        Mockito.when(mapper.readValue("{}", PersonAttributesGroupDefinitionImpl.class))
                .thenReturn(new PersonAttributesGroupDefinitionImpl("other", "another group"));

        pagsRESTController.updatePagsGroup(req, res, "groupname", "{}");

        Assertions.assertEquals(400, res.getStatus());
    }

    private void assertServerError(String expected, String response) {
        Assertions.assertEquals(expected, response);
        Assertions.assertEquals(500, res.getStatus());
    }
}
