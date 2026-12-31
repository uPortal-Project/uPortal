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
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.dom4j.Element;

/**
 * The principal or the target of a permission in a file: a group element with the name of a group,
 * or a literal element with the key of anything else.
 */
public final class GroupOrLiteral {

    /** The types of groups to look for */
    private static final Class<?>[] LEAF_TYPES = {IPortletDefinition.class, IPerson.class};

    private GroupOrLiteral() {}

    /** What an export writes so that the import finds the group again */
    public static String textFor(IEntityGroup group) {
        return ExactGroupName.textFor(group, LEAF_TYPES);
    }

    /**
     * @param parent the element with the group or literal in it, or null if the file has none
     * @param name the name of that element, for the message
     * @return the key of the group, or the text of the literal
     * @throws IllegalArgumentException if there is no such element or group
     */
    public static String keyIn(Element parent, String name) {
        final Element element = parent == null ? null : (Element) parent.selectSingleNode("*");
        if (element == null) {
            throw new IllegalArgumentException(
                    "There is no group or literal in the element '" + name + "'");
        }
        final String text = element.getText();
        switch (element.getName()) {
            case "literal":
                return text;
            case "group":
                final IEntityGroup group;
                try {
                    group = ExactGroupName.findInAll(text, LEAF_TYPES);
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException(
                            "Error looking up the specified group:  " + text, e);
                }
                if (group == null) {
                    throw new IllegalArgumentException(
                            "No group with the specified name was found:  " + text);
                }
                return group.getKey();
            default:
                throw new IllegalArgumentException(
                        "Unsupported element type:  " + element.getName());
        }
    }
}
