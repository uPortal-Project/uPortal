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
package org.apereo.portal;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEvent;

/**
 * {@link IUserIdentityStore#removePortalUID} removed a user, and the removal is committed. The
 * listeners forget what they keep in memory about the user.
 */
public final class UserRemovedEvent extends ApplicationEvent {

    private static final long serialVersionUID = 1L;

    private final String userName;
    private final @Nullable Integer userId;
    private final List<String> groupIds;

    /**
     * @param userId the {@code USER_ID}, or null for a local account that never signed in
     * @param groupIds the {@code GROUP_ID} of the groups in the portal's database that had the user
     *     as a member
     */
    public UserRemovedEvent(
            Object source, String userName, @Nullable Integer userId, List<String> groupIds) {
        super(source);
        this.userName = userName;
        this.userId = userId;
        this.groupIds = List.copyOf(groupIds);
    }

    public String getUserName() {
        return userName;
    }

    public @Nullable Integer getUserId() {
        return userId;
    }

    public List<String> getGroupIds() {
        return groupIds;
    }

    @Override
    public String toString() {
        return "UserRemovedEvent[" + userName + "]";
    }
}
