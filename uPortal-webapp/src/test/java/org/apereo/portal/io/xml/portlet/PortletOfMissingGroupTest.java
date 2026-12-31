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
package org.apereo.portal.io.xml.portlet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/** Exports and deletes a portlet with a permission for a group that can't be found. */
public class PortletOfMissingGroupTest {

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private final IPortletDefinition portlet = mock(IPortletDefinition.class, RETURNS_DEEP_STUBS);
    private final IPortletDefinitionDao definitions = mock(IPortletDefinitionDao.class);
    private final AuthorizationServiceFacade authorization =
            mock(AuthorizationServiceFacade.class, RETURNS_DEEP_STUBS);
    private final PortletDefinitionImporterExporter handler =
            new PortletDefinitionImporterExporter();
    private IAuthorizationPrincipal everyone;

    @BeforeEach
    public void setUp() throws Exception {
        final MockedStatic<GroupService> groups = statically(GroupService.class);
        groups.when(
                        () ->
                                GroupService.getCompositeGroupService()
                                        .findParentGroups(any(IGroupMember.class)))
                .thenReturn(Collections.emptyIterator());
        statically(AuthorizationServiceFacade.class)
                .when(AuthorizationServiceFacade::instance)
                .thenReturn(authorization);
        groups.when(() -> GroupService.searchForGroups(eq("Everyone"), any(), eq(IPerson.class)))
                .thenReturn(
                        new EntityIdentifier[] {
                            new EntityIdentifier("local.1", IEntityGroup.class)
                        });

        when(portlet.getFName()).thenReturn("news");
        when(portlet.getPortletDefinitionId().getStringId()).thenReturn("12");
        when(definitions.getPortletDefinitionByFname("news")).thenReturn(portlet);
        handler.setPortletDefinitionRegistry(definitions);
        ReflectionTestUtils.setField(
                handler, "marketplaceRatingDao", mock(IMarketplaceRatingDao.class));

        when(authorization
                        .newPermissionManager(anyString())
                        .getAuthorizedPrincipals(anyString(), anyString()))
                .thenReturn(new IAuthorizationPrincipal[0]);
        everyone = principal("local.1");
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.isGroup()).thenReturn(true);
        when(group.getName()).thenReturn("Everyone");
        when(group.getKey()).thenReturn("local.1");
        groups.when(() -> GroupService.findGroup("local.1")).thenReturn(group);
        when(authorization.getGroupMember(everyone)).thenReturn(group);
    }

    @AfterEach
    public void tearDown() {
        statics.forEach(MockedStatic::close);
    }

    private <T> MockedStatic<T> statically(Class<T> type) {
        final MockedStatic<T> mocked = mockStatic(type, RETURNS_DEEP_STUBS);
        statics.add(mocked);
        return mocked;
    }

    /** A principal of a group that isn't found. */
    private IAuthorizationPrincipal principal(String key) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getKey()).thenReturn(key);
        when(authorization.getGroupMember(principal)).thenReturn(null);
        return principal;
    }

    private void permit(String activity, IAuthorizationPrincipal... principals) {
        when(authorization
                        .newPermissionManager(anyString())
                        .getAuthorizedPrincipals(eq(activity), anyString()))
                .thenReturn(principals);
    }

    @Test
    public void anExportLeavesOutADeletedGroup() {
        permit(
                IPermission.PORTLET_SUBSCRIBER_ACTIVITY,
                principal("local.17"),
                everyone,
                principal("pags.Students"));
        permit(IPermission.PORTLET_BROWSE_ACTIVITY, principal("local.17"));

        final ExternalPortletDefinition exported = handler.exportData("news");

        assertEquals(Collections.singletonList("Everyone"), exported.getGroups());
        assertNull(exported.getPermissions());
    }

    /** Grouper gives no group while it's away, and the file must not lose the permission then. */
    @Test
    public void anExportFailsForAGroupThatMayStillExist() {
        for (String activity :
                Arrays.asList(
                        IPermission.PORTLET_SUBSCRIBER_ACTIVITY,
                        IPermission.PORTLET_BROWSE_ACTIVITY)) {
            permit(IPermission.PORTLET_SUBSCRIBER_ACTIVITY, everyone);
            permit(IPermission.PORTLET_BROWSE_ACTIVITY, everyone);
            permit(activity, principal("grouper.staff"));

            final IllegalStateException failure =
                    assertThrows(IllegalStateException.class, () -> handler.exportData("news"));

            assertTrue(failure.getMessage().contains("portlet news"), failure.getMessage());
            assertTrue(failure.getMessage().contains(activity), failure.getMessage());
            assertTrue(failure.getMessage().contains("group grouper.staff"), failure.getMessage());
        }
    }

    @Test
    public void aPortletOfAMissingGroupIsDeleted() {
        for (String key : Arrays.asList("local.17", "grouper.staff")) {
            permit(IPermission.PORTLET_SUBSCRIBER_ACTIVITY, principal(key));
            permit(IPermission.PORTLET_BROWSE_ACTIVITY, principal(key));
            verify(definitions, never()).deletePortletDefinition(portlet);

            assertNotNull(handler.deleteData("news"));

            verify(definitions).deletePortletDefinition(portlet);
            clearInvocations(definitions);
        }
    }
}
