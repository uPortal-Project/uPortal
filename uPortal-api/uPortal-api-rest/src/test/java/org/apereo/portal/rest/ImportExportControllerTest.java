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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.io.xml.IPortalDataHandlerService;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public class ImportExportControllerTest {

    private final IPortalDataHandlerService data = mock(IPortalDataHandlerService.class);
    private final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
    private final ImportExportController controller = new ImportExportController();
    private final IUserIdentityStore users = mock(IUserIdentityStore.class);
    private final IdentitySwapperManager swapper = mock(IdentitySwapperManager.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private MockedStatic<AuthorizationServiceFacade> authorization;

    @BeforeEach
    public void setUp() {
        final IPerson admin = new PersonImpl();
        admin.setUserName("admin");
        admin.setID(1);
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any())).thenReturn(admin);
        controller.setPersonManager(personManager);
        controller.setPortalDataHandlerService(data);
        controller.setUserIdentityStore(users);
        controller.setIdentitySwapperManager(swapper);
        // A database that finds a name in another case
        when(users.getPortalUserId("admin")).thenReturn(1);
        when(users.getPortalUserId("Admin")).thenReturn(1);
        when(users.getPortalUserId("leaver")).thenReturn(2);
        when(users.getPortalUserId("Leaver")).thenReturn(2);

        final AuthorizationServiceFacade facade = mock(AuthorizationServiceFacade.class);
        when(facade.newPrincipal("admin", IPerson.class)).thenReturn(principal);
        authorization = mockStatic(AuthorizationServiceFacade.class);
        authorization.when(AuthorizationServiceFacade::instance).thenReturn(facade);
    }

    @AfterEach
    public void tearDown() {
        authorization.close();
    }

    private void mayDelete(String type) {
        when(principal.hasPermission(IPermission.PORTAL_SYSTEM, IPermission.DELETE_ACTIVITY, type))
                .thenReturn(true);
    }

    private int delete(String type, String id) throws Exception {
        return controller.deleteEntity(type, id, request).getStatusCode().value();
    }

    @Test
    public void saysWhetherThereWasSomethingToDelete() throws Exception {
        mayDelete("user");
        when(data.deleteData("user", "leaver")).thenReturn(true);

        assertEquals(204, delete("user", "leaver"));
        assertEquals(404, delete("user", "nobody"));
    }

    @Test
    public void usersCannotDeleteThemselves() throws Exception {
        mayDelete("user");

        assertEquals(403, delete("user", "admin"));
        assertEquals(403, delete("user", "Admin"));
        verify(data, never()).deleteData(any(), any());
    }

    @Test
    public void usersCannotDeleteThemselvesWhileTheyActAsSomeoneElse() throws Exception {
        mayDelete("user");
        when(swapper.getOriginalUserId(request.getSession())).thenReturn(2);

        assertEquals(403, delete("user", "Leaver"));
        verify(data, never()).deleteData(any(), any());
    }

    @Test
    public void saysWhyThePortalNeedsTheObject() throws Exception {
        mayDelete("user");
        when(data.deleteData("user", "staff-lo"))
                .thenThrow(new InvalidInputException("The user staff-lo owns the fragment Staff"));

        final MockHttpServletResponse response =
                MockMvcBuilders.standaloneSetup(controller)
                        .build()
                        .perform(MockMvcRequestBuilders.delete("/entity/user/staff-lo"))
                        .andReturn()
                        .getResponse();

        assertEquals(400, response.getStatus());
        assertEquals("text/plain;charset=UTF-8", response.getContentType());
        assertEquals("The user staff-lo owns the fragment Staff", response.getContentAsString());
    }

    @Test
    public void somethingElseCanHaveTheUsersName() throws Exception {
        mayDelete("portlet-definition");
        when(data.deleteData("portlet-definition", "admin")).thenReturn(true);

        assertEquals(204, delete("portlet-definition", "admin"));
    }

    @Test
    public void deletingNeedsThePermission() throws Exception {
        assertEquals(401, delete("user", "leaver"));
        verify(data, never()).deleteData(any(), any());
    }
}
