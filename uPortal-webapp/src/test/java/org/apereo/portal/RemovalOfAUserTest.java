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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.support.TransactionTemplate;

/** UP_GROUP.GROUP_ID is a text column, so the ID of a group need not be a number. */
public class RemovalOfAUserTest {

    private static final String STUDENT = "student";
    private static final String STAFF = "staff";

    public static final String PERMISSION_OWNER_TABLE =
            "CREATE TABLE UP_PERMISSION_OWNER (OWNER_ID BIGINT, OWNER_FNAME VARCHAR(128))";
    public static final String PERMISSION_ACTIVITY_TABLE =
            "CREATE TABLE UP_PERMISSION_ACTIVITY (OWNER_ID BIGINT, ACTIVITY_FNAME VARCHAR(128),"
                    + " OWNER_TARGET_PROVIDER VARCHAR(255))";

    private EmbeddedDatabase dataSource;
    private JdbcTemplate jdbc;
    private RDBMUserIdentityStore identityStore;
    private ILocalAccountDao accounts;

    @BeforeEach
    public void setUp() {
        dataSource =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        jdbc = new JdbcTemplate(dataSource);
        // The column types of tables.xml
        jdbc.execute(
                "CREATE TABLE UP_ENTITY_TYPE (ENTITY_TYPE_ID INTEGER, ENTITY_TYPE_NAME VARCHAR(255))");
        jdbc.execute(
                "CREATE TABLE UP_PERMISSION (PRINCIPAL_TYPE INTEGER, PRINCIPAL_KEY VARCHAR(255),"
                        + " OWNER VARCHAR(255), ACTIVITY VARCHAR(255), TARGET VARCHAR(255))");
        jdbc.execute(PERMISSION_OWNER_TABLE);
        jdbc.execute(PERMISSION_ACTIVITY_TABLE);
        jdbc.execute("CREATE TABLE UP_USER (USER_ID INTEGER, USER_NAME VARCHAR(100))");
        jdbc.execute("CREATE TABLE UP_GROUP (GROUP_ID VARCHAR(240), ENTITY_TYPE_ID INTEGER)");
        jdbc.execute(
                "CREATE TABLE UP_GROUP_MEMBERSHIP (GROUP_ID VARCHAR(200), MEMBER_KEY VARCHAR(200),"
                        + " MEMBER_IS_GROUP VARCHAR(1))");
        for (final String table :
                List.of(
                        "UP_USER_LAYOUT",
                        "UP_USER_PROFILE",
                        "UP_LAYOUT_PARAM",
                        "UP_LAYOUT_STRUCT",
                        "UP_USER_LOCALE")) {
            jdbc.execute("CREATE TABLE " + table + " (USER_ID INTEGER)");
        }
        jdbc.update("INSERT INTO UP_ENTITY_TYPE VALUES (2, ?)", IPerson.class.getName());
        jdbc.update("INSERT INTO UP_USER VALUES (7, ?)", STUDENT);
        jdbc.update("INSERT INTO UP_USER VALUES (8, ?)", STAFF);

        new PersonFactory().init();
        identityStore = new RDBMUserIdentityStore();
        identityStore.setDataSource(dataSource);
        identityStore.setPlatformTransactionManager(new DataSourceTransactionManager(dataSource));
        identityStore.setPortletEntityDao(mock(IPortletEntityDao.class));
        identityStore.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        accounts = mock(ILocalAccountDao.class);
        identityStore.setLocalAccountDao(accounts);
        identityStore.setAuthorizationService(mock(IAuthorizationService.class));
    }

    @AfterEach
    public void tearDown() {
        dataSource.shutdown();
    }

    @Test
    public void leavesNoMembershipInAnOrdinaryGroup() {
        assertNoMembershipStaysIn("14");
    }

    @Test
    public void leavesNoMembershipInAGroupWhoseIdIsNotANumber() {
        assertNoMembershipStaysIn("library-staff");
    }

    @Test
    public void leavesNoMembershipInAGroupWhoseIdStartsWithZeros() {
        assertNoMembershipStaysIn("007");
    }

    @Test
    public void leavesNoMembershipInAnyOfSeveralGroups() {
        assertNoMembershipStaysIn("14", "library-staff", "007", "7");
    }

    /** MEMBER_KEY holds the names of users and the IDs of groups. */
    @Test
    public void leavesTheMembershipOfAGroupWithTheUsersNameAsId() {
        jdbc.update("INSERT INTO UP_USER VALUES (9, '14')");
        jdbc.update("INSERT INTO UP_GROUP VALUES ('20', 2)");
        jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('20', '14', 'F')");
        jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('20', '14', 'T')");

        identityStore.removePortalUID("14");

        assertEquals(
                List.of("T"),
                jdbc.queryForList("SELECT MEMBER_IS_GROUP FROM UP_GROUP_MEMBERSHIP", String.class));
    }

    @Test
    public void leavesNoPermissionOnTheUser() {
        jdbc.update("INSERT INTO UP_PERMISSION_OWNER VALUES (1, 'UP_USERS')");
        for (final String activity : List.of("EDIT_USER", "VIEW_USER_ATTRIBUTE")) {
            jdbc.update(
                    "INSERT INTO UP_PERMISSION_ACTIVITY VALUES (1, ?, ?)",
                    activity,
                    activity.equals("EDIT_USER")
                            ? "peopleAndGroupsTargetProvider"
                            : "userAttributesTargetProvider");
            for (final String target : List.of(STUDENT, STAFF)) {
                jdbc.update(
                        "INSERT INTO UP_PERMISSION VALUES (2, 'helpdesk', 'UP_USERS', ?, ?)",
                        activity,
                        target);
            }
        }

        identityStore.removePortalUID(STUDENT);

        // An attribute can have the name of a user
        assertEquals(
                List.of(
                        "EDIT_USER staff",
                        "VIEW_USER_ATTRIBUTE staff",
                        "VIEW_USER_ATTRIBUTE student"),
                jdbc.queryForList(
                        "SELECT ACTIVITY || ' ' || TARGET FROM UP_PERMISSION ORDER BY 1",
                        String.class));
    }

    /** The principal of a permission has a type, so a group can have the name of a user. */
    @Test
    public void leavesThePermissionsOfAGroupWithTheUsersName() {
        for (final int type : new int[] {2, 3}) {
            jdbc.update(
                    "INSERT INTO UP_PERMISSION VALUES (?, ?, 'UP_USERS', 'EDIT_USER', 'x')",
                    type,
                    STUDENT);
        }

        identityStore.removePortalUID(STUDENT);

        assertEquals(
                List.of(3),
                jdbc.queryForList("SELECT PRINCIPAL_TYPE FROM UP_PERMISSION", Integer.class));
    }

    /** The target has no type, so a name that can be the key of a group is left alone. */
    @Test
    public void leavesThePermissionsOnAGroupWithTheUsersName() {
        jdbc.update("INSERT INTO UP_USER VALUES (9, 'local.14')");
        jdbc.update("INSERT INTO UP_PERMISSION_OWNER VALUES (1, 'UP_USERS')");
        jdbc.update(
                "INSERT INTO UP_PERMISSION_ACTIVITY"
                        + " VALUES (1, 'EDIT_USER', 'peopleAndGroupsTargetProvider')");
        jdbc.update(
                "INSERT INTO UP_PERMISSION"
                        + " VALUES (2, 'helpdesk', 'UP_USERS', 'EDIT_USER', 'local.14')");

        identityStore.removePortalUID("local.14");

        assertEquals(
                List.of("local.14"),
                jdbc.queryForList("SELECT TARGET FROM UP_PERMISSION", String.class));
    }

    @Test
    public void asksTheOthersToRemoveTheirData() {
        final IUserDataRemover ratings = mock(IUserDataRemover.class);
        final IUserDataRemover lists = mock(IUserDataRemover.class);
        identityStore.setUserDataRemovers(List.of(ratings, lists));

        identityStore.removePortalUID(STUDENT);

        verify(ratings).removeUserData(STUDENT);
        verify(lists).removeUserData(STUDENT);
    }

    @Test
    public void tellsAfterTheCommitWhoIsRemovedFromWhichGroups() {
        jdbc.update("INSERT INTO UP_GROUP VALUES ('library-staff', 2)");
        jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES ('library-staff', ?, 'F')", STUDENT);
        final List<UserRemovedEvent> events = new ArrayList<>();
        final TransactionTemplate outer =
                new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        identityStore.setEventPublisher(event -> events.add((UserRemovedEvent) event));

        outer.executeWithoutResult(
                status -> {
                    identityStore.removePortalUID(STUDENT);
                    assertEquals(List.of(), events);
                });

        assertEquals(1, events.size());
        assertEquals(STUDENT, events.get(0).getUserName());
        assertEquals(Integer.valueOf(7), events.get(0).getUserId());
        assertEquals(List.of("library-staff"), events.get(0).getGroupIds());
    }

    /** MariaDB, MySQL and SQL Server find a name in another case. This column does too. */
    @Test
    public void findsTheStoredNameForANameInAnotherCase() {
        ignoreTheCaseOfNames();
        final List<String> removed = new ArrayList<>();
        identityStore.setEventPublisher(
                event -> removed.add(((UserRemovedEvent) event).getUserName()));
        jdbc.update(
                "INSERT INTO UP_PERMISSION VALUES (2, ?, 'UP_USERS', 'EDIT_USER', 'x')", STUDENT);

        identityStore.removePortalUID("STUDENT");

        assertEquals(List.of(STUDENT), removed);
        assertEquals(List.of(), jdbc.queryForList("SELECT * FROM UP_PERMISSION"));
        assertEquals(
                List.of(STAFF), jdbc.queryForList("SELECT USER_NAME FROM UP_USER", String.class));
    }

    @Test
    public void refusesAGuestInAnotherCase() {
        ignoreTheCaseOfNames();
        jdbc.update("INSERT INTO UP_USER VALUES (1, 'guest')");

        for (final String name : List.of("guest", "GUEST")) {
            assertThrows(IllegalArgumentException.class, () -> identityStore.removePortalUID(name));
        }
    }

    private void ignoreTheCaseOfNames() {
        jdbc.execute("ALTER TABLE UP_USER ALTER COLUMN USER_NAME VARCHAR_IGNORECASE(100)");
    }

    /** An account that was made for a person who hasn't signed in yet. */
    @Test
    public void removesALocalAccountWithoutAPortalUser() {
        final ILocalAccountPerson account = mock(ILocalAccountPerson.class);
        when(account.getName()).thenReturn("new");
        when(accounts.getPerson("new")).thenReturn(account);

        identityStore.removePortalUID("new");

        verify(accounts).deleteAccount(account);
        assertEquals(2, jdbc.queryForList("SELECT USER_NAME FROM UP_USER", String.class).size());
    }

    @Test
    public void refusesANameWithoutAUser() {
        assertThrows(
                EmptyResultDataAccessException.class,
                () -> identityStore.removePortalUID("nobody"));
    }

    /** A user that is half removed can't be removed again, because the first step fails then. */
    @Test
    public void keepsTheUserWhenDataCannotBeRemoved() {
        final IUserDataRemover broken = mock(IUserDataRemover.class);
        doThrow(new IllegalStateException("broken")).when(broken).removeUserData(STUDENT);
        identityStore.setUserDataRemovers(List.of(broken));

        assertThrows(IllegalStateException.class, () -> identityStore.removePortalUID(STUDENT));

        assertEquals(2, jdbc.queryForList("SELECT USER_NAME FROM UP_USER", String.class).size());
    }

    private void assertNoMembershipStaysIn(String... groupIds) {
        for (final String groupId : groupIds) {
            jdbc.update("INSERT INTO UP_GROUP VALUES (?, 2)", groupId);
            for (final String user : List.of(STUDENT, STAFF)) {
                jdbc.update("INSERT INTO UP_GROUP_MEMBERSHIP VALUES (?, ?, 'F')", groupId, user);
            }
        }

        identityStore.removePortalUID(STUDENT);

        assertEquals(
                List.of(STAFF), jdbc.queryForList("SELECT USER_NAME FROM UP_USER", String.class));
        assertEquals(List.of(), groupsOf(STUDENT));
        assertEquals(List.of(groupIds), groupsOf(STAFF));
    }

    private List<String> groupsOf(String user) {
        return jdbc.queryForList(
                "SELECT GROUP_ID FROM UP_GROUP_MEMBERSHIP WHERE MEMBER_KEY = ?",
                String.class,
                user);
    }
}
