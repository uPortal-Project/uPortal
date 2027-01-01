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
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.naming.CompositeName;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.SearchAttribute;
import net.sf.ehcache.config.Searchable;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.ICompositeGroupService;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IIndividualGroupService;
import org.apereo.portal.groups.LocalGroupsCacheAuthenticationListener;
import org.apereo.portal.groups.pags.dao.jpa.PagsGroupService;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupDefinitionImpl;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupTestDefinitionImpl;
import org.apereo.portal.groups.pags.dao.jpa.PersonAttributesGroupTestGroupDefinitionImpl;
import org.apereo.portal.groups.pags.testers.StringEqualsTester;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.services.IAuthenticationListener;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.spring.locator.PersonAttributeDaoLocator;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.AttributeNamedPersonImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * After a sign-in, the PAGS groups of the person come from the attributes that they have now, also
 * with another request under way.
 */
public class SignInDuringPagsTest {

    private static final String PARENTS = "org.apereo.portal.groups.GroupMemberImpl.parentGroups";
    private static final String CHILDREN = "org.apereo.portal.groups.EntityGroupImpl.children";
    private static final String STORED = "stored groups";
    private static final String STORE =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.";
    private static final EntityIdentifier AMY = new EntityIdentifier("amy", IPerson.class);

    private final ICompositeGroupService groups = mock(ICompositeGroupService.class);
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answer = new CountDownLatch(1);
    private final List<IAuthenticationListener> listeners = new ArrayList<>();
    private volatile String department = "Payroll";
    private volatile boolean slow;
    private CacheManager caches;
    private ApplicationContextLocator contextLocator;
    private EntityTypesLocator typesLocator;
    private PersonAttributeDaoLocator peopleLocator;

    @Before
    public void setUp() throws Exception {
        caches = CacheManager.newInstance(new Configuration().name("SignInDuringPagsTest"));
        for (String name :
                Arrays.asList(
                        PARENTS, CHILDREN, STORED, STORE + "entityGroup", STORE + "pagsGroup")) {
            caches.addCache(new Cache(name, 100, false, false, 300, 300));
        }
        final CacheConfiguration membership = new CacheConfiguration(STORE + "membership", 100);
        final Searchable searchable = new Searchable();
        membership.addSearchable(searchable);
        searchable.addSearchAttribute(
                new SearchAttribute()
                        .name("memberId")
                        .className(EhcacheMemberIdAttributeExtractor.class.getName()));
        caches.addCache(new Cache(membership));

        final PersonAttributesGroupDefinitionImpl payroll =
                new PersonAttributesGroupDefinitionImpl("Payroll", "");
        final PersonAttributesGroupTestGroupDefinitionImpl tests =
                new PersonAttributesGroupTestGroupDefinitionImpl(payroll);
        tests.setTests(
                Collections.singleton(
                        new PersonAttributesGroupTestDefinitionImpl(
                                tests, "dept", StringEqualsTester.class.getName(), "Payroll")));
        payroll.setTestGroups(Collections.singleton(tests));
        final IPersonAttributesGroupDefinitionDao dao =
                mock(IPersonAttributesGroupDefinitionDao.class);
        when(dao.getPersonAttributesGroupDefinitions())
                .thenAnswer(call -> new HashSet<>(Collections.singleton(payroll)));
        when(dao.getPersonAttributesGroupDefinitionByName(anyString()))
                .thenAnswer(call -> new HashSet<>(Collections.singleton(payroll)));
        final ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean("cacheManager", CacheManager.class)).thenReturn(caches);
        when(context.getBean(
                        "personAttributesGroupDefinitionDao",
                        IPersonAttributesGroupDefinitionDao.class))
                .thenReturn(dao);
        contextLocator = new ApplicationContextLocator(context);
        contextLocator.afterPropertiesSet();
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        typesLocator = new EntityTypesLocator(types);
        typesLocator.afterPropertiesSet();
        final IPersonAttributeDao people = mock(IPersonAttributeDao.class);
        when(people.getPerson(any(), any()))
                .thenAnswer(
                        call -> {
                            final List<Object> found = Collections.singletonList(department);
                            if (slow) {
                                slow = false;
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                            }
                            final Map<String, List<Object>> attributes = new HashMap<>();
                            attributes.put("username", Collections.singletonList("amy"));
                            attributes.put("dept", found);
                            return new AttributeNamedPersonImpl("username", attributes);
                        });
        peopleLocator = new PersonAttributeDaoLocator(people);
        peopleLocator.afterPropertiesSet();

        final EntityPersonAttributesGroupStore store = new EntityPersonAttributesGroupStore();
        final IIndividualGroupService pags = mock(IIndividualGroupService.class);
        when(pags.getServiceName())
                .thenReturn(new CompositeName(PagsGroupService.SERVICE_NAME_PAGS));
        when(groups.findParentGroups(any()))
                .thenAnswer(
                        call -> {
                            final List<IEntityGroup> found = new ArrayList<>();
                            store.findParentGroups(call.getArgument(0))
                                    .forEachRemaining(found::add);
                            found.forEach(group -> group.setLocalGroupService(pags));
                            return found.iterator();
                        });

        final LocalGroupsCacheAuthenticationListener local =
                new LocalGroupsCacheAuthenticationListener();
        local.setParentGroupsCache(caches.getCache(PARENTS));
        local.setChildrenCache(caches.getCache(CHILDREN));
        local.setStoredGroupsCache(caches.getCache(STORED));
        final PagsMembershipCacheAuthenticationListener memberships =
                new PagsMembershipCacheAuthenticationListener();
        ReflectionTestUtils.setField(
                memberships, "membershipCache", caches.getCache(STORE + "membership"));
        memberships.init();
        listeners.add(local);
        listeners.add(memberships);
        // As Spring does for the list in Authentication
        AnnotationAwareOrderComparator.sort(listeners);
    }

    @After
    public void tearDown() throws Exception {
        answer.countDown();
        peopleLocator.destroy();
        typesLocator.destroy();
        contextLocator.destroy();
        caches.shutdown();
    }

    private Integer countGroups() {
        try (MockedStatic<GroupService> service =
                mockStatic(GroupService.class, withSettings().mockMaker(MockMakers.INLINE))) {
            service.when(GroupService::getCompositeGroupService).thenReturn(groups);
            return new EntityImpl("amy", IPerson.class).getParentGroups().size();
        }
    }

    private FutureTask<Integer> askSlowly() throws InterruptedException {
        slow = true;
        final FutureTask<Integer> request = new FutureTask<>(this::countGroups);
        final Thread thread = new Thread(request);
        thread.setDaemon(true);
        thread.start();
        assertTrue(asked.await(30, TimeUnit.SECONDS));
        return request;
    }

    private IPerson amy() {
        final IPerson amy = mock(IPerson.class);
        when(amy.getEntityIdentifier()).thenReturn(AMY);
        return amy;
    }

    @Test
    public void aRequestThatEndsFirstStoresNothing() throws Exception {
        final FutureTask<Integer> other = askSlowly();
        department = "Library";
        listeners.forEach(listener -> listener.userAuthenticated(amy()));
        answer.countDown();

        assertEquals(Integer.valueOf(1), other.get());
        assertEquals(Integer.valueOf(0), countGroups());
    }

    @Test
    public void aRequestThatEndsLastStoresNothing() throws Exception {
        final FutureTask<Integer> other = askSlowly();
        department = "Library";
        listeners.forEach(listener -> listener.userAuthenticated(amy()));
        assertEquals(Integer.valueOf(0), countGroups());
        answer.countDown();
        other.get();

        // So that the memberships are asked for
        caches.getCache(PARENTS).removeAll();
        assertEquals(Integer.valueOf(0), countGroups());
    }

    @Test
    public void aRequestThatEndsDuringTheSignInStoresNothing() throws Exception {
        final FutureTask<Integer> other = askSlowly();
        department = "Library";
        listeners.get(0).userAuthenticated(amy());
        answer.countDown();
        other.get();
        listeners.get(1).userAuthenticated(amy());

        assertEquals(Integer.valueOf(0), countGroups());
    }

    @Test
    public void aRequestDuringTheSignInLeavesNothing() {
        assertEquals(Integer.valueOf(1), countGroups());
        department = "Library";
        for (IAuthenticationListener listener : listeners) {
            listener.userAuthenticated(amy());
            countGroups();
        }

        assertEquals(Integer.valueOf(0), countGroups());
    }
}
