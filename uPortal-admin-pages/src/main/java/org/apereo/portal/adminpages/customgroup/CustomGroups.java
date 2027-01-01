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
package org.apereo.portal.adminpages.customgroup;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinition;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestGroupDefinition;
import org.apereo.portal.groups.pags.dao.PagsService;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupTestDefinitionImpl;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupTestGroupDefinitionImpl;
import org.apereo.portal.groups.pags.testers.AdHocGroupTester;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Creates a person attributes group (PAGS) that tests whether a person is in other groups. The
 * dialog of the {@code entity-selector} flow creates the same through the REST API.
 */
@Component
public class CustomGroups {

    final EntitySelector entitySelector;
    final Drafts drafts;
    final MessageSource messageSource;
    private final PagsService pagsService;
    private final GroupAdministrationHelper groupAdministrationHelper;
    private final IGroupListHelper groupListHelper;

    public CustomGroups(
            EntitySelector entitySelector,
            Drafts drafts,
            MessageSource messageSource,
            PagsService pagsService,
            GroupAdministrationHelper groupAdministrationHelper,
            IGroupListHelper groupListHelper) {
        this.entitySelector = entitySelector;
        this.drafts = drafts;
        this.messageSource = messageSource;
        this.pagsService = pagsService;
        this.groupAdministrationHelper = groupAdministrationHelper;
        this.groupListHelper = groupListHelper;
    }

    /**
     * Checks everything that could stop {@link #create} half-way, because the group would then stay
     * without its rules. The parent has to be a group of people that can get members.
     */
    void checkParent(IPerson person, String parentKey) {
        if (!entitySelector.canCreateCustomGroupIn(person, parentKey)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (!groupAdministrationHelper.isGroupOfPeople(parentKey)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    EntitySelection newSelection() {
        return new EntitySelection(
                List.of(EntityEnum.GROUP),
                true,
                groupListHelper.getRootEntity(EntityEnum.GROUP.toString()));
    }

    /**
     * @param includes the names of the groups that a member has to be in
     * @param excludes the names of the groups that a member can't be in
     * @throws IllegalArgumentException when the name is taken or not allowed
     */
    void create(
            IPerson creator,
            String parentKey,
            String name,
            String description,
            Collection<String> includes,
            Collection<String> excludes) {
        final IEntityGroup parent = GroupService.findGroup(parentKey);
        final IPersonAttributesGroupDefinition group =
                pagsService.createPagsDefinition(creator, parent, name, description);
        group.setTestGroups(Set.of(testGroup(group, includes, excludes)));
        pagsService.updatePagsDefinition(creator, group);
    }

    /** One test per group, and a member has to pass all of them. */
    public static IPersonAttributesGroupTestGroupDefinition testGroup(
            IPersonAttributesGroupDefinition group,
            Collection<String> includes,
            Collection<String> excludes) {
        final IPersonAttributesGroupTestGroupDefinition testGroup =
                new PersonAttributesGroupTestGroupDefinitionImpl(group);
        final Set<IPersonAttributesGroupTestDefinition> tests = new HashSet<>();
        for (final String include : includes) {
            tests.add(test(testGroup, "group-member", include));
        }
        for (final String exclude : excludes) {
            tests.add(test(testGroup, "not-group-member", exclude));
        }
        testGroup.setTests(tests);
        return testGroup;
    }

    private static IPersonAttributesGroupTestDefinition test(
            IPersonAttributesGroupTestGroupDefinition testGroup, String attribute, String value) {
        return new PersonAttributesGroupTestDefinitionImpl(
                testGroup, attribute, AdHocGroupTester.class.getName(), value);
    }
}
