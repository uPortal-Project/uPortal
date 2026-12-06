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
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.Element;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.event.CacheEventListenerAdapter;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.ehcache.EhCacheCacheManager;

/**
 * {@link FragmentActivator}'s user views on a real Ehcache 2 cache behind Spring's adapter, as in
 * the portal. A failed or empty load removes the key, which a replicated cache sends to the other
 * servers, as Ehcache's SelfPopulatingCache did.
 */
public class FragmentActivatorEhcacheTest {

    private static final String USER_VIEWS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViews";
    private static final String USER_VIEW_ERRORS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors";

    private CacheManager ehcacheManager;
    private final AtomicInteger removals = new AtomicInteger();
    private final ConfigurationLoader configurationLoader = mock(ConfigurationLoader.class);
    private final FragmentDefinition fragment = mock(FragmentDefinition.class);
    private final FragmentActivator activator = new FragmentActivator();

    @Before
    public void setUp() {
        ehcacheManager =
                new CacheManager(
                        new Configuration()
                                .name("FragmentActivatorEhcacheTest")
                                .defaultCache(new CacheConfiguration("default", 10)));
        ehcacheManager.addCache(new net.sf.ehcache.Cache(new CacheConfiguration(USER_VIEWS, 100)));
        ehcacheManager.addCache(
                new net.sf.ehcache.Cache(new CacheConfiguration(USER_VIEW_ERRORS, 100)));
        // A replicator listens for these removals and sends them to the other servers
        ehcacheManager
                .getCache(USER_VIEWS)
                .getCacheEventNotificationService()
                .registerListener(
                        new CacheEventListenerAdapter() {
                            @Override
                            public void notifyElementRemoved(Ehcache cache, Element element) {
                                removals.incrementAndGet();
                            }
                        });
        final EhCacheCacheManager springCacheManager = new EhCacheCacheManager(ehcacheManager);
        springCacheManager.afterPropertiesSet();
        activator.setCacheManager(springCacheManager);
        activator.setConfigurationLoader(configurationLoader);
        when(fragment.getOwnerId()).thenReturn("fragment-owner");
        when(fragment.getName()).thenReturn("Fragment");
    }

    @After
    public void tearDown() {
        ehcacheManager.shutdown();
    }

    @Test
    public void emptyLoadStoresNothingAndRemovesTheKey() {
        when(fragment.isNoAudienceIncluded()).thenReturn(true);
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenReturn(fragment);

        assertNull(activator.getUserView(fragment, Locale.US));
        assertNull(activator.getUserView(fragment, Locale.US));

        verify(configurationLoader, times(2)).getFragmentByOwnerId("fragment-owner");
        assertEquals(0, ehcacheManager.getCache(USER_VIEWS).getSize());
        assertEquals(2, removals.get());
    }

    @Test
    public void failedLoadIsRememberedAndRemovesTheKey() {
        final IllegalStateException failure = new IllegalStateException("no such owner");
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenThrow(failure);

        for (int i = 0; i < 2; i++) {
            try {
                activator.getUserView(fragment, Locale.US);
                fail("Expected the load to fail");
            } catch (Cache.ValueRetrievalException e) {
                assertEquals(failure, e.getCause());
            }
        }

        verify(configurationLoader, times(1)).getFragmentByOwnerId("fragment-owner");
        assertEquals(0, ehcacheManager.getCache(USER_VIEWS).getSize());
        assertEquals(1, ehcacheManager.getCache(USER_VIEW_ERRORS).getSize());
        assertEquals(2, removals.get());
    }
}
