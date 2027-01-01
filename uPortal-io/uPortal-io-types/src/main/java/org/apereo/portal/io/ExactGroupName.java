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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.services.GroupService;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Finds the groups of an import file by exactly their name. MariaDB, MySQL and SQL Server take
 * "staff" and "Staff" for the same, so a file for one group would replace the other.
 */
public final class ExactGroupName {

    /** No group has this ID. The column is text, and PostgreSQL and Oracle compare it only so. */
    private static final String NONE = "-1";

    /** How the keys of the groups in the portal's database start */
    private static final String LOCAL = "local.";

    private ExactGroupName() {}

    /**
     * @return the ID of the local group, or -1 if the import may create it
     * @throws IllegalArgumentException if the database takes the name for that of another group
     */
    public static String findId(DataSource portalDb, Object entityTypeId, String name) {
        final List<String[]> found =
                new JdbcTemplate(portalDb)
                        .query(
                                "SELECT GROUP_ID, GROUP_NAME FROM UP_GROUP WHERE ENTITY_TYPE_ID = ?"
                                        + " AND GROUP_NAME = ? ORDER BY GROUP_ID",
                                (row, i) -> new String[] {row.getString(1), row.getString(2)},
                                Integer.valueOf(entityTypeId.toString()),
                                name);
        final List<String[]> exact = exact(found, group -> group[1], name);
        if (exact.isEmpty() && !found.isEmpty()) {
            throw new IllegalArgumentException(
                    "The database can't tell the group '"
                            + name
                            + "' from '"
                            + found.get(0)[1]
                            + "', which exists. Rename one of them.");
        }
        return exact.isEmpty() ? NONE : exact.get(0)[0];
    }

    /**
     * The groups of every store that have this name. If there are none, the groups that another
     * store than the local one finds by it, such as SmartLDAP by the cn.
     */
    public static EntityIdentifier[] search(String name, Class<?> leafType) {
        return Arrays.stream(searchWithAnyCase(name, leafType))
                .filter(group -> !group.getKey().startsWith(LOCAL) || name.equals(nameOf(group)))
                .toArray(EntityIdentifier[]::new);
    }

    /** As {@link #search}, but it leaves it to the database whether a local group has the name. */
    static EntityIdentifier[] searchWithAnyCase(String name, Class<?> leafType) {
        final EntityIdentifier[] found =
                GroupService.searchForGroups(name, IGroupConstants.SearchMethod.DISCRETE, leafType);
        final List<EntityIdentifier> exact =
                exact(Arrays.asList(found), ExactGroupName::nameOf, name);
        return exact.isEmpty() ? found : exact.toArray(new EntityIdentifier[0]);
    }

    /**
     * The group that a file means: the one with this name or, as {@link #textFor} writes it for a
     * group that can't be found by its name, the one with this key. A local group needs exactly the
     * name.
     *
     * @param leafTypes the types of groups to look for, in this order
     * @return null if there is none
     */
    static IEntityGroup find(String text, Class<?>... leafTypes) {
        for (Class<?> leafType : leafTypes) {
            final IEntityGroup named = named(text, search(text, leafType));
            if (named != null) {
                return named;
            }
        }
        return findByKey(text);
    }

    /**
     * As {@link #find(String, Class[])}, but it always looks at all types, and refuses the name if
     * it isn't clear in one of them.
     */
    static IEntityGroup findInAll(String text, Class<?>... leafTypes) {
        IEntityGroup first = null;
        for (Class<?> leafType : leafTypes) {
            final IEntityGroup named = named(text, searchWithAnyCase(text, leafType));
            if (first == null) {
                first = named;
            }
        }
        return first == null ? findByKey(text) : first;
    }

    private static IEntityGroup named(String name, EntityIdentifier[] found) {
        if (found.length > 1) {
            throw ambiguous(name, found);
        }
        return found.length == 0 ? null : GroupService.findGroup(found[0].getKey());
    }

    private static IEntityGroup findByKey(String text) {
        // The key of a local group is a number, and in another database it is another group's
        final IEntityGroup byKey = GroupService.findGroup(text);
        return byKey == null || isLocal(byKey) ? null : byKey;
    }

    /**
     * What an export writes for a group: its name or, if an import can't find the group by it, its
     * key. Grouper, for example, doesn't find a group by its display name. The key of a local group
     * would be another group's in another database, so for these it's always the name.
     *
     * @param leafTypes as the import gives them to {@link #find(String, Class[])}
     */
    public static String textFor(IEntityGroup group, Class<?>... leafTypes) {
        return isLocal(group) || means(group.getName(), group, leafTypes)
                ? group.getName()
                : group.getKey();
    }

    private static boolean isLocal(IEntityGroup group) {
        return group.getKey().startsWith(LOCAL);
    }

    private static boolean means(String text, IEntityGroup group, Class<?>... leafTypes) {
        for (Class<?> leafType : leafTypes) {
            final EntityIdentifier[] found = searchWithAnyCase(text, leafType);
            if (found.length > 0) {
                return found.length == 1 && found[0].getKey().equals(group.getKey());
            }
        }
        return false;
    }

    /** Several groups have the name, or none has it and several are found by it. */
    static RuntimeException ambiguous(String name, EntityIdentifier[] found) {
        return new IllegalArgumentException(
                "Several groups match '"
                        + name
                        + "': "
                        + Arrays.stream(found)
                                .map(EntityIdentifier::getKey)
                                .sorted()
                                .collect(Collectors.joining(" and "))
                        + ". Rename one of them. For a group from an LDAP directory, write its"
                        + " whole DN in the file instead.");
    }

    private static String nameOf(EntityIdentifier found) {
        final IEntityGroup group = GroupService.findGroup(found.getKey());
        return group == null ? null : group.getName();
    }

    private static <T> List<T> exact(List<T> found, Function<T, String> nameOf, String name) {
        final List<T> exact = new ArrayList<>(found);
        exact.removeIf(group -> !name.equals(nameOf.apply(group)));
        return exact;
    }
}
