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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.util.Locale;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/**
 * The user view cache of {@link FragmentActivator}, which Ehcache 2's SelfPopulatingCache filled
 * before: a view is loaded once, a fragment without a view isn't cached, and a failure is
 * remembered in the error cache and thrown again without a new load.
 */
public class FragmentActivatorUserViewCacheTest {

    private static final String USER_VIEWS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViews";
    private static final String USER_VIEW_ERRORS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors";

    private final ConcurrentMapCacheManager cacheManager =
            new ConcurrentMapCacheManager(USER_VIEWS, USER_VIEW_ERRORS);
    private final ConfigurationLoader configurationLoader = mock(ConfigurationLoader.class);
    private final FragmentDefinition fragment = mock(FragmentDefinition.class);
    private final FragmentActivator activator = new FragmentActivator();

    @Before
    public void setUp() {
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
    public void fragmentWithoutAudienceHasNoViewAndIsNotCached() {
        when(fragment.isNoAudienceIncluded()).thenReturn(true);
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenReturn(fragment);

        assertNull(activator.getUserView(fragment, Locale.US));
        assertNull(activator.getUserView(fragment, Locale.US));

        // Each request tries again, nothing is stored
        verify(configurationLoader, times(2)).getFragmentByOwnerId("fragment-owner");
        assertEmpty(USER_VIEWS);
    }

    @Test
    public void failureIsRememberedAndThrownAgainWithoutLoading() {
        final IllegalStateException failure = new IllegalStateException("no such owner");
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenThrow(failure);

        assertSame(failure, causeOfGetUserView());
        assertSame(failure, causeOfGetUserView());

        verify(configurationLoader, times(1)).getFragmentByOwnerId("fragment-owner");
        assertEmpty(USER_VIEWS);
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

    private void assertEmpty(String cacheName) {
        assertEquals(0, ((Map<?, ?>) cacheManager.getCache(cacheName).getNativeCache()).size());
    }

    @Test(expected = IllegalStateException.class)
    public void missingCacheFailsFast() {
        new FragmentActivator().setCacheManager(new ConcurrentMapCacheManager(USER_VIEWS));
    }
}
