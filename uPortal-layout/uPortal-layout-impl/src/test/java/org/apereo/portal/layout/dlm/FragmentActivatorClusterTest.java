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
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Locale;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.InvalidationChannel;
import org.apereo.portal.cache.invalidation.InvalidationTransport;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;

/**
 * {@link FragmentActivator}'s user views in the portal's own cache, on a server in a cluster. A
 * failed or empty load removes the key, on the other servers too.
 */
public class FragmentActivatorClusterTest {

    private static final long WAIT_MILLIS = 30_000;

    private static final String USER_VIEWS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViews";
    private static final String USER_VIEW_ERRORS =
            "org.apereo.portal.layout.dlm.FragmentActivator.userViewErrors";

    private final Link otherLink = new Link();
    private InvalidatingCacheManager cacheManager;
    private InvalidatingCacheManager otherServer;
    private final ConfigurationLoader configurationLoader = mock(ConfigurationLoader.class);
    private final FragmentDefinition fragment = mock(FragmentDefinition.class);
    private final FragmentActivator activator = new FragmentActivator();

    @BeforeEach
    public void setUp() throws Exception {
        otherServer = cacheManager(otherLink);
        final Link link = new Link();
        link.other = otherLink;
        cacheManager = cacheManager(link);
        activator.setCacheManager(cacheManager);
        activator.setConfigurationLoader(configurationLoader);
        when(fragment.getOwnerId()).thenReturn("fragment-owner");
        when(fragment.getName()).thenReturn("Fragment");

        cacheOnTheOtherServer();
    }

    private static InvalidatingCacheManager cacheManager(Link link) {
        return new InvalidatingCacheManager(
                Arrays.asList(
                        CacheRegion.named(USER_VIEWS)
                                .maximumSize(100)
                                .replication(ReplicationMode.INVALIDATE)
                                .build(),
                        CacheRegion.named(USER_VIEW_ERRORS).maximumSize(100).build()),
                new InvalidationChannel(link));
    }

    @AfterEach
    public void tearDown() {
        cacheManager.close();
        otherServer.close();
    }

    @Test
    public void emptyLoadStoresNothingAndRemovesTheKeyOnTheOtherServer() throws Exception {
        when(fragment.isNoAudienceIncluded()).thenReturn(true);
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenReturn(fragment);

        assertNull(activator.getUserView(fragment, Locale.US));
        assertRemovedOnTheOtherServer();
        cacheOnTheOtherServer();
        assertNull(activator.getUserView(fragment, Locale.US));
        assertRemovedOnTheOtherServer();

        verify(configurationLoader, times(2)).getFragmentByOwnerId("fragment-owner");
        assertEquals(0, size(USER_VIEWS));
    }

    @Test
    public void failedLoadIsRememberedAndRemovesTheKeyOnTheOtherServer() throws Exception {
        final IllegalStateException failure = new IllegalStateException("no such owner");
        when(configurationLoader.getFragmentByOwnerId("fragment-owner")).thenThrow(failure);

        for (int i = 0; i < 2; i++) {
            try {
                activator.getUserView(fragment, Locale.US);
                fail("Expected the load to fail");
            } catch (Cache.ValueRetrievalException e) {
                assertEquals(failure, e.getCause());
            }
            assertRemovedOnTheOtherServer();
            cacheOnTheOtherServer();
        }

        verify(configurationLoader, times(1)).getFragmentByOwnerId("fragment-owner");
        assertEquals(0, size(USER_VIEWS));
        assertEquals(1, size(USER_VIEW_ERRORS));
    }

    private int size(String cache) {
        return cacheManager.getCache(cache).getNativeCache().asMap().size();
    }

    private void cacheOnTheOtherServer() throws Exception {
        final Cache views = otherServer.getCache(USER_VIEWS);
        views.put(userViewKey("fragment-owner", Locale.US), new UserView(42));
        assertNotNull(views.get(userViewKey("fragment-owner", Locale.US)));
    }

    private void assertRemovedOnTheOtherServer() throws Exception {
        final long end = System.currentTimeMillis() + WAIT_MILLIS;
        while (otherServer.getCache(USER_VIEWS).get(userViewKey("fragment-owner", Locale.US))
                != null) {
            if (System.currentTimeMillis() > end) {
                fail("The other server still has the view");
            }
            Thread.sleep(5);
        }
    }

    /** The activator's private key class, built the way it builds it. */
    private static Object userViewKey(String ownerId, Locale locale) throws Exception {
        final Constructor<?> constructor =
                Class.forName(FragmentActivator.class.getName() + "$UserViewKey")
                        .getDeclaredConstructor(String.class, Locale.class);
        constructor.setAccessible(true);
        return constructor.newInstance(ownerId, locale);
    }

    /** Hands what one server sends to the other. */
    private static final class Link implements InvalidationTransport {
        private volatile Receiver receiver;
        private volatile Link other;

        @Override
        public void start(Receiver receiver) {
            this.receiver = receiver;
        }

        @Override
        public void send(byte[] batch) throws IOException {
            if (other != null) {
                other.receiver.receive(batch);
            }
        }

        @Override
        public void close() {}
    }
}
