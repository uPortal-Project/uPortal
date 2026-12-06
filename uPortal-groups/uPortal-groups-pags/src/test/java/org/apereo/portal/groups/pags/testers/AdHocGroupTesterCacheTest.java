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
package org.apereo.portal.groups.pags.testers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentMap;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.pags.dao.IPersonAttributesGroupTestDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.ApplicationContext;

/** The recursion guard of {@link AdHocGroupTester}, kept in a cache while a test runs. */
public class AdHocGroupTesterCacheTest {

    private static final String CACHE_NAME =
            "org.apereo.portal.groups.pags.testers.AdHocGroupTester";

    private MockedStatic<ApplicationContextLocator> contextLocator;
    private MockedStatic<GroupService> groupService;
    private CacheManager cacheManager;
    private IPerson person;
    private IEntity personMember;

    @Before
    public void setUp() {
        cacheManager = new ConcurrentMapCacheManager(CACHE_NAME);
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
        contextLocator = mockStatic(ApplicationContextLocator.class);
        contextLocator.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);

        final IEntityGroup group = mock(IEntityGroup.class);
        when(group.getName()).thenReturn("Students");
        person = mock(IPerson.class);
        when(person.getEntityIdentifier())
                .thenReturn(new EntityIdentifier("student", IPerson.class));
        when(person.getUserName()).thenReturn("student");
        personMember = mock(IEntity.class);

        groupService = mockStatic(GroupService.class);
        groupService
                .when(
                        () ->
                                GroupService.searchForGroups(
                                        "Students", SearchMethod.DISCRETE, IPerson.class))
                .thenReturn(
                        new EntityIdentifier[] {
                            new EntityIdentifier("local.5", IEntityGroup.class)
                        });
        groupService.when(() -> GroupService.findGroup("local.5")).thenReturn(group);
        groupService
                .when(() -> GroupService.getEntity("student", IPerson.class))
                .thenReturn(personMember);
    }

    @After
    public void tearDown() {
        groupService.close();
        contextLocator.close();
    }

    @Test
    public void recursiveTestReturnsFalseAndGuardIsRemovedAfterwards() {
        final AdHocGroupTester tester = new AdHocGroupTester(definition());
        final List<Boolean> innerResults = new ArrayList<>();
        when(personMember.isDeepMemberOf(any()))
                .thenAnswer(
                        invocation -> {
                            // The membership check calls the same test again for the same person
                            innerResults.add(tester.test(person));
                            return true;
                        });

        assertTrue(tester.test(person));
        assertEquals(1, innerResults.size());
        assertFalse("the recursive call stops at the guard", innerResults.get(0));
        assertTrue("the guard entry is removed", nativeCache().isEmpty());
    }

    @Test(expected = IllegalStateException.class)
    public void missingCacheFailsFast() {
        // A cache manager with a fixed list of names returns null for any other name
        cacheManager = new ConcurrentMapCacheManager("another.cache");
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(CacheManager.class)).thenReturn(cacheManager);
        contextLocator.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);
        new AdHocGroupTester(definition());
    }

    private ConcurrentMap<?, ?> nativeCache() {
        return (ConcurrentMap<?, ?>) cacheManager.getCache(CACHE_NAME).getNativeCache();
    }

    private static IPersonAttributesGroupTestDefinition definition() {
        final IPersonAttributesGroupTestDefinition definition =
                mock(IPersonAttributesGroupTestDefinition.class);
        when(definition.getAttributeName()).thenReturn(AdHocGroupTester.MEMBER_OF);
        when(definition.getTestValue()).thenReturn("Students");
        return definition;
    }
}
