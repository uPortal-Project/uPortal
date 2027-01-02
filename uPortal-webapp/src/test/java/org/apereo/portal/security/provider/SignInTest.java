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
package org.apereo.portal.security.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Element;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.events.IPortalAuthEventFactory;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.LocalGroupsCacheAuthenticationListener;
import org.apereo.portal.groups.pags.dao.PagsMembershipCacheAuthenticationListener;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.properties.PropertiesManager;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionPolicy;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPrincipal;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.ThreadNamingRequestFilter;
import org.apereo.portal.services.AttributesCacheAuthenticationListener;
import org.apereo.portal.services.Authentication;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.services.IAuthenticationListener;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.cache.EhcacheManagerBeanConfigurer;
import org.apereo.portal.utils.cache.MapCacheProvider;
import org.apereo.portal.utils.cache.PersonDirectoryCacheKeyGenerator;
import org.apereo.portal.utils.cache.SpringCacheEventListenerFactory;
import org.apereo.portal.utils.cache.TagTrackingCacheEventListener;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.CachingPersonAttributeDaoImpl;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.cache.ehcache.EhCacheManagerFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * What a sign-in clears. Spring wires the sign-in and the portal's listeners as in the portal, over
 * the caches of ehcache-no-jgroups.xml. A site has listeners of its own.
 */
public class SignInTest {

    private static final String PARENTS = "org.apereo.portal.groups.GroupMemberImpl.parentGroups";
    private static final String DECISIONS =
            "org.apereo.portal.security.provider.AuthorizationImpl.PRINCIPAL_HAS_PERMISSION";
    private static final String MEMBERSHIPS =
            "org.apereo.portal.groups.pags.dao.EntityPersonAttributesGroupStore.membership";
    private static final EntityIdentifier AMY = new EntityIdentifier("amy", IPerson.class);

    @Rule public final Timeout perTest = Timeout.seconds(60);

    private final AnnotationConfigApplicationContext context =
            new AnnotationConfigApplicationContext();
    private final IEntityGroup payroll = mock(IEntityGroup.class);
    private final IPersonAttributeDao source = mock(IPersonAttributeDao.class);
    private IPersonAttributeDao attributes;
    private volatile Set<IEntityGroup> groupsOfAmy = Collections.singleton(payroll);
    private CacheManager caches;
    private EntityTypesLocator typesLocator;

    /** Does what another request does at that time. */
    abstract static class SiteListener implements IAuthenticationListener {
        Runnable request = () -> {};

        @Override
        public void userAuthenticated(IPerson user) {
            request.run();
        }
    }

    @Order(-2)
    static class BeforeThePortal extends SiteListener {}

    @Order(0)
    static class WithThePagsMemberships extends SiteListener {}

    static class WithoutAnOrder extends SiteListener {}

    static class Caches {
        @Bean
        public static EhcacheManagerBeanConfigurer cachesAsBeans(CacheManager cacheManager) {
            final EhcacheManagerBeanConfigurer configurer = new EhcacheManagerBeanConfigurer();
            configurer.setCacheManager(cacheManager);
            return configurer;
        }

        @Bean
        public static EhCacheManagerFactoryBean cacheManager() {
            final EhCacheManagerFactoryBean factory = new EhCacheManagerFactoryBean();
            factory.setCacheManagerName("SignInTest");
            factory.setConfigLocation(new ClassPathResource("/properties/ehcache-no-jgroups.xml"));
            return factory;
        }
    }

    @Before
    public void setUp() throws Exception {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(2);
        typesLocator = new EntityTypesLocator(types);
        typesLocator.afterPropertiesSet();
        context.getBeanFactory()
                .registerSingleton(
                        "UsernameCacheTagPurger_IgnoredUsernames", Collections.emptySet());
        mockBean(ThreadNamingRequestFilter.class);
        mockBean(IUserIdentityStore.class);
        mockBean(IPortalAuthEventFactory.class);
        final IPersonAttributeDao people = mock(IPersonAttributeDao.class);
        when(people.getPerson(any(), any()))
                .thenReturn(
                        new NamedPersonImpl(
                                "amy",
                                Collections.singletonMap(
                                        IPerson.USERNAME, Collections.singletonList("amy"))));
        context.getBeanFactory().registerSingleton("personAttributeDao", people);
        context.register(
                LocalGroupsCacheAuthenticationListener.class,
                PagsMembershipCacheAuthenticationListener.class,
                AttributesCacheAuthenticationListener.class,
                WithoutAnOrder.class,
                WithThePagsMemberships.class,
                BeforeThePortal.class,
                Caches.class,
                TagTrackingCacheEventListener.class,
                SpringCacheEventListenerFactory.class,
                UsernameTaggedCacheEntryPurger.class,
                Authentication.class);
        context.refresh();
        caches = context.getBean(CacheManager.class);
        final SimpleUsernameAttributeProvider username = new SimpleUsernameAttributeProvider();
        username.setUsernameAttribute("username");
        final PersonDirectoryCacheKeyGenerator keys = new PersonDirectoryCacheKeyGenerator();
        keys.setUsernameAttributeProvider(username);
        final CachingPersonAttributeDaoImpl dao = new CachingPersonAttributeDaoImpl();
        dao.setUsernameAttributeProvider(username);
        dao.setCacheKeyGenerator(keys);
        dao.setUserInfoCache(
                new MapCacheProvider<>(
                        caches.getCache("org.apereo.services.persondir.USER_INFO.merged")));
        dao.setCachedPersonAttributesDao(source);
        attributes = dao;
        when(source.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenReturn(
                        Collections.singleton(new NamedPersonImpl("amy", Collections.emptyMap())));
    }

    private void mockBean(Class<?> type) {
        context.getBeanFactory().registerSingleton(type.getSimpleName(), mock(type));
    }

    @After
    public void tearDown() throws Exception {
        context.close();
        typesLocator.destroy();
    }

    private void signIn(String typedName) throws Exception {
        final IPrincipal principal = mock(IPrincipal.class);
        when(principal.getUID()).thenReturn(typedName);
        final ISecurityContext security = mock(ISecurityContext.class);
        when(security.isAuthenticated()).thenReturn(true);
        when(security.getPrincipal()).thenReturn(principal);
        when(security.getSubContextNames()).thenReturn(Collections.emptyEnumeration());
        final IPerson person = PersonFactory.createPerson();
        person.setSecurityContext(security);
        try (MockedStatic<GroupService> groups = statically(GroupService.class);
                MockedStatic<PropertiesManager> properties = statically(PropertiesManager.class)) {
            properties
                    .when(
                            () ->
                                    PropertiesManager.getPropertyAsBoolean(
                                            "org.apereo.portal.services.Authentication.usePersonDirectory"))
                    .thenReturn(true);
            context.getBean(Authentication.class)
                    .authenticate(null, Collections.emptyMap(), Collections.emptyMap(), person);
        }
        assertEquals("amy", person.getUserName());
    }

    @Test
    public void thePortalsListenersClearTheAttributesFirstAndTheGroupsLast() {
        final List<?> listeners =
                (List<?>)
                        ReflectionTestUtils.getField(
                                context.getBean(Authentication.class), "authenticationListeners");

        assertEquals(
                Arrays.asList(
                        AttributesCacheAuthenticationListener.class,
                        PagsMembershipCacheAuthenticationListener.class,
                        LocalGroupsCacheAuthenticationListener.class),
                listeners.stream()
                        .map(Object::getClass)
                        .filter(type -> !SiteListener.class.isAssignableFrom(type))
                        .collect(Collectors.toList()));
        assertEquals(6, listeners.size());
    }

    /** The PAGS memberships are made of them. */
    @Test
    public void theAttributesAreReadAgainBeforeThePagsMembershipsGo() throws Exception {
        attributes.getPerson("amy", null);
        context.getBean(BeforeThePortal.class).request =
                () -> {
                    attributes.getPerson("amy", null);
                    verify(source, times(1)).getPeopleWithMultivaluedAttributes(any(), any());
                };
        context.getBean(WithThePagsMemberships.class).request =
                () -> attributes.getPerson("amy", null);

        signIn("amy");

        verify(source, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    @Test
    public void theParentGroupsGoAfterAllListeners() throws Exception {
        final Cache parentGroups = caches.getCache(PARENTS);
        context.getBean(WithoutAnOrder.class).request =
                () -> parentGroups.put(new Element(AMY, Collections.singleton(payroll)));

        signIn("amy");

        assertNull(parentGroups.get(AMY));
    }

    @Test
    public void allIsClearedUnderTheNameOfTheSession() throws Exception {
        final Object membership = membershipOfAmy();
        caches.getCache(MEMBERSHIPS).put(new Element(membership, true));
        caches.getCache(PARENTS).put(new Element(AMY, Collections.singleton(payroll)));
        attributes.getPerson("amy", null);

        signIn("a.miller");

        assertNull(caches.getCache(MEMBERSHIPS).get(membership));
        assertNull(caches.getCache(PARENTS).get(AMY));
        attributes.getPerson("amy", null);
        verify(source, times(2)).getPeopleWithMultivaluedAttributes(any(), any());
    }

    /** The key's class is for its package only. */
    private static Object membershipOfAmy() throws Exception {
        final Constructor<?> key =
                Class.forName("org.apereo.portal.groups.pags.dao.MembershipCacheKey")
                        .getDeclaredConstructor(EntityIdentifier.class, EntityIdentifier.class);
        key.setAccessible(true);
        return key.newInstance(new EntityIdentifier("pags.Payroll", IEntityGroup.class), AMY);
    }

    /** Also with a check under way that has its answer after the sign-in. */
    @Test
    public void aPermissionIsWorkedOutAgainAfterTheSignIn() throws Exception {
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        final IPermissionTargetProviderRegistry providers =
                mock(IPermissionTargetProviderRegistry.class);
        final IAuthorizationPrincipal amy = principal("amy", "2.amy", IPerson.class);
        final AuthorizationImpl service = permissions(owners, providers);
        final AnyUnblockedGrantPermissionPolicy policy = new AnyUnblockedGrantPermissionPolicy();
        ReflectionTestUtils.setField(
                policy,
                "hasUnblockedGrantCache",
                caches.getCache(
                        "org.apereo.portal.security.provider.AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT"));
        ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(policy, "targetProviderRegistry", providers);
        final IAuthorizationService withGroups = withGroups();
        final CountDownLatch hasAnAnswer = new CountDownLatch(1);
        final CountDownLatch signedIn = new CountDownLatch(1);
        final IPermissionPolicy slowly = mock(IPermissionPolicy.class);
        when(slowly.doesPrincipalHavePermission(any(), any(), any(), any(), any()))
                .thenAnswer(
                        call -> {
                            final boolean answer =
                                    policy.doesPrincipalHavePermission(
                                            withGroups,
                                            amy,
                                            call.getArgument(2),
                                            call.getArgument(3),
                                            call.getArgument(4));
                            if (Thread.currentThread().getName().equals("request")) {
                                hasAnAnswer.countDown();
                                assertTrue(signedIn.await(30, TimeUnit.SECONDS));
                            }
                            return answer;
                        });
        final FutureTask<Boolean> request =
                new FutureTask<>(
                        () ->
                                service.doesPrincipalHavePermission(
                                        amy, "OWNER", "VIEW", "ALL", slowly));
        context.getBean(WithoutAnOrder.class).request =
                () -> {
                    assertTrue(
                            service.doesPrincipalHavePermission(
                                    amy, "OWNER", "VIEW", "ALL", slowly));
                    caches.getCache(DECISIONS).removeAll();
                    groupsOfAmy = Collections.emptySet();
                    new Thread(request, "request").start();
                    try {
                        assertTrue(hasAnAnswer.await(30, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                };

        signIn("amy");
        signedIn.countDown();

        assertTrue(request.get());
        assertFalse(service.doesPrincipalHavePermission(amy, "OWNER", "VIEW", "ALL", slowly));
    }

    private AuthorizationImpl permissions(
            IPermissionOwnerDao owners, IPermissionTargetProviderRegistry providers) {
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn("OWNER");
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getFname()).thenReturn("VIEW");
        when(activity.getTargetProviderKey()).thenReturn("targets");
        final IPermissionTarget target = mock(IPermissionTarget.class);
        when(target.getKey()).thenReturn("ALL");
        when(target.getTargetType()).thenReturn(IPermissionTarget.TargetType.PORTLET);
        when(owners.getPermissionOwner(any())).thenReturn(owner);
        when(owners.getPermissionActivity(any(String.class), any())).thenReturn(activity);
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget(any())).thenReturn(target);
        when(providers.getTargetProvider(any())).thenReturn(provider);
        final AuthorizationImpl service = new AuthorizationImpl();
        service.setDoesPrincipalHavePermissionCache(caches.getCache(DECISIONS));
        ReflectionTestUtils.setField(service, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(service, "targetProviderRegistry", providers);
        return service;
    }

    /** Payroll has the permission, and Amy only through it. */
    private IAuthorizationService withGroups() {
        final IAuthorizationPrincipal group =
                principal("pags.Payroll", "3.pags.Payroll", IEntityGroup.class);
        when(group.isGroup()).thenReturn(true);
        final IGroupMember member = mock(IGroupMember.class);
        when(member.getParentGroups()).thenAnswer(call -> groupsOfAmy);
        final IPermission grant = mock(IPermission.class);
        when(grant.getType()).thenReturn(IPermission.PERMISSION_TYPE_GRANT);
        final IAuthorizationService service = mock(IAuthorizationService.class);
        when(service.getGroupMember(any())).thenReturn(member);
        when(service.newPrincipal(payroll)).thenReturn(group);
        when(service.getPermissionsForPrincipal(any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        when(service.getPermissionsForPrincipal(eq(group), any(), any(), any()))
                .thenReturn(new IPermission[] {grant});
        return service;
    }

    private static <T> MockedStatic<T> statically(Class<T> type) {
        return mockStatic(type, withSettings().mockMaker(MockMakers.INLINE));
    }

    @SuppressWarnings("unchecked")
    private static IAuthorizationPrincipal principal(String key, String text, Class<?> type) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getKey()).thenReturn(key);
        when(principal.getPrincipalString()).thenReturn(text);
        when(principal.getType()).thenReturn((Class) type);
        return principal;
    }
}
