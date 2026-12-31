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
package org.apereo.portal.io.xml.permission;

import java.util.function.Function;
import javax.sql.DataSource;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.io.GroupOrLiteral;
import org.apereo.portal.io.MissingGroup;
import org.apereo.portal.io.xml.crn.AbstractDom4jExporter;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;

/** Exports the permissions of one principal for one activity of an owner. */
public class PermissionSetExporter extends AbstractDom4jExporter {

    private DataSource dataSource;
    private Function<String, Boolean> userIncluded;

    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** The users whose permissions are exported. */
    public void setUserIncluded(Function<String, Boolean> userIncluded) {
        this.userIncluded = userIncluded;
    }

    @Override
    public void afterPropertiesSet() {
        super.afterPropertiesSet();
        Assert.state(this.dataSource != null, "The property 'dataSource' is required");
        Assert.state(this.userIncluded != null, "The property 'userIncluded' is required");
    }

    /**
     * @param id a key of {@link PermissionSetsDataFunction}
     * @return null if there is no file for the set, because its group was deleted or its user isn't
     *     included
     */
    @Override
    protected Element exportDataElement(String id) {
        final String[] parts = id.split("\\|");
        final String owner = parts[0];
        final String principalType = parts[1];
        final String principalKey = parts[2];
        final String activity = parts[3];
        final int principalTypeId = Integer.parseInt(parts[4]);

        final Element set = DocumentHelper.createDocument().addElement("permission-set");
        set.addAttribute("script", PermissionSetPortalDataType.IMPORT_50_DATA_KEY.getScript());
        set.addElement("owner").setText(owner);
        set.addElement("principal-type").setText(principalType);
        if (!addPrincipal(set, principalType, principalKey, owner, activity)) {
            return null;
        }
        set.addElement("activity").setText(activity);

        new JdbcTemplate(dataSource)
                .query(
                        "SELECT UPP.TARGET, UPP.PERMISSION_TYPE FROM UP_PERMISSION UPP"
                                + " WHERE NOT (UPP.ACTIVITY = 'SUBSCRIBE'"
                                + " AND UPP.TARGET LIKE 'PORTLET_ID.%')"
                                + " AND NOT (UPP.ACTIVITY = 'BROWSE'"
                                + " AND UPP.TARGET LIKE 'PORTLET_ID.%')"
                                + " AND UPP.OWNER = ? AND UPP.PRINCIPAL_TYPE = ?"
                                + " AND UPP.PRINCIPAL_KEY = ? AND UPP.ACTIVITY = ?"
                                + " ORDER BY UPP.TARGET, UPP.PERMISSION_TYPE",
                        row -> {
                            addTarget(set, row.getString(1), row.getString(2));
                        },
                        owner,
                        principalTypeId,
                        principalKey,
                        activity);
        return set;
    }

    private boolean addPrincipal(
            Element set, String type, String key, String owner, String activity) {
        if (IEntityGroup.class.getName().equals(type)) {
            final IEntityGroup group = GroupService.findGroup(key);
            if (group == null || group.getName() == null) {
                if (!MissingGroup.isDeleted(key)) {
                    throw new IllegalStateException(
                            "Can't export the permission set of the group "
                                    + key
                                    + " (owner="
                                    + owner
                                    + ", activity="
                                    + activity
                                    + "), because the group can't be found. Export it when the"
                                    + " source of the group answers, or remove the permissions if"
                                    + " the group was deleted.");
                }
                logger.warn(
                        "The permission set of the group {} (owner={}, activity={}) is not"
                                + " exported, because the group was deleted.",
                        oneLine(key),
                        oneLine(owner),
                        oneLine(activity));
                return false;
            }
            set.addElement("principal").addElement("group").setText(GroupOrLiteral.textFor(group));
            return true;
        }
        if (IPerson.class.getName().equals(type) && !userIncluded.apply(key)) {
            logger.warn(
                    "user, {}: Not on included user list, skipping permission export",
                    oneLine(key));
            return false;
        }
        set.addElement("principal").addElement("literal").setText(key);
        return true;
    }

    private static String oneLine(String text) {
        return text.replace('\r', '_').replace('\n', '_');
    }

    private void addTarget(Element set, String target, String permissionType) {
        final IEntityGroup group = GroupService.findGroup(target);
        if (group != null && group.getName() == null) {
            logger.warn(
                    "Permission target references a deleted group;  removing orphaned reference.");
            return;
        }
        final Element element = set.addElement("target");
        element.addAttribute("permission-type", permissionType);
        if (group != null) {
            element.addElement("group").setText(GroupOrLiteral.textFor(group));
        } else {
            element.addElement("literal").setText(target);
        }
    }
}
