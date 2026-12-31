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
package org.apereo.portal.persondir.dao.jpa;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.sql.DataSource;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.persondir.LocalAccountPersonAttributeDao;
import org.apereo.portal.persondir.UserTablePersonAttributeDao;
import org.apereo.portal.persondir.support.FailureNotingMergingPersonAttributeDao;
import org.apereo.portal.portlets.groupadmin.GroupAdministrationHelper;
import org.apereo.portal.portlets.groupadmin.GroupForm;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.utils.ReadAhead;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.apereo.services.persondir.support.StubPersonAttributeDao;
import org.apereo.services.persondir.support.jdbc.SingleRowJdbcPersonAttributeDao;
import org.apereo.services.persondir.support.merger.NoncollidingAttributeAdder;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** People read together have the same attributes as the same people read one by one. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class ReadAheadPeopleTest extends BasePortalJpaDaoTest {

    private static final Set<String> USERNAME_ATTRIBUTES =
            Set.of("username", "uid", "user.login.id");

    @Autowired private ILocalAccountDao localAccountDao;

    @Autowired
    @Qualifier("PortalDb")
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private Statistics statistics;
    private IPersonAttributeDao people;
    private int otherSourceAsked;

    @BeforeEach
    public void createPeople() throws Exception {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE UP_USER (USER_ID INTEGER, USER_NAME VARCHAR(100))");
        executeInTransaction(
                () -> {
                    account("both", "displayName", "Both Tables");
                    account("names", "givenName", "Given", "sn", "Family");
                    account("lists", "mail", "a@x,b@x,c@x", "phone", "1,2", "sn", "Lists");
                    account("Upper", "sn", "Case");
                    localAccountDao.createPerson("bare"); // Has no attribute
                    final ILocalAccountPerson partly = localAccountDao.createPerson("partly");
                    partly.setAttribute("sn", "Partly");
                    partly.setAttribute("empty", Collections.emptyList());
                    localAccountDao.updateAccount(partly);
                    return null;
                });
        for (final String name : List.of("both", "lists", "bare", "tableOnly", "Upper")) {
            jdbc.update("INSERT INTO UP_USER VALUES (1, ?)", name);
        }
        statistics =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactory.class)
                        .getStatistics();
        people = people();
    }

    @AfterEach
    public void dropTable() {
        statistics.setStatisticsEnabled(false);
        jdbc.execute("DROP TABLE UP_USER");
        // The clean-up of all tests deletes the attributes first, and the cached accounts need them
        executeInTransaction(
                () -> {
                    localAccountDao.getAllAccounts().forEach(localAccountDao::deleteAccount);
                    return null;
                });
    }

    @Test
    public void eachPersonIsTheSameAsReadAlone() throws Exception {
        final List<String> names =
                List.of(
                        "both",
                        "names",
                        "lists",
                        "Upper",
                        "upper",
                        "bare",
                        "partly",
                        "tableOnly",
                        "otherSource",
                        "nobody",
                        "with space",
                        "");

        final Map<String, Object> alone = readAll(names, false);
        final Map<String, Object> together = readAll(names, true);

        assertEquals(alone, together);
        assertEquals("Given Family", attribute(together, "names", "displayName"));
        assertEquals(List.of("a@x", "b@x", "c@x"), attributes(together, "lists").get("mail"));
        assertEquals("tableOnly", attribute(together, "tableOnly", "uid"));
        assertEquals("Elsewhere", attribute(together, "otherSource", "displayName"));
        assertEquals("null", String.valueOf(together.get("nobody")));
        assertEquals("Case", attribute(together, "Upper", "sn"));
        if (findsNamesInAnyCase()) {
            assertEquals(together.get("Upper"), together.get("upper"), "The account");
        } else {
            assertNull(together.get("upper"));
        }
    }

    /** MariaDB, MySQL and SQL Server find "Upper" for "upper". The others don't. */
    private boolean findsNamesInAnyCase() {
        return jdbc.queryForObject(
                        "SELECT COUNT(*) FROM UP_USER WHERE USER_NAME = 'upper'", Integer.class)
                > 0;
    }

    @Test
    public void readsManyPeopleWithFewStatements() throws Exception {
        final List<String> names = new ArrayList<>();
        executeInTransaction(
                () -> {
                    for (int i = 0; i < 300; i++) {
                        account("many" + i, "givenName", "G" + i, "sn", "S" + i);
                        names.add("many" + i);
                    }
                    return null;
                });
        names.add("nobody");
        final Map<String, Object> alone = readAll(names, false);
        final long statementsAlone = statistics.getPrepareStatementCount();

        assertEquals(alone, readAll(names, true));

        assertTrue(statementsAlone > 300, "alone: " + statementsAlone);
        assertEquals(2, statistics.getPrepareStatementCount(), "Attributes, then accounts");
        assertEquals(names.size(), otherSourceAsked, "As often as alone");
    }

    /** The page of a group reads its members through this form. */
    @Test
    public void theFormOfAGroupReadsItsMembersTogether() throws Exception {
        final Set<IGroupMember> members = new LinkedHashSet<>();
        executeInTransaction(
                () -> {
                    for (int i = 0; i < 300; i++) {
                        account("many" + i, "displayName", "Name " + i);
                        final IGroupMember member = mock(IGroupMember.class);
                        when(member.getKey()).thenReturn("many" + i);
                        members.add(member);
                    }
                    return null;
                });
        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getChildren()).thenReturn(members);
        final IGroupListHelper listHelper = mock(IGroupListHelper.class);
        when(listHelper.getEntityType(group)).thenReturn(EntityEnum.GROUP);
        when(listHelper.getEntity(any(IGroupMember.class)))
                .thenAnswer(
                        call -> {
                            final String key = call.<IGroupMember>getArgument(0).getKey();
                            final JsonEntityBean bean = new JsonEntityBean();
                            bean.setId(key);
                            bean.setName(
                                    (String)
                                            people.getPerson(key, null)
                                                    .getAttributeValue("displayName"));
                            return bean;
                        });
        final GroupAdministrationHelper helper = new GroupAdministrationHelper();
        helper.setGroupListHelper(listHelper);
        forgetCachedPeople();

        final GroupForm form;
        try (MockedStatic<GroupService> groups = mockStatic(GroupService.class)) {
            groups.when(() -> GroupService.findGroup("local.1")).thenReturn(group);
            form = execute(() -> helper.getGroupForm("local.1"));
        }

        assertEquals(300, form.getMembers().size());
        assertEquals("Name 299", form.getMembers().get(299).getName());
        assertEquals(2, statistics.getPrepareStatementCount(), "Attributes, then accounts");
    }

    /** Later requests get the accounts that the batch put into the second-level cache. */
    @Test
    public void theBatchLeavesWholeAccountsInTheCache() throws Exception {
        final long lists = execute(() -> localAccountDao.getPerson("lists").getId());
        final long partly = execute(() -> localAccountDao.getPerson("partly").getId());
        readAll(List.of("lists", "partly"), true);
        statistics.clear();

        final Map<String, List<Object>> attributes =
                execute(() -> localAccountDao.getPerson(lists).getAttributes());
        assertEquals(Set.of("mail", "phone", "sn"), attributes.keySet());
        assertEquals(List.of("a@x", "b@x", "c@x"), attributes.get("mail"));
        assertEquals(List.of("1", "2"), attributes.get("phone"));
        assertEquals(
                Set.of("sn", "empty"),
                execute(() -> localAccountDao.getPerson(partly).getAttributes().keySet()));
        // An attribute with several values is there once
        assertEquals(
                3,
                (int)
                        execute(
                                () ->
                                        ((Collection<?>)
                                                        ReflectionTestUtils.getField(
                                                                localAccountDao.getPerson(lists),
                                                                "attributes"))
                                                .size()));
        assertEquals(0, statistics.getPrepareStatementCount(), "From the cache");
    }

    private void account(String name, String... attributes) {
        final ILocalAccountPerson person = localAccountDao.createPerson(name);
        for (int i = 0; i < attributes.length; i += 2) {
            person.setAttribute(attributes[i], attributes[i + 1].split(","));
        }
        localAccountDao.updateAccount(person);
    }

    private void forgetCachedPeople() {
        getEntityManager().getEntityManagerFactory().getCache().evictAll();
        getEntityManager()
                .getEntityManagerFactory()
                .unwrap(SessionFactory.class)
                .getCache()
                .evictAllRegions();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
    }

    /** Each person by name, with the attributes in the order of their names. */
    private Map<String, Object> readAll(List<String> names, boolean ahead) throws Exception {
        forgetCachedPeople();
        otherSourceAsked = 0;
        return execute(
                () -> {
                    final Map<String, Object> result = new LinkedHashMap<>();
                    final ReadAhead readAhead = ahead ? ReadAhead.of(names) : null;
                    try {
                        for (final String name : names) {
                            final IPersonAttributes person = people.getPerson(name, null);
                            result.put(
                                    name,
                                    person == null
                                            ? null
                                            : List.of(
                                                    person.getName(),
                                                    new TreeMap<>(person.getAttributes())));
                        }
                    } finally {
                        if (readAhead != null) {
                            readAhead.close();
                        }
                    }
                    return result;
                });
    }

    /** The session of the request must not answer with the account that it read before. */
    @Test
    public void aChangeByAnotherThreadIsSeen() throws Exception {
        assertEquals("New", familyNameAfterAChange(false));
        assertEquals("Newer", familyNameAfterAChange(true));
    }

    private Object familyNameAfterAChange(boolean ahead) throws Exception {
        final String newName = ahead ? "Newer" : "New";
        return execute(
                () -> {
                    final ReadAhead readAhead =
                            ahead ? ReadAhead.of(List.of("both", "names")) : null;
                    try {
                        people.getPerson("both", null);
                        final Thread other =
                                new Thread(
                                        () ->
                                                executeInTransaction(
                                                        () -> changeFamilyName("names", newName)));
                        other.start();
                        other.join();
                        ReadAhead.changed();
                        return people.getPerson("names", null).getAttributeValue("sn");
                    } finally {
                        if (readAhead != null) {
                            readAhead.close();
                        }
                    }
                });
    }

    private ILocalAccountPerson changeFamilyName(String username, String newName) {
        final ILocalAccountPerson account = localAccountDao.getPerson(username);
        account.setAttribute("sn", newName);
        return localAccountDao.updateAccount(account);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<Object>> attributes(Map<String, Object> people, String name) {
        return (Map<String, List<Object>>) ((List<Object>) people.get(name)).get(1);
    }

    private static Object attribute(Map<String, Object> people, String name, String attribute) {
        return attributes(people, name).get(attribute).get(0);
    }

    /**
     * The sources of PersonDirectoryConfiguration, and one that answers for one person at a time
     */
    private IPersonAttributeDao people() {
        final SimpleUsernameAttributeProvider usernames = new SimpleUsernameAttributeProvider();
        usernames.setUsernameAttribute("username");

        final LocalAccountPersonAttributeDao accounts = new LocalAccountPersonAttributeDao();
        accounts.setLocalAccountDao(localAccountDao);
        accounts.setUsernameAttributeProvider(usernames);
        accounts.setQueryAttributeMapping(Map.of("username", "username"));
        accounts.setResultAttributeMapping(Map.of("username", USERNAME_ATTRIBUTES));

        final SingleRowJdbcPersonAttributeDao table =
                new SingleRowJdbcPersonAttributeDao(
                        dataSource, "SELECT USER_NAME FROM UP_USER WHERE {0}");
        table.setUsernameAttributeProvider(usernames);
        table.setQueryAttributeMapping(Map.of("username", "USER_NAME"));
        table.setResultAttributeMapping(Map.of("USER_NAME", USERNAME_ATTRIBUTES));
        final UserTablePersonAttributeDao tableAhead =
                new UserTablePersonAttributeDao(table, dataSource, USERNAME_ATTRIBUTES);
        tableAhead.setUsernameAttributeProvider(usernames);

        final StubPersonAttributeDao other =
                new StubPersonAttributeDao() {
                    @Override
                    public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
                            Map<String, List<Object>> query,
                            org.apereo.services.persondir.IPersonAttributeDaoFilter filter) {
                        otherSourceAsked++;
                        final boolean known = List.of("otherSource").equals(query.get("username"));
                        return known
                                ? super.getPeopleWithMultivaluedAttributes(query, filter)
                                : null;
                    }
                };
        other.setBackingMap(
                Map.of("username", List.of("otherSource"), "displayName", List.of("Elsewhere")));

        final FailureNotingMergingPersonAttributeDao merging =
                new FailureNotingMergingPersonAttributeDao();
        merging.setUsernameAttributeProvider(usernames);
        merging.setMerger(new NoncollidingAttributeAdder());
        merging.setPersonAttributeDaos(List.of(accounts, tableAhead, other));
        return merging;
    }
}
