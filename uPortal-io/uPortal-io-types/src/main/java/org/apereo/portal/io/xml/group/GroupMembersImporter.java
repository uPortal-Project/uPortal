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
package org.apereo.portal.io.xml.group;

import java.util.List;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.io.ExactGroupName;
import org.apereo.portal.io.GetMemberIsGroupPhrase;
import org.apereo.portal.io.GetMemberKeyPhrase;
import org.apereo.portal.io.GetMemberServicePhrase;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.io.xml.entitytype.EntityTypeIds;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.dom4j.Node;

/**
 * Gives a group the members in its file. It goes through the group service, so the caches of all
 * servers know the change.
 */
public class GroupMembersImporter extends AbstractDom4jImporter {

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final List<Node> members = data.second.selectNodes("children/*");
        if (members.isEmpty()) {
            // Keeps the members that the group has. The files of the quickstart data repeat groups
            // of the required data, whose portlets come from the files of the portlets
            return;
        }
        final String name = data.second.valueOf("name");
        final Class<?> type;
        try {
            type = Class.forName(EntityTypeIds.currentName(data.second.valueOf("entity-type")));
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Can't import the members of '" + name + "'", e);
        }
        final EntityIdentifier[] found = ExactGroupName.search(name, type);
        if (found.length == 0) {
            throw new IllegalArgumentException("There is no group '" + name + "'");
        }
        final IEntityGroup group = GroupService.findGroup(found[0].getKey());

        for (final IGroupMember member : group.getChildren()) {
            group.removeChild(member);
        }
        for (final Node member : members) {
            group.addChild(find(member.getName(), member.getText(), group.getLeafType(), type));
        }
        group.updateMembers();
    }

    private static IGroupMember find(
            String element, String text, Class<?> leafType, Class<?> entityType) {
        final String key = GetMemberKeyPhrase.getPhrase(element, text, leafType);
        return GetMemberIsGroupPhrase.phraseIsGroup(element)
                ? GroupService.findGroup(
                        GetMemberServicePhrase.getPhrase(element, text, leafType) + '.' + key)
                : GroupService.getGroupMember(key, entityType);
    }
}
