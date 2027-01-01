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

import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.io.GroupMemberElement;
import org.apereo.portal.io.xml.crn.AbstractDom4jImporter;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.utils.Tuple;
import org.dom4j.Element;
import org.dom4j.Node;

/** Adds members to a group and keeps the ones it has. The files of new tenants use this format. */
public class MembershipImporter extends AbstractDom4jImporter {

    @Override
    protected void importDataElement(Tuple<String, Element> data) {
        final IEntityGroup group = find(data.second.valueOf("parent"));
        for (final Node member : data.second.selectNodes("child/*")) {
            group.addChild(
                    GroupMemberElement.find(
                            member, group.getLeafType(), IPerson.class, IPortletDefinition.class));
        }
        group.updateMembers();
    }

    private static IEntityGroup find(String name) {
        for (final Class<?> leafType : new Class<?>[] {IPerson.class, IPortletDefinition.class}) {
            final EntityIdentifier[] found =
                    GroupService.searchForGroups(
                            name, IGroupConstants.SearchMethod.DISCRETE, leafType);
            if (found.length > 1) {
                throw new IllegalArgumentException(
                        "Found "
                                + found.length
                                + " groups with name "
                                + name
                                + " -- should only be 1");
            }
            if (found.length == 1) {
                return GroupService.findGroup(found[0].getKey());
            }
        }
        throw new IllegalArgumentException("Unable to find group with name " + name);
    }
}
