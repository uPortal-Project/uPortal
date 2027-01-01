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
package org.apereo.portal.groups;

import org.springframework.context.ApplicationEvent;

/**
 * The members of a group changed, or a group was deleted. The change is committed, and this node's
 * caches of groups don't have the old members any more. There is one event for each change, however
 * many members it has.
 */
public final class GroupMembersChangedEvent extends ApplicationEvent {

    private static final long serialVersionUID = 1L;

    private final String groupKey;

    GroupMembersChangedEvent(Object source, String groupKey) {
        super(source);
        this.groupKey = groupKey;
    }

    public String getGroupKey() {
        return groupKey;
    }

    @Override
    public String toString() {
        return "GroupMembersChangedEvent[" + groupKey + "]";
    }
}
