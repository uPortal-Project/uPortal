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
package org.apereo.portal.groups.pags.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import javax.naming.Name;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.pags.dao.jpa.PagsGroupService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;

/** The caches of {@link EntityPersonAttributesGroupStore}, reached through Spring's cache API. */
public class EntityPersonAttributesGroupStoreCacheTest {

    private static final String PREFIX =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.";

    private MockedStatic<ApplicationContextLocator> contextLocator;
    private CacheManager cacheManager;
    private IPersonAttributesGroupDefinitionDao dao;
    private EntityPersonAttributesGroupStore store;

    @Before
    public void setUp() {
        cacheManager =
                new ConcurrentMapCacheManager(
                        PREFIX + "entityGroup", PREFIX + "pagsGroup", PREFIX + "membership");
        dao = mock(IPersonAttributesGroupDefinitionDao.class);
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
        when(context.getBean(
                        "personAttributesGroupDefinitionDao",
                        IPersonAttributesGroupDefinitionDao.class))
                .thenReturn(dao);
        contextLocator = mockStatic(ApplicationContextLocator.class);
        contextLocator.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);
        store = new EntityPersonAttributesGroupStore();
    }

    @After
    public void tearDown() {
        contextLocator.close();
    }

    @Test
    public void membershipDecisionIsCachedPerGroupAndMember() {
        final IPersonAttributesGroupDefinition child = definition("Child");
        final IPersonAttributesGroupDefinition parent = definition("Parent");
        when(parent.getMembers()).thenReturn(Collections.singleton(child));
        when(dao.getPersonAttributesGroupDefinitionByName("Parent"))
                .thenReturn(Collections.singleton(parent));

        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getName()).thenReturn("Parent");
        when(group.getEntityIdentifier())
                .thenReturn(new EntityIdentifier("pags.Parent", IEntityGroup.class));
        final IEntityGroup member = pagsGroup("Child");

        assertTrue(store.contains(group, member));
        assertTrue(store.contains(group, member));

        // The second answer came from the membership cache, without reading the definition again
        verify(dao, times(1)).getPersonAttributesGroupDefinitionByName("Parent");
        assertEquals(
                Boolean.TRUE,
                cacheManager
                        .getCache(PREFIX + "membership")
                        .get(
                                new MembershipCacheKey(
                                        group.getEntityIdentifier(),
                                        member.getUnderlyingEntityIdentifier()),
                                Boolean.class));
        assertNotNull(cacheManager.getCache(PREFIX + "pagsGroup").get("Parent"));
    }

    @Test(expected = IllegalStateException.class)
    public void missingCacheFailsFast() {
        cacheManager = new ConcurrentMapCacheManager(PREFIX + "entityGroup", PREFIX + "pagsGroup");
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
        contextLocator.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);
        new EntityPersonAttributesGroupStore();
    }

    private static IPersonAttributesGroupDefinition definition(String name) {
        final IPersonAttributesGroupDefinition definition =
                mock(IPersonAttributesGroupDefinition.class);
        when(definition.getName()).thenReturn(name);
        return definition;
    }

    private static IEntityGroup pagsGroup(String key) {
        final IEntityGroup member = mock(IEntityGroup.class);
        final Name serviceName = mock(Name.class);
        when(serviceName.toString()).thenReturn(PagsGroupService.SERVICE_NAME_PAGS);
        when(member.getLeafType()).thenReturn((Class) IPerson.class);
        when(member.isGroup()).thenReturn(true);
        when(member.getServiceName()).thenReturn(serviceName);
        when(member.getLocalKey()).thenReturn(key);
        when(member.getKey()).thenReturn("pags." + key);
        when(member.getUnderlyingEntityIdentifier())
                .thenReturn(new EntityIdentifier(key, IEntityGroup.class));
        return member;
    }
}
