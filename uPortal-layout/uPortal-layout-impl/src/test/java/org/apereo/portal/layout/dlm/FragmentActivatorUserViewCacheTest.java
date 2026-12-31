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
package org.apereo.portal.layout.dlm;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/**
 * The user view cache of {@link FragmentActivator}: a view is loaded once, a fragment without a
 * view isn't cached, and a failure is remembered in the error cache and thrown again without a new
 * load. Each case runs on Spring's {@code ConcurrentMapCache} and on the portal's own {@link
 * InvalidatingCache}.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("providers")
public class FragmentActivatorUserViewCacheTest {

    public static Collection<Object[]> providers() {
        return Arrays.asList(new Object[][] {{"ConcurrentMapCache"}, {"InvalidatingCache"}});
    }

    @Parameter public String provider;

    private static final String USER_VIEWS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViews";
    private static final String USER_VIEW_ERRORS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors";

    private CacheManager cacheManager;
    private final ConfigurationLoader configurationLoader = mock(ConfigurationLoader.class);
    private final FragmentDefinition fragment = mock(FragmentDefinition.class);
    private final FragmentActivator activator = new FragmentActivator();

    @BeforeEach
    public void setUp() {
        if ("InvalidatingCache".equals(provider)) {
            cacheManager =
                    new InvalidatingCacheManager(
                            Arrays.asList(
                                    CacheRegion.named(USER_VIEWS).maximumSize(10).build(),
                                    CacheRegion.named(USER_VIEW_ERRORS).maximumSize(10).build()),
                            null);
        } else {
            cacheManager = new ConcurrentMapCacheManager(USER_VIEWS, USER_VIEW_ERRORS);
        }
        activator.setCacheManager(cacheManager);
        activator.setConfigurationLoader(configurationLoader);
        when(fragment.getOwnerId()).thenReturn("fragment-owner");
        when(fragment.getName()).thenReturn("Fragment");
    }

    @Test
    public void cachedViewIsReturnedWithoutLoading() throws Exception {
        final UserView view = new UserView(42);
        cacheManager.getCache(USER_VIEWS).put(userViewKey("fragment-owner", Locale.US), view);

        assertSame(view, activator.getUserView(fragment, Locale.US));
        verifyNoInteractions(configurationLoader);
    }

    @Test
    public void clearingTheOwnerEvictsTheLocalesItLoaded() throws Exception {
        // A load records the locale for the owner, here one that finds no view
        when(fragment.isNoAudienceIncluded()).thenReturn(true);
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenReturn(fragment);
        activator.getUserView(fragment, Locale.US);
        final Object key = userViewKey("fragment-owner", Locale.US);
        cacheManager.getCache(USER_VIEWS).put(key, new UserView(42));

        activator.clearChacheForOwner("fragment-owner");

        assertNull(cacheManager.getCache(USER_VIEWS).get(key));
    }

    /** The activator's private key class, built the way it builds it. */
    private static Object userViewKey(String ownerId, Locale locale) throws Exception {
        final Constructor<?> constructor =
                Class.forName(FragmentActivator.class.getName() + "$UserViewKey")
                        .getDeclaredConstructor(String.class, Locale.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ownerId, locale);
    }

    @Test
    public void fragmentWithoutAudienceHasNoViewAndIsNotCached() throws Exception {
        when(fragment.isNoAudienceIncluded()).thenReturn(true);
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenReturn(fragment);

        assertNull(activator.getUserView(fragment, Locale.US));
        assertNull(activator.getUserView(fragment, Locale.US));

        // Each request tries again, nothing is stored
        verify(configurationLoader, times(2)).getFragmentByOwnerId("fragment-owner");
        assertNoView();
    }

    @Test
    public void failureIsRememberedAndThrownAgainWithoutLoading() throws Exception {
        final IllegalStateException failure = new IllegalStateException("no such owner");
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenThrow(failure);

        assertSame(failure, causeOfGetUserView());
        assertSame(failure, causeOfGetUserView());

        verify(configurationLoader, times(1)).getFragmentByOwnerId("fragment-owner");
        assertNoView();
    }

    private Throwable causeOfGetUserView() {
        try {
            activator.getUserView(fragment, Locale.US);
        } catch (Cache.ValueRetrievalException e) {
            return e.getCause();
        }
        fail("Expected the load to fail");
        return null;
    }

    private void assertNoView() throws Exception {
        assertNull(cacheManager.getCache(USER_VIEWS).get(userViewKey("fragment-owner", Locale.US)));
    }

    @Test
    public void missingCacheFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new FragmentActivator()
                                .setCacheManager(new ConcurrentMapCacheManager(USER_VIEWS)));
    }
}
