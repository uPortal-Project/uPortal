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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import com.unboundid.ldap.listener.interceptor.InMemoryInterceptedSearchEntry;
import com.unboundid.ldap.listener.interceptor.InMemoryInterceptedSearchRequest;
import com.unboundid.ldap.listener.interceptor.InMemoryOperationInterceptor;
import com.unboundid.ldap.sdk.Attribute;
import com.unboundid.ldap.sdk.Entry;
import com.unboundid.ldap.sdk.SearchRequest;
import com.unboundid.ldap.sdk.SearchResultEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.sf.ehcache.CacheManager;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.IGroupConstants;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.ldap.pool.factory.PoolingContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Which members a group has if the directory limits the values of an attribute. */
public class SmartLdapLargeGroupTest {

    private static final String BASE = "ou=groups,dc=example,dc=edu";
    private static final int LIMIT = 1500;

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RangedAttributesMapper.class);
    private Object applicationContextBefore;
    private Object entityTypesBefore;
    private InMemoryDirectoryServer directory;
    private PoolingContextSource pool;
    private volatile boolean restIsMissing;

    /** A group needs these two. */
    @Before
    public void setLocators() throws Exception {
        applicationContextBefore =
                ReflectionTestUtils.getField(ApplicationContextLocator.class, "locatorInstance");
        entityTypesBefore =
                ReflectionTestUtils.getField(EntityTypesLocator.class, "locatorInstance");
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean("cacheManager", CacheManager.class))
                .thenReturn(mock(CacheManager.class));
        new ApplicationContextLocator(context).afterPropertiesSet();
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        new EntityTypesLocator(types).afterPropertiesSet();
    }

    /** The first and the last of the 4000 members of the large group are groups. */
    @Before
    public void startDirectory() throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addInMemoryOperationInterceptor(new RangesOfMembers());
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: " + BASE, "objectClass: organizationalUnit", "ou: groups");
        final String[] members = new String[4000];
        for (int i = 0; i < members.length; i++) {
            members[i] = "uid=person" + i + ",ou=people,dc=example,dc=edu";
        }
        members[0] = key("first");
        members[members.length - 1] = key("last");
        addGroup("large", members);
        addGroup("first", key("person"));
        addGroup("last", key("person"));
        for (int i = 0; i < 1200; i++) {
            addGroup("small" + i, key("person"));
        }
        directory.startListening();
        final LdapContextSource source = new LdapContextSource();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.setBase("dc=example,dc=edu");
        source.setAnonymousReadOnly(true);
        source.afterPropertiesSet();
        pool = new PoolingContextSource();
        pool.setContextSource(source);

        log.start();
        logger.addAppender(log);
    }

    @After
    public void stop() throws Exception {
        logger.detachAppender(log);
        pool.destroy();
        directory.shutDown(true);
        ReflectionTestUtils.setField(
                ApplicationContextLocator.class, "locatorInstance", applicationContextBefore);
        ReflectionTestUtils.setField(
                EntityTypesLocator.class, "locatorInstance", entityTypesBefore);
    }

    @Test
    public void allMembersOfALargeGroupAreRead() {
        final SmartLdapGroupStore store = store();

        assertEquals(new HashSet<>(Arrays.asList(key("first"), key("last"))), memberGroups(store));
        assertEquals(3998, people(store));
        assertTrue(warnings().toString(), warnings().isEmpty());
        assertEquals(0, pool.getNumActive());
    }

    @Test
    public void theFirstMembersAreUsedWithAWarningIfTheRestIsMissing() {
        restIsMissing = true;

        final SmartLdapGroupStore store = store();

        assertEquals(new HashSet<>(Arrays.asList(key("first"))), memberGroups(store));
        assertEquals(LIMIT - 1, people(store));
        assertEquals(warnings().toString(), 1, warnings().size());
        assertTrue(
                warnings().get(0),
                warnings()
                        .get(0)
                        .contains("first 1500 values of 'member' of the group '" + key("large")));
        assertEquals(0, pool.getNumActive());
    }

    @Test
    public void theGroupsAfterALargeGroupAreRead() {
        assertEquals(
                1200,
                store().searchForGroups(
                                "small", IGroupConstants.SearchMethod.STARTS_WITH, IPerson.class)
                        .length);
    }

    private static String key(String cn) {
        return "cn=" + cn + "," + BASE;
    }

    private void addGroup(String cn, String... members) throws Exception {
        directory.add(
                new Entry(
                        key(cn),
                        new Attribute("objectClass", "group"),
                        new Attribute("cn", cn),
                        new Attribute("distinguishedName", key(cn)),
                        new Attribute("member", members)));
    }

    /** With a tree of the groups in the directory. */
    private SmartLdapGroupStore store() {
        final SimpleAttributesMapper mapper = new SimpleAttributesMapper();
        mapper.setKeyAttributeName("distinguishedName");
        mapper.setGroupNameAttributeName("cn");
        mapper.setMembershipAttributeName("member");
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(pool);
        store.setBaseGroupDn("ou=groups");
        store.setFilter("(objectClass=group)");
        store.setAttributesMapper(mapper);
        store.setDisplayPersonMembers(true);
        ReflectionTestUtils.setField(
                store, "groupsTree", ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
        ReflectionTestUtils.setField(store, "lastTreeRefreshTime", System.currentTimeMillis());
        return store;
    }

    private static Set<String> memberGroups(SmartLdapGroupStore store) {
        return new HashSet<>(Arrays.asList(store.findMemberGroupKeys(store.find(key("large")))));
    }

    private static int people(SmartLdapGroupStore store) {
        final List<Object> people = new ArrayList<>();
        store.findEntitiesForGroup(store.find(key("large"))).forEachRemaining(people::add);
        return people.size();
    }

    private List<String> warnings() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    /** Gives the members as Active Directory does. */
    private final class RangesOfMembers extends InMemoryOperationInterceptor {

        /** The first member that this search asks for */
        private int first;

        @Override
        public void processSearchRequest(InMemoryInterceptedSearchRequest intercepted) {
            final SearchRequest request = intercepted.getRequest().duplicate();
            first = 0;
            for (String attribute : request.getAttributeList()) {
                if (attribute.startsWith("member;range=")) {
                    first = Integer.parseInt(attribute.replaceAll("\\D", ""));
                    request.setAttributes("member");
                }
            }
            intercepted.setRequest(request);
        }

        @Override
        public void processSearchEntry(InMemoryInterceptedSearchEntry intercepted) {
            final Entry entry = intercepted.getSearchEntry().duplicate();
            final String[] members = entry.getAttributeValues("member");
            if (members == null || members.length <= LIMIT) {
                return;
            }
            // Active Directory gives the attribute without values too
            entry.setAttribute("member", new String[0]);
            if (first == 0 || !restIsMissing) {
                final int end = Math.min(first + LIMIT, members.length);
                final String last = end == members.length ? "*" : String.valueOf(end - 1);
                entry.addAttribute(
                        "member;range=" + first + "-" + last,
                        Arrays.copyOfRange(members, first, end));
            }
            intercepted.setSearchEntry(new SearchResultEntry(entry));
        }
    }
}
