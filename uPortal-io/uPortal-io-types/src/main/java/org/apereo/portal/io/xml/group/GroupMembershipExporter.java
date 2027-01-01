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

import java.util.function.Function;
import javax.sql.DataSource;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.io.ExactGroupName;
import org.apereo.portal.io.xml.crn.AbstractDom4jExporter;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;

/** Exports the local groups with one name, with their members. */
public class GroupMembershipExporter extends AbstractDom4jExporter {

    private DataSource dataSource;
    private Function<String, Boolean> userIncluded;

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** The users who are exported as members. */
    public void setUserIncluded(Function<String, Boolean> userIncluded) {
        this.userIncluded = userIncluded;
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();
        Assert.state(this.dataSource != null, "The property 'dataSource' is required");
        Assert.state(this.userIncluded != null, "The property 'userIncluded' is required");
    }

    @Override
    protected Element exportDataElement(String name) {
        final Element group = DocumentHelper.createDocument().addElement("group");
        new JdbcTemplate(dataSource)
                .query(
                        "SELECT UPG.GROUP_ID, UPG.GROUP_NAME, UPG.CREATOR_ID, UPG.DESCRIPTION,"
                                + " UPET.ENTITY_TYPE_NAME FROM UP_GROUP UPG"
                                + " LEFT JOIN UP_ENTITY_TYPE UPET"
                                + " ON UPG.ENTITY_TYPE_ID = UPET.ENTITY_TYPE_ID"
                                + " WHERE UPG.GROUP_NAME = ?",
                        row -> {
                            // Some databases also find a group whose name differs in case. It gets
                            // a file of its own
                            if (name.equals(row.getString("GROUP_NAME"))) {
                                final String type = row.getString("ENTITY_TYPE_NAME");
                                final String description = row.getString("DESCRIPTION");
                                group.addAttribute(
                                        "script",
                                        GroupMembershipPortalDataType.IMPORT_50_DATA_KEY
                                                .getScript());
                                group.addElement("name").setText(name);
                                group.addElement("entity-type").setText(String.valueOf(type));
                                group.addElement("creator")
                                        .setText(String.valueOf(row.getString("CREATOR_ID")));
                                group.addElement("description")
                                        .setText(description == null ? "" : description);
                                group.addElement("children");
                                addMembers(
                                        group.element("children"), row.getString("GROUP_ID"), type);
                            }
                        },
                        name);
        return group.element("name") == null ? null : group;
    }

    private void addMembers(Element children, String groupId, String type) {
        new JdbcTemplate(dataSource)
                .query(
                        "SELECT UPGM.MEMBER_SERVICE, UPGM.MEMBER_KEY, UPGM.MEMBER_IS_GROUP"
                                + " FROM UP_GROUP_MEMBERSHIP UPGM LEFT JOIN UP_GROUP UPG"
                                + " ON UPGM.MEMBER_IS_GROUP = 'T' AND UPGM.MEMBER_KEY = UPG.GROUP_ID"
                                + " WHERE UPGM.GROUP_ID = ?"
                                + " ORDER BY UPG.GROUP_NAME, UPGM.MEMBER_SERVICE, UPGM.MEMBER_KEY",
                        row -> {
                            final String key = row.getString("MEMBER_KEY");
                            if ("T".equals(row.getString("MEMBER_IS_GROUP"))) {
                                addGroup(children, row.getString("MEMBER_SERVICE") + '.' + key);
                            } else {
                                addEntity(children, key, type);
                            }
                        },
                        groupId);
    }

    private void addGroup(Element children, String key) {
        final IEntityGroup member = GroupService.findGroup(key);
        if (member == null || member.getName() == null) {
            logger.warn(
                    "Membership child references a deleted group;  removing orphaned reference.");
            return;
        }
        children.addElement("group").setText(ExactGroupName.textFor(member, member.getLeafType()));
    }

    private void addEntity(Element children, String key, String type) {
        if (IPortletDefinition.class.getName().equals(type)) {
            // The files of the portlets have their categories
            return;
        }
        if (IPerson.class.getName().equals(type) && !userIncluded.apply(key)) {
            logger.warn(
                    "user, {}: Not on included user list, skipping membership export",
                    key.replace('\r', '_').replace('\n', '_'));
            return;
        }
        children.addElement("literal").setText(key);
    }
}
