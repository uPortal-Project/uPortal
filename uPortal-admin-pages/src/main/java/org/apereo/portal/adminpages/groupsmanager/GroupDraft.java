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

import java.io.Serializable;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.jspecify.annotations.Nullable;

/** A new group, or new members for a group that exists, until the user saves them. */
class GroupDraft implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String type;
    private final @Nullable String key;
    private final String parentKey;
    private final EntitySelection members;
    private GroupDetails details;

    private GroupDraft(
            String type,
            @Nullable String key,
            String parentKey,
            GroupDetails details,
            EntitySelection members) {
        this.type = type;
        this.key = key;
        this.parentKey = parentKey;
        this.details = details;
        this.members = members;
    }

    /** A new group in another one. */
    static GroupDraft ofNewGroup(
            String type, String parentKey, GroupDetails details, EntitySelection members) {
        return new GroupDraft(type, null, parentKey, details, members);
    }

    /** The members of a group that exists. */
    static GroupDraft ofGroup(String type, String key, String name, EntitySelection members) {
        return new GroupDraft(type, key, key, new GroupDetails(name, ""), members);
    }

    String getType() {
        return type;
    }

    /** The key of the group, or {@code null} for a new one. */
    @Nullable String getKey() {
        return key;
    }

    /** The group to show when the user cancels: the parent of a new group, or the group itself. */
    String getReturnKey() {
        return parentKey;
    }

    GroupDetails getDetails() {
        return details;
    }

    void setDetails(GroupDetails details) {
        this.details = details;
    }

    EntitySelection getMembers() {
        return members;
    }
}
