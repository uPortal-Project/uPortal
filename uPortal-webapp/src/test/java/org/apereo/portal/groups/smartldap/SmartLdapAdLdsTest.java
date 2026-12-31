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
package org.apereo.portal.groups.smartldap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.naming.NameAlreadyBoundException;
import javax.naming.NamingException;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.DirContext;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.ldap.SizeLimitExceededException;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.ldap.query.LdapQueryBuilder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Runs SmartLDAP with its default settings against AD LDS, which has the search limits and the
 * attributes of Active Directory. The workflow adlds.yml starts one and gives its address. Without
 * it, these tests are skipped.
 */
public class SmartLdapAdLdsTest {

    private static final String URL = System.getenv("ADLDS_URL");
    private static final String BASE = "DC=example,DC=edu";

    /** More than one answer has (MaxPageSize is 1000) */
    private static final int GROUPS = 1200;

    /** More than one attribute shows (1500) */
    private static final int MEMBERS = 1600;

    private static LdapContextSource source;

    private GenericApplicationContext context;
    private MockedStatic<ApplicationContextLocator> applicationContext;
    private MockedStatic<EntityTypesLocator> entityTypes;
    private IPersonAttributeDao personAttributeDao;

    @BeforeAll
    public static void createEntries() throws NamingException {
        Assumptions.assumeTrue(URL != null);
        source = new LdapContextSource();
        source.setUrl(URL);
        source.setBase(BASE);
        source.setUserDn(System.getenv("ADLDS_USER"));
        source.setPassword(System.getenv("ADLDS_PASSWORD"));
        source.afterPropertiesSet();

        final DirContext directory = source.getReadWriteContext();
        try {
            for (String unit : Arrays.asList("people", "groups", "more")) {
                add(directory, "OU=" + unit, "organizationalUnit");
            }
            final String[] everybody = new String[MEMBERS];
            for (int i = 0; i < MEMBERS; i++) {
                add(directory, "CN=person" + i + ",OU=people", "inetOrgPerson", "uid", "p" + i);
                everybody[i] = personDn(i);
            }
            for (int i = 0; i < GROUPS; i++) {
                addGroup(directory, "CN=group" + i + ",OU=groups", personDn(i));
            }
            addGroup(directory, "CN=Everybody,OU=groups", everybody);
            addGroup(directory, "CN=Outer,OU=groups", key("group7"));
            addGroup(directory, "CN=Elsewhere,OU=more", personDn(3));
            addGroup(directory, "CN=Parent,OU=groups", "CN=Elsewhere,OU=more," + BASE);
        } finally {
            directory.close();
        }
    }

    private static void addGroup(DirContext directory, String name, String... members)
            throws NamingException {
        // A global security group
        add(directory, name, "group", "groupType", "-2147483646", "member", members);
    }

    private static void add(DirContext directory, String name, String type, Object... attributes)
            throws NamingException {
        final Attributes entry = new BasicAttributes(true);
        entry.put("objectClass", type);
        for (int i = 0; i < attributes.length; i += 2) {
            final BasicAttribute attribute = new BasicAttribute((String) attributes[i]);
            if (attributes[i + 1] instanceof String[]) {
                Arrays.asList((String[]) attributes[i + 1]).forEach(attribute::add);
            } else {
                attribute.add(attributes[i + 1]);
            }
            entry.put(attribute);
        }
        try {
            directory.createSubcontext(name, entry).close();
        } catch (NameAlreadyBoundException e) {
            // From an earlier run on the same instance
        }
    }

    @BeforeEach
    public void setUp() {
        context = new GenericApplicationContext();
        context.getBeanFactory().registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        context.refresh();
        applicationContext = mockStatic(ApplicationContextLocator.class);
        applicationContext
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(IPerson.class)).thenReturn(Integer.valueOf(1));
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);
        personAttributeDao = mock(IPersonAttributeDao.class);
    }

    @AfterEach
    public void tearDown() {
        entityTypes.close();
        applicationContext.close();
        context.close();
    }

    /** The other tests only prove something if the directory has these limits. */
    @Test
    public void theDirectoryHasTheLimitsOfActiveDirectory() {
        final LdapTemplate template = new LdapTemplate(source);
        template.setIgnoreSizeLimitExceededException(false);
        assertThrows(
                SizeLimitExceededException.class,
                () ->
                        template.search(
                                "OU=groups",
                                "(objectCategory=group)",
                                (AttributesMapper<Object>) entry -> entry));

        final List<String> names =
                Collections.list(
                        template.lookup(
                                        "CN=Everybody,OU=groups",
                                        (AttributesMapper<Attributes>) entry -> entry)
                                .getIDs());
        assertTrue(names.contains("member;range=0-1499"), names.toString());
    }

    @Test
    public void allGroupsAndAllTheirMembersAreRead() {
        final SmartLdapGroupStore store = store();
        store.setDisplayPersonMembers(true);
        build(store);

        for (int i = 0; i < GROUPS; i++) {
            assertNotNull(store.find(key("group" + i)), "group" + i);
        }
        final Set<Object> people = new HashSet<>();
        store.findEntitiesForGroup(store.find(key("Everybody"))).forEachRemaining(people::add);
        assertEquals(MEMBERS, people.size());
    }

    @Test
    public void aGroupInAGroupIsFoundByItsDistinguishedName() {
        final SmartLdapGroupStore store = store();
        build(store);

        assertEquals(
                Collections.singletonList(key("group7")),
                Arrays.asList(store.findMemberGroupKeys(store.find(key("Outer")))));
        assertTrue(parents(store, store.find(key("group7"))).contains(key("Outer")));
    }

    @Test
    public void aPersonsGroupsComeFromMemberOf() {
        final SmartLdapGroupStore store = store();
        build(store);
        final List<Object> memberOf = memberOf("p7");
        assertEquals(2, memberOf.size(), memberOf.toString());

        final Set<String> expected =
                new HashSet<>(Arrays.asList(key("group7"), key("Everybody"), key("Outer")));
        person("p7", memberOf);
        assertEquals(expected, groupsOf(store, "p7"));

        // as another source of attributes may spell the DNs
        person("p7", Arrays.asList(lower(memberOf.get(0)), lower(memberOf.get(1))));
        assertEquals(expected, groupsOf(store, "p7"));
    }

    @Test
    public void aPersonsGroupsComeFromTheMembersOfTheGroups() {
        final SmartLdapGroupStore store = store();
        store.setPersonGroupsFrom("members");
        store.setPersonFilter("(uid={0})");
        build(store);

        // 1550 is not in the first answer about the members of Everybody
        assertEquals(Collections.singleton(key("Everybody")), groupsOf(store, "p1550"));
        assertEquals(
                new HashSet<>(Arrays.asList(key("group7"), key("Everybody"), key("Outer"))),
                groupsOf(store, "p7"));
        assertTrue(groupsOf(store, "nobody").isEmpty());
    }

    @Test
    public void memberGroupsOutsideTheBaseAreRead() {
        final String elsewhere = "CN=Elsewhere,OU=more," + BASE;
        final SmartLdapGroupStore store = store();
        build(store);
        assertEquals(0, store.findMemberGroupKeys(store.find(key("Parent"))).length);

        store.setResolveMemberGroups(true);
        store.setResolveDn("ou=more");
        build(store);

        assertEquals(
                Collections.singletonList(elsewhere),
                Arrays.asList(store.findMemberGroupKeys(store.find(key("Parent")))));
        person("p3", memberOf("p3"));
        assertTrue(groupsOf(store, "p3").contains(elsewhere));
        assertTrue(groupsOf(store, "p3").contains(key("Parent")));
        assertFalse(groupsOf(store, "p3").contains(key("Outer")));
    }

    private static String key(String cn) {
        return "CN=" + cn + ",OU=groups," + BASE;
    }

    private static String personDn(int i) {
        return "CN=person" + i + ",OU=people," + BASE;
    }

    private static Object lower(Object dn) {
        return dn.toString().toLowerCase(java.util.Locale.ROOT).replace(",", ", ");
    }

    /** With the defaults of groupsContext.xml, except for the base */
    private SmartLdapGroupStore store() {
        final SimpleAttributesMapper mapper = new SimpleAttributesMapper();
        mapper.setKeyAttributeName("distinguishedName");
        mapper.setGroupNameAttributeName("cn");
        mapper.setMembershipAttributeName("member");
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(source);
        store.setBaseGroupDn("OU=groups");
        store.setFilter("(objectCategory=group)");
        store.setAttributesMapper(mapper);
        store.setMemberOfAttributeName("memberOf");
        ReflectionTestUtils.setField(store, "personAttributeDao", personAttributeDao);
        return store;
    }

    /** Builds the tree on this thread, where the application-context stand-in applies. */
    private static void build(SmartLdapGroupStore store) {
        final Object tree = ReflectionTestUtils.invokeMethod(store, "buildGroupsTree");
        ReflectionTestUtils.setField(store, "groupsTree", tree);
        ReflectionTestUtils.setField(
                store, "lastTreeRefreshTime", Long.valueOf(System.currentTimeMillis()));
    }

    /** What the directory has in the entry of the person */
    private static List<Object> memberOf(String uid) {
        return new LdapTemplate(source)
                .search(
                        LdapQueryBuilder.query().attributes("memberOf").where("uid").is(uid),
                        (AttributesMapper<List<Object>>)
                                entry ->
                                        Collections.<Object>list(
                                                (java.util.Enumeration<Object>)
                                                        entry.get("memberOf").getAll()))
                .get(0);
    }

    private void person(String username, List<Object> memberOf) {
        final Map<String, List<Object>> values = new HashMap<>();
        values.put("username", Collections.singletonList(username));
        values.put("memberOf", memberOf);
        final IPersonAttributes attributes = mock(IPersonAttributes.class);
        when(attributes.getAttributes()).thenReturn(values);
        when(attributes.getAttributeValues("memberOf")).thenReturn(memberOf);
        when(personAttributeDao.getPerson(eq(username), any())).thenReturn(attributes);
    }

    private static Set<String> groupsOf(SmartLdapGroupStore store, String username) {
        return parents(store, new EntityImpl(username, IPerson.class));
    }

    /** The keys of all groups that it is in, without the root group */
    private static Set<String> parents(SmartLdapGroupStore store, IGroupMember member) {
        final Set<String> keys = new HashSet<>();
        store.findParentGroups(member)
                .forEachRemaining(group -> keys.add(((IEntityGroup) group).getLocalKey()));
        keys.remove(SmartLdapGroupStore.ROOT_KEY);
        return keys;
    }
}
