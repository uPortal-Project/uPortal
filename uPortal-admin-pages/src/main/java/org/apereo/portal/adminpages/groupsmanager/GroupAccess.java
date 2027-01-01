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
package org.apereo.portal.adminpages.groupsmanager;

import java.util.function.BiPredicate;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.security.IPerson;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Finds a group, and answers 404 or 403 when it doesn't exist or isn't allowed. */
@Component
class GroupAccess {

    private final GroupAdministrationHelper helper;

    GroupAccess(GroupAdministrationHelper helper) {
        this.helper = helper;
    }

    GroupForm getViewableGroup(IPerson person, String key) {
        return getGroup(person, key, helper::canViewGroup);
    }

    GroupForm getEditableGroup(IPerson person, String key) {
        return getGroup(person, key, this::canEdit);
    }

    GroupForm getDeletableGroup(IPerson person, String key) {
        return getGroup(person, key, this::canDelete);
    }

    /** A group in which the user may create another. */
    GroupForm getParentGroup(IPerson person, String key) {
        return getGroup(person, key, this::canCreateMember);
    }

    /** Whether the user has the permission, and the store of the group can change it. */
    boolean canEdit(IPerson person, String key) {
        return helper.canEditGroup(person, key) && helper.isEditable(key);
    }

    boolean canDelete(IPerson person, String key) {
        return helper.canDeleteGroup(person, key) && helper.isDeletable(key);
    }

    boolean canCreateMember(IPerson person, String key) {
        return helper.canCreateMemberGroup(person, key) && helper.isEditable(key);
    }

    private GroupForm getGroup(
            IPerson person, String key, BiPredicate<IPerson, String> permission) {
        final GroupForm group;
        try {
            group = helper.getGroupForm(key);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
        }
        if (!permission.test(person, key)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return group;
    }
}
