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

import static org.junit.Assert.assertArrayEquals;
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
import com.unboundid.ldap.listener.interceptor.InMemoryInterceptedSearchRequest;
import com.unboundid.ldap.listener.interceptor.InMemoryOperationInterceptor;
import com.unboundid.ldap.sdk.LDAPException;
import com.unboundid.ldap.sdk.ResultCode;
import com.unboundid.ldap.sdk.SearchRequest;
import com.unboundid.ldap.sdk.controls.SimplePagedResultsControl;
import java.util.List;
import java.util.stream.Collectors;
import javax.naming.ldap.LdapContext;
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
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.ldap.pool.factory.PoolingContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Which groups SmartLDAP has if the directory limits the entries of one answer. */
public class SmartLdapSizeLimitTest {

    private static final String BASE = "ou=groups,dc=example,dc=edu";
    private static final int GROUPS = 1300;
    private static final int LIMIT = 600;

    /** What the directory does with a search in pages. */
    private enum Paging {
        WORKS,
        IGNORED,
        REFUSED,
        /** The size limit is for all pages together */
        LIMITED
    }

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(SmartLdapSearch.class);
    private Object applicationContextBefore;
    private Object entityTypesBefore;
    private InMemoryDirectoryServer directory;
    private LdapContextSource source;
    private volatile Paging paging = Paging.WORKS;
    private volatile int limit = LIMIT;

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

    @Before
    public void startDirectory() throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.addInMemoryOperationInterceptor(new SizeLimit());
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: " + BASE, "objectClass: organizationalUnit", "ou: groups");
        for (int i = 0; i < GROUPS; i++) {
            directory.add(
                    "dn: cn=group" + i + "," + BASE,
                    "objectClass: groupOfNames",
                    "cn: group" + i,
                    "groupKey: cn=group" + i + "," + BASE);
        }
        directory.startListening();
        source = new LdapContextSource();
        source.setUrl("ldap://localhost:" + directory.getListenPort());
        source.setAnonymousReadOnly(true);
        source.afterPropertiesSet();

        log.start();
        logger.addAppender(log);
    }

    @After
    public void stop() {
        logger.detachAppender(log);
        directory.shutDown(true);
        ReflectionTestUtils.setField(
                ApplicationContextLocator.class, "locatorInstance", applicationContextBefore);
        ReflectionTestUtils.setField(
                EntityTypesLocator.class, "locatorInstance", entityTypesBefore);
    }

    @Test
    public void allGroupsAreReadInPages() {
        assertEquals(GROUPS, groups(source));
        assertTrue(warnings().toString(), warnings().isEmpty());
    }

    @Test
    public void aDirectoryWithoutPagesGivesAllGroupsAtOnce() {
        limit = 0;
        for (Paging without : new Paging[] {Paging.IGNORED, Paging.REFUSED}) {
            paging = without;
            assertEquals(without.toString(), GROUPS, groups(source));
        }
        assertTrue(warnings().toString(), warnings().isEmpty());
    }

    /** As before, but the log says so. */
    @Test
    public void theGroupsUpToTheLimitAreUsedWithAWarning() {
        for (Paging without : new Paging[] {Paging.IGNORED, Paging.REFUSED, Paging.LIMITED}) {
            paging = without;
            log.list.clear();
            assertEquals(without.toString(), LIMIT, groups(source));
            assertEquals(without.toString(), 1, warnings().size());
            assertTrue(
                    warnings().get(0),
                    warnings().get(0).contains("stopped at its size limit after 600 groups"));
        }
    }

    @Test
    public void aPooledConnectionAsksForNoPagesAfterwards() throws Exception {
        final PoolingContextSource pool = new PoolingContextSource();
        pool.setContextSource(source);
        pool.setMaxActive(1);
        pool.setMaxWait(100);
        final LdapContext fresh = (LdapContext) source.getReadOnlyContext();
        for (Paging each : Paging.values()) {
            paging = each;
            groups(pool);
            assertEquals(each.toString(), 0, pool.getNumActive());
            final LdapContext used = (LdapContext) pool.getReadOnlyContext();
            assertArrayEquals(
                    each.toString(), fresh.getRequestControls(), used.getRequestControls());
            used.close();
        }
        fresh.close();
        paging = Paging.WORKS;
        assertEquals(GROUPS, groups(pool));
        pool.destroy();
    }

    /** Builds the tree and counts its groups. */
    private static int groups(ContextSource source) {
        final SimpleAttributesMapper mapper = new SimpleAttributesMapper();
        mapper.setKeyAttributeName("groupKey");
        mapper.setGroupNameAttributeName("cn");
        mapper.setMembershipAttributeName("member");
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(source);
        store.setBaseGroupDn(BASE);
        store.setFilter("(objectClass=groupOfNames)");
        store.setAttributesMapper(mapper);
        ReflectionTestUtils.setField(
                store, "groupsTree", ReflectionTestUtils.invokeMethod(store, "buildGroupsTree"));
        ReflectionTestUtils.setField(store, "lastTreeRefreshTime", System.currentTimeMillis());
        return store.searchForGroups(
                        "group", IGroupConstants.SearchMethod.STARTS_WITH, IPerson.class)
                .length;
    }

    private List<String> warnings() {
        return log.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.toList());
    }

    private final class SizeLimit extends InMemoryOperationInterceptor {
        @Override
        public void processSearchRequest(InMemoryInterceptedSearchRequest intercepted)
                throws LDAPException {
            final SearchRequest request = intercepted.getRequest().duplicate();
            final SimplePagedResultsControl page =
                    page(request.getControl(SimplePagedResultsControl.PAGED_RESULTS_OID));
            if (page != null && paging == Paging.REFUSED) {
                throw new LDAPException(ResultCode.UNWILLING_TO_PERFORM, "No pages");
            }
            if (page != null && paging == Paging.LIMITED && page.getCookie().getValueLength() > 0) {
                throw new LDAPException(ResultCode.SIZE_LIMIT_EXCEEDED);
            }
            if (paging == Paging.IGNORED) {
                request.setControls();
            }
            if (page == null || paging == Paging.IGNORED) {
                request.setSizeLimit(limit);
            }
            intercepted.setRequest(request);
        }

        private SimplePagedResultsControl page(com.unboundid.ldap.sdk.Control control)
                throws LDAPException {
            return control == null
                    ? null
                    : new SimplePagedResultsControl(
                            control.getOID(), control.isCritical(), control.getValue());
        }
    }
}
