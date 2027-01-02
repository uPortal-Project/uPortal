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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.naming.ldap.LdapContext;
import net.sf.ehcache.CacheManager;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityTestingGroupImpl;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.pool.factory.PoolingContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/** What the search for member groups does with the connections of a pool. */
public class SmartLdapConnectionsTest {

    private Object applicationContextBefore;
    private Object entityTypesBefore;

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

    @After
    public void resetLocators() {
        ReflectionTestUtils.setField(
                ApplicationContextLocator.class, "locatorInstance", applicationContextBefore);
        ReflectionTestUtils.setField(
                EntityTypesLocator.class, "locatorInstance", entityTypesBefore);
    }

    @Test
    public void theSearchForMemberGroupsKeepsNoConnection() throws Exception {
        final ContextSource directory = mock(ContextSource.class);
        when(directory.getReadWriteContext()).thenAnswer(call -> mock(LdapContext.class));
        final PoolingContextSource pool = new PoolingContextSource();
        pool.setContextSource(directory);
        pool.setMaxActive(2);
        pool.setMaxWait(100);
        final SmartLdapGroupStore store = new SmartLdapGroupStore();
        store.setLdapContext(pool);
        final List<String> members = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            members.add("uid=person" + i + ",ou=people,dc=example,dc=edu");
        }
        members.add("cn=teachers,ou=groups,dc=example,dc=edu");
        final LdapRecord staff =
                new LdapRecord(new EntityTestingGroupImpl("staff", IPerson.class), members);

        assertTrue(
                store.hasUndiscoveredChildrenWithinDn(
                        staff, "ou=groups,dc=example,dc=edu", Collections.singleton(staff)));

        assertEquals(0, pool.getNumActive());
        pool.destroy();
    }
}
