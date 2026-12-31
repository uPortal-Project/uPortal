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
package org.apereo.portal.io.xml.entitytype;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcOperations;

/** The names and numbers of the types of entities in the portal. */
public final class EntityTypeIds {

    /** The packages were org.jasig before uPortal 5, and portlets were channels before 3.2. */
    private static final Map<String, String> CURRENT_NAMES =
            Map.of(
                    "org.jasig.portal.ChannelDefinition",
                    "org.apereo.portal.portlet.om.IPortletDefinition",
                    "org.jasig.portal.portlet.om.IPortletDefinition",
                    "org.apereo.portal.portlet.om.IPortletDefinition",
                    "org.jasig.portal.groups.IEntityGroup",
                    "org.apereo.portal.groups.IEntityGroup",
                    "org.jasig.portal.security.IPerson",
                    "org.apereo.portal.security.IPerson");

    private EntityTypeIds() {}

    /** The name that a type has now, for the name in a file from any version of uPortal. */
    public static String currentName(String name) {
        return CURRENT_NAMES.getOrDefault(name, name);
    }

    /**
     * @param name the name now or before
     * @throws IllegalArgumentException if the portal doesn't have the type
     */
    public static int find(JdbcOperations jdbc, String name) {
        final List<Integer> ids =
                jdbc.queryForList(
                        "SELECT ENTITY_TYPE_ID FROM UP_ENTITY_TYPE WHERE ENTITY_TYPE_NAME = ?",
                        Integer.class,
                        currentName(name));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("There is no entity type '" + name + "'");
        }
        return ids.get(0);
    }
}
