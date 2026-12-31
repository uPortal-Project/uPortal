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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/**
 * Pins the SQL text that the store's private getters return. The expected strings are the text the
 * lazily built versions of these getters produced, so a change in how the SQL is built must leave
 * every statement the same.
 */
public class RDBMEntityGroupStoreSqlTest {

    private static final String GROUP_COLUMNS =
            "GROUP_ID, CREATOR_ID, ENTITY_TYPE_ID, GROUP_NAME, DESCRIPTION";
    private static final String GROUP_COLUMNS_WITH_ALIAS =
            "T1.GROUP_ID, T1.CREATOR_ID, T1.ENTITY_TYPE_ID, T1.GROUP_NAME, T1.DESCRIPTION";

    private static String sql(String getter) throws Exception {
        Method method = RDBMEntityGroupStore.class.getDeclaredMethod(getter);
        method.setAccessible(true);
        return (String) method.invoke(null);
    }

    @Test
    public void columnLists() throws Exception {
        assertEquals(GROUP_COLUMNS, sql("getAllGroupColumns"));
        assertEquals(GROUP_COLUMNS_WITH_ALIAS, sql("getAllGroupColumnsWithTableAlias"));
        assertEquals(
                "GROUP_ID, MEMBER_SERVICE, MEMBER_KEY, MEMBER_IS_GROUP",
                sql("getAllMemberColumns"));
    }

    @Test
    public void groupStatements() throws Exception {
        assertEquals(
                "SELECT " + GROUP_COLUMNS + " FROM UP_GROUP WHERE GROUP_ID = ?",
                sql("getFindGroupSql"));
        assertEquals(
                "INSERT INTO UP_GROUP (" + GROUP_COLUMNS + ") VALUES (?, ?, ?, ?, ?)",
                sql("getInsertGroupSql"));
        assertEquals(
                "UPDATE UP_GROUP SET CREATOR_ID = ?, ENTITY_TYPE_ID = ?, GROUP_NAME = ?,"
                        + " DESCRIPTION = ? WHERE GROUP_ID = ?",
                sql("getUpdateGroupSql"));
        assertEquals(
                "SELECT "
                        + GROUP_COLUMNS_WITH_ALIAS
                        + " FROM UP_GROUP T1, UP_GROUP_MEMBERSHIP T2 WHERE T1.GROUP_ID ="
                        + " T2.GROUP_ID AND T2.MEMBER_KEY = ? AND T1.ENTITY_TYPE_ID = ? AND"
                        + " T2.MEMBER_IS_GROUP = 'F'",
                sql("getFindParentGroupsForEntitySql"));
        assertEquals(
                "SELECT "
                        + GROUP_COLUMNS_WITH_ALIAS
                        + " FROM UP_GROUP T1, UP_GROUP_MEMBERSHIP T2 WHERE T1.GROUP_ID ="
                        + " T2.GROUP_ID AND T2.MEMBER_SERVICE = ? AND T2.MEMBER_KEY = ? AND"
                        + " T1.ENTITY_TYPE_ID = ? AND T2.MEMBER_IS_GROUP = 'T'",
                sql("getFindParentGroupsForGroupSql"));
        assertEquals(
                "SELECT "
                        + GROUP_COLUMNS_WITH_ALIAS
                        + " FROM UP_GROUP T1, UP_GROUP_MEMBERSHIP T2 WHERE T1.GROUP_ID ="
                        + " T2.MEMBER_KEY AND T2.MEMBER_IS_GROUP = 'T' AND T2.GROUP_ID = ? AND"
                        + " T2.MEMBER_SERVICE = ?",
                sql("getFindMemberGroupsSql"));
    }

    @Test
    public void memberStatements() throws Exception {
        assertEquals(
                "SELECT COUNT(*) FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND MEMBER_KEY = ?"
                        + " AND MEMBER_IS_GROUP = 'F'",
                sql("getCountAMemberEntitySql"));
        assertEquals(
                "SELECT COUNT(*) FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND MEMBER_KEY = ?"
                        + " AND MEMBER_SERVICE = ? AND MEMBER_IS_GROUP = 'T'",
                sql("getCountAMemberGroupSql"));
        assertEquals(
                "DELETE FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND MEMBER_KEY = ? AND"
                        + " MEMBER_IS_GROUP = 'F'",
                sql("getDeleteMemberEntitySql"));
        assertEquals(
                "DELETE FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND MEMBER_SERVICE = ? AND"
                        + " MEMBER_KEY = ? AND MEMBER_IS_GROUP = 'T'",
                sql("getDeleteMemberGroupSql"));
        assertEquals("DELETE FROM UP_GROUP WHERE GROUP_ID = ?", sql("getDeleteGroupSql"));
        assertEquals(
                "DELETE FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ?",
                sql("getDeleteMembersInGroupSql"));
        assertEquals(
                "SELECT MEMBER_SERVICE, MEMBER_KEY FROM UP_GROUP_MEMBERSHIP WHERE GROUP_ID = ?"
                        + " AND MEMBER_IS_GROUP = 'T'",
                sql("getFindMemberGroupKeysSql"));
        assertEquals(
                "INSERT INTO UP_GROUP_MEMBERSHIP (GROUP_ID, MEMBER_SERVICE, MEMBER_KEY,"
                        + " MEMBER_IS_GROUP) VALUES (?, ?, ?, ? )",
                sql("getInsertMemberSql"));
    }
}
