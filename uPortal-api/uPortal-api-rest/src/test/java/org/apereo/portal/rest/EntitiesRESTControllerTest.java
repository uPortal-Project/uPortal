/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public class EntitiesRESTControllerTest {

    private final Authentication user = new TestingAuthenticationToken("jdoe", null);

    @InjectMocks private EntitiesRESTController entitiesRESTController;

    @Mock private IGroupListHelper groupListHelper;

    @Mock private PermissionEvaluator permissionEvaluator;

    @BeforeEach
    public void setup() {
        entitiesRESTController = new EntitiesRESTController();
        MockitoAnnotations.initMocks(this);
        SecurityContextHolder.getContext().setAuthentication(user);
    }

    @AfterEach
    public void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static JsonEntityBean group(String id) {
        final JsonEntityBean bean = new JsonEntityBean();
        bean.setEntityType("group");
        bean.setId(id);
        return bean;
    }

    private JsonEntityBean visibleGroup(String id) {
        final JsonEntityBean bean = group(id);
        when(permissionEvaluator.hasPermission(user, bean, "VIEW")).thenReturn(true);
        return bean;
    }

    @Test
    public void userGetsAnEntityThatTheyMayView() {
        final JsonEntityBean visible = visibleGroup("local.1");
        when(groupListHelper.getEntity("group", "local.1", true)).thenReturn(visible);

        assertEquals(
                Map.of("jsonEntityBean", visible),
                entitiesRESTController.findEntity(null, null, "group", "local.1").getBody());
    }

    @Test
    public void entityThatTheUserMayNotViewIsRefused() {
        when(groupListHelper.getEntity("group", "local.2", true)).thenReturn(group("local.2"));

        assertThrows(
                AccessDeniedException.class,
                () -> entitiesRESTController.findEntity(null, null, "group", "local.2"));
    }

    @Test
    public void unknownEntityIsRefused() {
        assertThrows(
                AccessDeniedException.class,
                () -> entitiesRESTController.findEntity(null, null, "group", "none"));
    }

    @Test
    public void searchLeavesOutWhatTheUserMayNotView() {
        final JsonEntityBean visible = visibleGroup("local.1");
        when(groupListHelper.search("group", "test")).thenReturn(Set.of(visible, group("local.2")));
        when(groupListHelper.search("person", "test")).thenReturn(Set.of(group("local.3")));

        assertEquals(
                Map.of("jsonEntityBeanList", Set.of(visible)),
                entitiesRESTController
                        .doSearch(null, null, "test", List.of("group", "person"))
                        .getBody());
    }

    @Test
    public void searchWithoutAResultIsAnEmptyList() {
        when(groupListHelper.search(any(), eq("test"))).thenReturn(Collections.emptySet());

        assertEquals(
                Map.of("jsonEntityBeanList", Set.of()),
                entitiesRESTController.doSearch(null, null, "test", List.of("group")).getBody());
    }
}
