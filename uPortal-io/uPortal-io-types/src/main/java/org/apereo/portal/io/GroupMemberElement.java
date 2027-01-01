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
package org.apereo.portal.io;

import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.PortletDefinitionRegistryLocator;
import org.dom4j.Node;

/**
 * A member of a group in a file: a group element with a name, a channel element with the functional
 * name of a portlet, or a literal element with a key.
 */
public final class GroupMemberElement {

    private GroupMemberElement() {}

    /**
     * @param entityType the type of the members that are no groups
     * @param leafTypes the types of groups to look for
     * @throws IllegalArgumentException if the member can't be found, or the element isn't a {@code
     *     literal}, {@code channel} or {@code group}
     */
    public static IGroupMember find(Node element, Class<?> entityType, Class<?>... leafTypes) {
        final String text = element.getText();
        switch (element.getName()) {
            case "literal":
                return GroupService.getGroupMember(text, entityType);
            case "channel":
                final IPortletDefinition portlet =
                        PortletDefinitionRegistryLocator.getPortletDefinitionRegistry()
                                .getPortletDefinitionByFname(text);
                if (portlet == null) {
                    throw notFound(text);
                }
                return GroupService.getGroupMember(
                        portlet.getPortletDefinitionId().getStringId(), entityType);
            case "group":
                final IEntityGroup group = ExactGroupName.find(text, leafTypes);
                if (group == null) {
                    throw notFound(text);
                }
                return group;
            default:
                throw new IllegalArgumentException(
                        "Unsupported element type:  " + element.getName());
        }
    }

    private static IllegalArgumentException notFound(String text) {
        return new IllegalArgumentException("The specified member was not found:  " + text);
    }
}
