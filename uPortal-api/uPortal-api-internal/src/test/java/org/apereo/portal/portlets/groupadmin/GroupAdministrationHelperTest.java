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
package org.apereo.portal.portlets.groupadmin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.naming.CompositeName;
import javax.naming.InvalidNameException;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityGroupImpl;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.IIndividualGroupService;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;

/** Runs with real groups, which hold their members in a cache as in the portal. */
public class GroupAdministrationHelperTest {

    private static final String EVERYONE = "local.0";
    private static final String STAFF = "local.1";
    private static final String PAGS = "pags.Guests";

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private final IIndividualGroupService local = mock(IIndividualGroupService.class);
    private final IIndividualGroupService pags = mock(IIndividualGroupService.class);
    private final GroupAdministrationHelper helper = new GroupAdministrationHelper();
    private final IPerson admin = new PersonImpl();
    private MockedStatic<GroupService> groupService;
    private IEntityGroup everyone;
    private IEntityGroup staff;
    private IEntityGroup guests;

    @BeforeEach
    public void setUp() throws Exception {
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(new ConcurrentMapCacheManager());
        mocked(ApplicationContextLocator.class)
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        mocked(EntityTypesLocator.class).when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.hasPermission(any(), any(), any())).thenReturn(true);
        final AuthorizationServiceFacade authorization = mock(AuthorizationServiceFacade.class);
        when(authorization.newPrincipal(any(), any())).thenReturn(principal);
        mocked(AuthorizationServiceFacade.class)
                .when(AuthorizationServiceFacade::instance)
                .thenReturn(authorization);
        groupService = mocked(GroupService.class);
        admin.setAttribute(IPerson.USERNAME, "admin");

        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(composite);
        when(composite.findParentGroups(any())).thenAnswer(call -> parentsOf(call.getArgument(0)));
        groupService
                .when(() -> GroupService.getGroupMember(any(), any()))
                .thenAnswer(call -> person(call.getArgument(0)));
        when(local.isEditable(any())).thenReturn(true);
        everyone = group(EVERYONE, "Everyone", local);
        staff = group(STAFF, "Staff", local);
        guests = group(PAGS, "Guests", pags);
        // Everyone contains Staff and Guests, and Staff contains Steven
        everyone.addChild(staff);
        everyone.addChild(guests);
        staff.addChild(person("steven"));
    }

    @AfterEach
    public void tearDown() {
        statics.forEach(MockedStatic::close);
    }

    private <T> MockedStatic<T> mocked(Class<T> type) {
        final MockedStatic<T> result = mockStatic(type);
        statics.add(result);
        return result;
    }

    private IEntityGroup group(String key, String name, IIndividualGroupService service)
            throws InvalidNameException {
        when(service.getServiceName())
                .thenReturn(new CompositeName(key.substring(0, key.indexOf('.'))));
        when(service.findMembers(any())).thenAnswer(call -> Collections.emptyIterator());
        final EntityGroupImpl group = new EntityGroupImpl(key, IPerson.class);
        group.setLocalGroupService(service);
        group.setName(name);
        groupService.when(() -> GroupService.findGroup(key)).thenReturn(group);
        return group;
    }

    private static IGroupMember person(String name) {
        return new EntityImpl(name, IPerson.class);
    }

    private Iterator<IEntityGroup> parentsOf(IGroupMember member) {
        return List.of(everyone, staff, guests).stream()
                .filter(group -> group.contains(member))
                .iterator();
    }

    private static JsonEntityBean bean(EntityEnum type, String id) {
        final JsonEntityBean bean = new JsonEntityBean();
        bean.setEntityType(type);
        bean.setId(id);
        return bean;
    }

    private static Set<String> members(IEntityGroup group) {
        return group.getChildren().stream().map(IGroupMember::getKey).collect(Collectors.toSet());
    }

    private static void assertRefused(Runnable change) {
        assertThrows(IllegalStateException.class, change::run);
    }

    @Test
    public void refusesToChangeAGroupThatItsStoreCannotChange() {
        final GroupForm form = new GroupForm();
        form.setKey(PAGS);
        form.setName("Renamed");
        final List<JsonEntityBean> amy = List.of(bean(EntityEnum.PERSON, "amy"));

        assertFalse(helper.isEditable(PAGS));
        assertRefused(() -> helper.updateGroupDetails(form, admin));
        assertRefused(() -> helper.deleteGroup(PAGS, admin));
        assertRefused(() -> helper.updateGroupMembers(PAGS, amy, List.of(), admin));
        assertRefused(() -> helper.createGroup(form, bean(EntityEnum.GROUP, PAGS), admin));

        // The groups in the cache are as before
        assertEquals("Guests", guests.getName());
        assertEquals(Set.of(), members(guests));
        assertEquals(Set.of(STAFF, PAGS), members(everyone));
        verify(local, never()).updateGroupMembers(any(IEntityGroup.class));
        groupService.verify(() -> GroupService.newGroup(any()), never());
    }

    @Test
    public void refusesToDeleteAGroupFromAParentThatCannotChange() {
        guests.addChild(staff);

        assertTrue(helper.isEditable(STAFF));
        assertFalse(helper.isDeletable(STAFF));
        assertRefused(() -> helper.deleteGroup(STAFF, admin));

        assertEquals(Set.of(STAFF, PAGS), members(everyone));
        assertEquals(Set.of(STAFF), members(guests));
        verify(local, never()).updateGroupMembers(any(IEntityGroup.class));
        verify(local, never()).deleteGroup(any(IEntityGroup.class));
    }

    @Test
    public void refusesACircularMembershipBeforeTheFirstChange() {
        final List<JsonEntityBean> circular =
                List.of(bean(EntityEnum.GROUP, EVERYONE), bean(EntityEnum.GROUP, STAFF));
        final List<JsonEntityBean> steven = List.of(bean(EntityEnum.PERSON, "steven"));

        assertEquals(circular, helper.findCircularMembers(STAFF, circular));
        assertRefused(() -> helper.updateGroupMembers(STAFF, circular, steven, admin));
        assertEquals(Set.of("steven"), members(staff));

        // A new group in Staff can't contain Everyone, because Everyone contains Staff
        final GroupForm form = new GroupForm();
        form.setType("group");
        form.setMembers(circular);
        assertRefused(() -> helper.createGroup(form, bean(EntityEnum.GROUP, STAFF), admin));
        groupService.verify(() -> GroupService.newGroup(any()), never());
    }

    @Test
    public void changesOnlyTheMembersThatItIsGiven() {
        // Since the user opened the group, someone else added Bob, and Amy was removed
        staff.addChild(person("bob"));

        helper.updateGroupMembers(
                STAFF,
                List.of(bean(EntityEnum.PERSON, "carol")),
                List.of(bean(EntityEnum.PERSON, "steven"), bean(EntityEnum.PERSON, "amy")),
                admin);

        assertEquals(Set.of("bob", "carol"), members(staff));
        verify(local).updateGroupMembers(staff);
    }
}
