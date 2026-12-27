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
package org.apereo.portal.utils.cache;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IBasicEntity;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.groups.CompositeEntityIdentifier;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.RDBMEntityGroupStore;
import org.apereo.portal.layout.dlm.DistributedUserLayout;
import org.apereo.portal.layout.dlm.FragmentActivator;
import org.apereo.portal.layout.dlm.LayoutCachingService;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermissionPolicy;
import org.apereo.portal.security.IPermissionSet;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.AnyUnblockedGrantPermissionPolicy;
import org.apereo.portal.security.provider.AuthorizationImpl;
import org.springframework.cache.interceptor.SimpleKeyGenerator;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The keys that the portal's own code puts into the caches it sends to other servers. Where a class
 * builds its key itself, the class is called to do so. A new cache with a {@code cluster} setting
 * needs its keys here.
 */
final class PortalCacheKeys {

    private static final List<Class<? extends IBasicEntity>> ENTITY_TYPES =
            Arrays.asList(
                    IPerson.class,
                    IEntityGroup.class,
                    IEntity.class,
                    IPortletDefinition.class,
                    IPermissionSet.class);

    private PortalCacheKeys() {}

    /** Cache name -> its keys. */
    static Map<String, Collection<?>> all(InvalidatingCacheManager cacheManager) throws Exception {
        final Map<String, Collection<?>> keys = new TreeMap<>();
        keys.put(
                "org.apereo.portal.security.provider.AuthorizationImpl.PRINCIPAL_HAS_PERMISSION",
                permissionDecisions(cacheManager));
        keys.put(
                "org.apereo.portal.security.provider.AnyUnblockedGrantPermissionPolicy"
                        + ".HAS_UNBLOCKED_GRANT",
                unblockedGrants());
        // The checks for the decisions above left it there
        final String marker = "org.apereo.portal.security.provider.DecisionCacheMarker";
        keys.put(marker, keysOf(cacheManager, marker));
        keys.put("org.apereo.portal.layout.dlm.LAYOUT_CACHE", layouts(cacheManager));
        keys.put("org.apereo.portal.layout.dlm.LAYOUT_CACHE.incomplete", layouts(cacheManager));
        keys.put(
                "org.apereo.portal.layout.dlm.FragmentActivator.userViews",
                Arrays.asList(userView("admin-lo", Locale.US), userView("guest-lo", null)));

        // Spring builds the keys of the @Cacheable methods
        keys.put("org.apereo.portal.EntityTypes.CLASS_BY_ID", Arrays.asList(springKey(2)));
        final List<Object> classes = new ArrayList<>();
        ENTITY_TYPES.forEach(type -> classes.add(springKey(type)));
        keys.put("org.apereo.portal.EntityTypes.ID_BY_CLASS", classes);
        keys.put("org.apereo.portal.EntityTypes.ALL", Arrays.asList(springKey()));

        keys.put(
                "org.apereo.portal.security.oauth.SignIns.ended",
                Arrays.asList("ab0f32fa-2f4c-4d58-9d5f-5a5b8a4f9c1e"));

        // MapBackedEntityCache uses the entity's key
        keys.put("org.apereo.portal.groups.IEntityGroup", Arrays.asList("local.17"));
        keys.put("org.apereo.portal.groups.IEntity", Arrays.asList("2.student"));
        keys.put(
                "org.apereo.portal.security.IPermissionSet",
                Arrays.asList("org.apereo.portal.security.IPerson.student"));

        keys.put(
                "org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntity",
                Arrays.asList(groupStoreKey("parentGroupEntityCacheKey", "student", 2)));
        keys.put(
                "org.apereo.portal.groups.RDBMEntityGroupStore.parentGroupEntityGroup",
                Arrays.asList(groupStoreKey("parentGroupEntityGroupCacheKey", "17", 3, "local")));

        // The store clears it as a whole
        keys.put(
                "org.apereo.portal.groups.RDBMEntityGroupStore.search",
                Arrays.asList("Staff:DISCRETE:IPerson"));

        // GroupMemberImpl and EntityGroupImpl use the identifier of the member and of the group
        final List<Object> members = new ArrayList<>();
        ENTITY_TYPES.forEach(type -> members.add(new EntityIdentifier("student", type)));
        members.add(group(false));
        members.add(group(true));
        keys.put("org.apereo.portal.groups.GroupMemberImpl.parentGroups", members);
        keys.put("org.apereo.portal.groups.GroupMemberImpl.parentGroups.incomplete", members);
        keys.put(
                "org.apereo.portal.groups.EntityGroupImpl.children",
                Arrays.asList(group(false), group(true)));
        keys.put(
                "org.apereo.portal.groups.EntityGroupImpl.children.incomplete",
                Arrays.asList(group(false), group(true)));

        // The USER_ID
        keys.put(
                "org.apereo.portal.url.RemovedUserSessionFilter.removedUserIds",
                Arrays.asList(112));

        // Hibernate's keys here are table names
        keys.put("default-update-timestamps-region", Arrays.asList("UP_USER"));
        keys.put("AggrEvents.default-update-timestamps-region", Arrays.asList("UP_USER"));
        return keys;
    }

    private static Object groupStoreKey(String method, Object... arguments) {
        return ReflectionTestUtils.invokeMethod(RDBMEntityGroupStore.class, method, arguments);
    }

    private static Object springKey(Object... arguments) {
        return SimpleKeyGenerator.generateKey(arguments);
    }

    /**
     * @param used whether the parts of the key, which it computes when asked, are filled in
     */
    private static EntityIdentifier group(boolean used) {
        final CompositeEntityIdentifier group =
                new CompositeEntityIdentifier("local.17", IEntityGroup.class);
        if (used) {
            group.getKey();
            group.getLocalKey();
            group.getServiceName();
        }
        return group;
    }

    private static Object userView(String ownerId, Locale locale) throws Exception {
        final Constructor<?> constructor =
                Class.forName(FragmentActivator.class.getName() + "$UserViewKey")
                        .getDeclaredConstructor(String.class, Locale.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ownerId, locale);
    }

    private static Collection<?> layouts(InvalidatingCacheManager cacheManager) {
        final LayoutCachingService service = new LayoutCachingService();
        service.setCacheManager(cacheManager);
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn("student");
        final IUserProfile profile = mock(IUserProfile.class);
        when(profile.getProfileId()).thenReturn(1);
        service.cacheLayout(person, profile, mock(DistributedUserLayout.class));
        return keysOf(cacheManager, "org.apereo.portal.layout.dlm.LAYOUT_CACHE");
    }

    private static Collection<?> permissionDecisions(InvalidatingCacheManager cacheManager) {
        final AuthorizationImpl authorization = new AuthorizationImpl();
        authorization.setCacheManager(cacheManager);
        authorization.setPermissionStore(mock(IPermissionStore.class));
        authorization.setCachePermissions(false);
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getTargetProviderKey()).thenReturn("targets");
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        when(owners.getPermissionActivity(anyString(), anyString())).thenReturn(activity);
        final IPermissionTargetProviderRegistry targets =
                mock(IPermissionTargetProviderRegistry.class);
        when(targets.getTargetProvider("targets"))
                .thenReturn(mock(IPermissionTargetProvider.class));
        ReflectionTestUtils.setField(authorization, "permissionOwnerDao", owners);
        ReflectionTestUtils.setField(authorization, "targetProviderRegistry", targets);
        for (Class<? extends IBasicEntity> type : ENTITY_TYPES) {
            authorization.doesPrincipalHavePermission(
                    principal("student", type), "UP_SYSTEM", "VIEW", "ALL", new GrantAll());
        }
        return keysOf(
                cacheManager,
                "org.apereo.portal.security.provider.AuthorizationImpl.PRINCIPAL_HAS_PERMISSION");
    }

    private static Collection<?> unblockedGrants() {
        final IPermissionOwner owner = mock(IPermissionOwner.class);
        when(owner.getFname()).thenReturn("UP_SYSTEM");
        final IPermissionActivity activity = mock(IPermissionActivity.class);
        when(activity.getFname()).thenReturn("VIEW");
        final IPermissionTarget target = mock(IPermissionTarget.class);
        when(target.getKey()).thenReturn("ALL");
        final List<Object> keys = new ArrayList<>();
        for (Class<? extends IBasicEntity> type :
                Arrays.asList(IPerson.class, IEntityGroup.class)) {
            final IAuthorizationPrincipal principal = principal("student", type);
            when(principal.isGroup()).thenReturn(type == IEntityGroup.class);
            keys.add(
                    ReflectionTestUtils.invokeMethod(
                            new AnyUnblockedGrantPermissionPolicy(),
                            "getCacheKey",
                            principal,
                            owner,
                            activity,
                            target));
        }
        return keys;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IAuthorizationPrincipal principal(String key, Class<?> type) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getKey()).thenReturn(key);
        when(principal.getType()).thenReturn((Class) type);
        when(principal.getPrincipalString()).thenReturn(type.getName() + "." + key);
        return principal;
    }

    private static Collection<?> keysOf(InvalidatingCacheManager cacheManager, String name) {
        final List<Object> keys =
                new ArrayList<>(cacheManager.getCache(name).getNativeCache().asMap().keySet());
        if (keys.isEmpty()) {
            throw new AssertionError("Nothing was cached in " + name);
        }
        return keys;
    }

    /** A policy as a site would write one. Its class is part of the decision's key. */
    static final class GrantAll implements IPermissionPolicy {
        @Override
        public boolean doesPrincipalHavePermission(
                IAuthorizationService service,
                IAuthorizationPrincipal principal,
                IPermissionOwner owner,
                IPermissionActivity activity,
                IPermissionTarget target) {
            return true;
        }
    }
}
