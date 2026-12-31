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
package org.apereo.portal.permission.target;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.permission.target.IPermissionTarget.TargetType;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.services.GroupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

public class EntityTargetProviderImplTest {

    private final IGroupListHelper groupListHelper = mock(IGroupListHelper.class);
    private MockedStatic<GroupService> groupService;

    @BeforeEach
    public void setUp() {
        groupService = mockStatic(GroupService.class);
        // The lookups of a person and of a portlet answer for any key
        for (final String type : Arrays.asList("person", "portlet")) {
            when(groupListHelper.getEntity(eq(type), anyString(), anyBoolean()))
                    .thenAnswer(call -> entity(type, call.getArgument(1), call.getArgument(1)));
        }
        group("local.35", "Faculty", EntityEnum.GROUP);
        group("local.25", "Demonstration", EntityEnum.CATEGORY);
    }

    @AfterEach
    public void tearDown() {
        groupService.close();
    }

    private static JsonEntityBean entity(String type, String key, String name) {
        final JsonEntityBean entity = new JsonEntityBean();
        entity.setEntityType(type);
        entity.setId(key);
        entity.setName(name);
        return entity;
    }

    /** The lookup of a group finds a category too, and the bean has the type that was asked for. */
    private void group(String key, String name, EntityEnum type) {
        final IEntityGroup group = mock(IEntityGroup.class);
        groupService.when(() -> GroupService.findGroup(key)).thenReturn(group);
        when(groupListHelper.getEntityType(group)).thenReturn(type);
        for (final String asked : Arrays.asList("group", "category")) {
            final JsonEntityBean bean = entity(asked, key, name);
            when(groupListHelper.getEntity(eq(asked), eq(key), anyBoolean())).thenReturn(bean);
        }
    }

    private EntityTargetProviderImpl provider(String... types) {
        final EntityTargetProviderImpl provider =
                new EntityTargetProviderImpl(new LinkedHashSet<>(Arrays.asList(types)));
        provider.setGroupListHelper(groupListHelper);
        return provider;
    }

    private static void assertTarget(
            String name, TargetType type, EntityTargetProviderImpl provider, String key) {
        assertEquals(name, provider.getTarget(key).getName());
        assertEquals(type, provider.getTarget(key).getTargetType());
    }

    @Test
    public void givesACategoryTheTypeCategory() {
        for (final EntityTargetProviderImpl provider :
                Arrays.asList(
                        provider("group", "category"),
                        provider("category", "group"),
                        provider("person", "portlet", "category", "group"),
                        provider("group", "person"),
                        provider("portlet", "category"))) {
            assertTarget("Demonstration", TargetType.CATEGORY, provider, "local.25");
            assertTarget("Faculty", TargetType.GROUP, provider, "local.35");
        }
    }

    @Test
    public void findsTheTargetsForAllOfAType() {
        final EntityTargetProviderImpl provider = provider("group", "category");
        for (final String key : Arrays.asList("ALL_GROUPS", "ALL_CATEGORIES", "ALL_PORTLETS")) {
            for (final String term : Arrays.asList(key, key.toLowerCase(Locale.ROOT))) {
                assertEquals(Collections.singleton(key), keys(provider.searchTargets(term)));
            }
        }
        assertEquals(3, provider.searchTargets("all_").size());
    }

    private static Set<String> keys(Collection<IPermissionTarget> targets) {
        return targets.stream().map(IPermissionTarget::getKey).collect(Collectors.toSet());
    }

    @Test
    public void tellsAPersonFromAPortlet() {
        final EntityTargetProviderImpl provider =
                provider("portlet", "person", "category", "group");

        assertTarget("amy", TargetType.PERSON, provider, "amy");
        assertTarget("PORTLET_ID.7", TargetType.PORTLET, provider, "PORTLET_ID.7");
    }
}
