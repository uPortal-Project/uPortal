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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

public class PermissionsListControllerTest {

    private final IPermissionStore permissionStore = mock(IPermissionStore.class);
    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    private final PermissionsListController controller = new PermissionsListController();

    @BeforeEach
    public void signInAnAdministrator() {
        final ISecurityContext securityContext = mock(ISecurityContext.class);
        when(securityContext.isAuthenticated()).thenReturn(true);
        final IPerson person = mock(IPerson.class);
        when(person.getSecurityContext()).thenReturn(securityContext);
        when(person.getAttribute(IPerson.USERNAME)).thenReturn("admin");
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any(HttpServletRequest.class))).thenReturn(person);

        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn("7");
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);
        when(registry.getPortletDefinitionByFname("permissionsmanager")).thenReturn(portlet);

        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal("admin", IPerson.class)).thenReturn(principal);
        when(authorizationService.canPrincipalSubscribe(principal, "7")).thenReturn(true);

        controller.setPersonManager(personManager);
        controller.setPortletDefinitionRegistry(registry);
        controller.setAuthorizationService(authorizationService);
        controller.setPermissionStore(permissionStore);
        controller.setGroupListHelper(groupListHelper);
        controller.setPermissionOwnerDao(mock(IPermissionOwnerDao.class));
        controller.setPermissionTargetProviderRegistry(
                mock(IPermissionTargetProviderRegistry.class));
    }

    /** A group that was deleted leaves its permissions behind. */
    @Test
    public void skipsAPrincipalThatIsGone() throws Exception {
        final JsonEntityBean staff = new JsonEntityBean();
        staff.setEntityType(EntityEnum.GROUP);
        staff.setId("local.14");
        staff.setName("Staff");
        when(groupListHelper.getEntity("group", "local.14", false)).thenReturn(staff);
        final IPermission[] stored = {permission("12.local.99"), permission("12.local.14")};
        when(permissionStore.select("UP_ERROR_CHAN", null, "VIEW", null, null)).thenReturn(stored);

        final EntityTypes types = mock(EntityTypes.class);
        doReturn(IEntityGroup.class).when(types).getEntityTypeFromID(12);
        final ModelAndView result;
        try (MockedStatic<EntityTypesLocator> locator = mockStatic(EntityTypesLocator.class)) {
            locator.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
            result =
                    controller.getAssignments(
                            "UP_ERROR_CHAN",
                            null,
                            "VIEW",
                            null,
                            new MockHttpServletRequest(),
                            new MockHttpServletResponse());
        }

        final List<?> permissions = (List<?>) result.getModel().get("permissionsList");
        assertEquals(1, permissions.size());
        assertEquals("Staff", ((Map<?, ?>) permissions.get(0)).get("principalName"));
    }

    private static IPermission permission(String principal) {
        final IPermission permission = mock(IPermission.class);
        when(permission.getOwner()).thenReturn("UP_ERROR_CHAN");
        when(permission.getActivity()).thenReturn("VIEW");
        when(permission.getPrincipal()).thenReturn(principal);
        when(permission.getTarget()).thenReturn("DETAILS");
        when(permission.getType()).thenReturn("GRANT");
        return permission;
    }
}
