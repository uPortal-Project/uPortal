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
package org.apereo.portal.portlet.container.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.portlet.CacheControl;
import javax.portlet.MimeResponse;
import javax.portlet.PortletMode;
import javax.portlet.WindowState;
import javax.servlet.http.HttpServletRequest;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.mock.portlet.om.MockPortletDefinitionId;
import org.apereo.portal.mock.portlet.om.MockPortletEntityId;
import org.apereo.portal.mock.portlet.om.MockPortletWindowId;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.portlet.rendering.PortletRenderResult;
import org.apereo.portal.url.IPortalRequestInfo;
import org.apereo.portal.url.IUrlSyntaxProvider;
import org.apereo.portal.utils.cache.EhcacheEntryExpiry;
import org.apereo.portal.utils.cache.TagTrackingCacheEventListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.ehcache.EhCacheCache;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/**
 * What the portlet output cache keeps, for whom, for how long, and what removes it. The tests go
 * through the service's own methods, which take Spring caches. Only {@link #newCache}, the entry
 * expiry and the tag listener in {@link #setUp} know the cache provider. A new provider needs a new
 * fixture and the same tests.
 */
public class PortletCacheControlServiceImplTest {
    private static final String CACHE_PREFIX =
            "org.apereo.portal.portlet.container.cache.PortletCacheControlServiceImpl.";

    private final PortletCacheControlServiceImpl service = new PortletCacheControlServiceImpl();
    private final IPortletWindowRegistry windowRegistry = mock(IPortletWindowRegistry.class);
    private final IPortletDefinitionRegistry definitionRegistry =
            mock(IPortletDefinitionRegistry.class);
    private final IUrlSyntaxProvider urlSyntaxProvider = mock(IUrlSyntaxProvider.class);
    private final PortletDefinition descriptor = mock(PortletDefinition.class);
    private final IPortletDefinitionId definitionId = new MockPortletDefinitionId(789);

    private CacheManager cacheManager;
    private TagTrackingCacheEventListener tags;

    @Before
    public void setUp() {
        cacheManager =
                new CacheManager(
                        new Configuration()
                                .name("PortletCacheControlServiceImplTest-" + UUID.randomUUID()));
        tags = new TagTrackingCacheEventListener();

        // The production settings from ehcache.xml: no time to live, an idle time of 5 minutes
        // for private output and 10 for public
        service.setPrivateScopePortletRenderHeaderOutputCache(
                newCache("privateScopePortletRenderHeaderOutputCache", 0, 300));
        service.setPrivateScopePortletRenderOutputCache(
                newCache("privateScopePortletRenderOutputCache", 0, 300));
        service.setPrivateScopePortletResourceOutputCache(
                newCache("privateScopePortletResourceOutputCache", 0, 300));
        service.setPublicScopePortletRenderHeaderOutputCache(
                newCache("publicScopePortletRenderHeaderOutputCache", 0, 600));
        service.setPublicScopePortletRenderOutputCache(
                newCache("publicScopePortletRenderOutputCache", 0, 600));
        service.setPublicScopePortletResourceOutputCache(
                newCache("publicScopePortletResourceOutputCache", 0, 600));

        service.setCacheEntryExpiry(new EhcacheEntryExpiry());
        service.setTaggedCacheEntryPurger(tags);
        service.setPortletWindowRegistry(windowRegistry);
        service.setPortletDefinitionRegistry(definitionRegistry);
        service.setUrlSyntaxProvider(urlSyntaxProvider);

        when(urlSyntaxProvider.getPortalRequestInfo(any(HttpServletRequest.class)))
                .thenReturn(mock(IPortalRequestInfo.class));
        when(definitionRegistry.getParentPortletDescriptor(definitionId)).thenReturn(descriptor);
        when(descriptor.getExpirationCache()).thenReturn(300);
    }

    @After
    public void tearDown() {
        cacheManager.shutdown();
    }

    /** A Spring cache with the given time to live and idle time in seconds, 0 for none. */
    private org.springframework.cache.Cache newCache(
            String name, int timeToLiveSeconds, int timeToIdleSeconds) {
        final Cache cache =
                new Cache(
                        new CacheConfiguration(CACHE_PREFIX + name, 2500)
                                .timeToLiveSeconds(timeToLiveSeconds)
                                .timeToIdleSeconds(timeToIdleSeconds));
        cacheManager.addCache(cache);
        cache.getCacheEventNotificationService().registerListener(tags);
        return new EhCacheCache(cache);
    }

    /** One user's request in one session, for the same portlet on that user's layout. */
    private final class Visit {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final IPortletWindowId windowId;

        Visit(String user, String sessionId) {
            request.setSession(new MockHttpSession(null, sessionId));
            windowId = new MockPortletWindowId(user + "-window");
            final IPortletWindow window = mock(IPortletWindow.class);
            final IPortletEntity entity = mock(IPortletEntity.class);
            when(window.getPortletWindowId()).thenReturn(windowId);
            when(window.getPortletEntity()).thenReturn(entity);
            when(window.getPortletEntityId()).thenReturn(new MockPortletEntityId(user + "-entity"));
            when(window.getWindowState()).thenReturn(WindowState.NORMAL);
            when(window.getPortletMode()).thenReturn(PortletMode.VIEW);
            when(entity.getPortletDefinitionId()).thenReturn(definitionId);
            when(windowRegistry.getPortletWindow(request, windowId)).thenReturn(window);
        }
    }

    private CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> render(
            Visit visit) {
        return service.getPortletRenderState(visit.request, visit.windowId);
    }

    /** Renders as the portlet would, with the cache control the service prepared, and caches. */
    private void renderAndCache(Visit visit, String output) {
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(visit);
        final CacheControl cacheControl = state.getCacheControl();
        cache(visit, state, output, cacheControl.getExpirationTime());
    }

    /** Caches output whose own lifetime is {@code expirationSeconds}, as the portal does. */
    private void cache(
            Visit visit,
            CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state,
            String output,
            int expirationSeconds) {
        if (service.shouldOutputBeCached(state.getCacheControl())) {
            service.cachePortletRenderOutput(
                    visit.windowId, visit.request, state, output(state, output, expirationSeconds));
        }
    }

    private static CachedPortletData<PortletRenderResult> output(
            CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state,
            String output,
            int expirationSeconds) {
        final CacheControl cacheControl = state.getCacheControl();
        return new CachedPortletData<>(
                new PortletRenderResult("title", null, 0, 1),
                output,
                null,
                null,
                cacheControl.isPublicScope(),
                cacheControl.getETag(),
                expirationSeconds);
    }

    /** The output the portal replays without running the portlet, or null if it runs it. */
    private String replayed(Visit visit) {
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(visit);
        return state.isUseCachedData()
                ? state.getCachedPortletData().getCachedWriterOutput()
                : null;
    }

    @Test
    public void privateOutputIsReplayedOnlyInTheSessionThatRenderedIt() {
        when(descriptor.getCacheScope()).thenReturn(null);
        final Visit alice = new Visit("alice", "alice-1");

        assertFalse(
                "output is private by default", render(alice).getCacheControl().isPublicScope());
        renderAndCache(alice, "alice's output");

        assertEquals("alice's output", replayed(alice));
        assertNull("another user", replayed(new Visit("bob", "bob-1")));
        assertNull("the same user in another session", replayed(new Visit("alice", "alice-2")));
    }

    @Test
    public void publicOutputIsReplayedForEveryone() {
        when(descriptor.getCacheScope()).thenReturn(MimeResponse.PUBLIC_SCOPE);
        final Visit alice = new Visit("alice", "alice-1");

        assertTrue(render(alice).getCacheControl().isPublicScope());
        renderAndCache(alice, "shared output");

        assertEquals("shared output", replayed(new Visit("bob", "bob-1")));
    }

    @Test
    public void publicOutputIsKeptPerLocale() {
        when(descriptor.getCacheScope()).thenReturn(MimeResponse.PUBLIC_SCOPE);
        renderAndCache(new Visit("alice", "alice-1"), "English output");

        final Visit french = new Visit("bob", "bob-1");
        french.request.addPreferredLocale(Locale.FRENCH);
        assertNull(replayed(french));
    }

    @Test
    public void aPortletCanMakeItsPublicOutputPrivate() {
        when(descriptor.getCacheScope()).thenReturn(MimeResponse.PUBLIC_SCOPE);
        final Visit alice = new Visit("alice", "alice-1");
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(alice);
        state.getCacheControl().setPublicScope(false);
        cache(alice, state, "alice's output", 300);

        assertEquals("alice's output", replayed(alice));
        assertNull(replayed(new Visit("bob", "bob-1")));
    }

    @Test
    public void outputWithNoExpirationTimeIsNotCached() {
        when(descriptor.getExpirationCache()).thenReturn(0);
        final Visit alice = new Visit("alice", "alice-1");
        renderAndCache(alice, "alice's output");

        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(alice);
        assertNull(state.getCachedPortletData());
        assertFalse(state.isUseCachedData());
    }

    @Test
    public void outputThatNeverExpiresIsReplayed() {
        when(descriptor.getExpirationCache()).thenReturn(-1);
        final Visit alice = new Visit("alice", "alice-1");
        renderAndCache(alice, "alice's output");

        assertEquals("alice's output", replayed(alice));
    }

    /**
     * The production caches have no time to live, so the output's own expiration time decides when
     * the portlet runs again. Expired output with an ETag stays, so the portlet can answer that it
     * has not changed.
     */
    @Test
    public void expiredOutputIsNotReplayedButItsETagIsOffered() {
        final Visit alice = new Visit("alice", "alice-1");
        CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(alice);
        state.getCacheControl().setETag("v1");
        // Stored 5 seconds after its lifetime ended, as if its 300 seconds had passed
        cache(alice, state, "alice's output", -5);

        state = render(alice);
        assertFalse(state.isUseCachedData());
        assertEquals("v1", state.getCacheControl().getETag());
        assertNotNull(state.getCachedPortletData());
    }

    @Test
    public void expiredOutputWithoutAnETagIsNotReplayed() {
        final Visit alice = new Visit("alice", "alice-1");
        cache(alice, render(alice), "alice's output", -5);

        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(alice);
        assertFalse(state.isUseCachedData());
        assertNull(state.getCacheControl().getETag());
    }

    /**
     * In a cache with a time to live, output without an ETag leaves the cache when its own
     * expiration time is shorter. Output with an ETag keeps the cache's time to live, and leaves
     * when that ends: Ehcache 2 drops an expired entry on read, so the service never sees one.
     */
    @Test
    public void shortLivedOutputLeavesACacheWithATimeToLive() throws Exception {
        service.setPublicScopePortletRenderOutputCache(newCache("withTimeToLive", 600, 0));
        when(descriptor.getCacheScope()).thenReturn(MimeResponse.PUBLIC_SCOPE);
        when(descriptor.getExpirationCache()).thenReturn(1);

        final Visit english = new Visit("alice", "alice-1");
        renderAndCache(english, "no ETag");

        final Visit french = new Visit("bob", "bob-1");
        french.request.addPreferredLocale(Locale.FRENCH);
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                render(french);
        state.getCacheControl().setETag("v1");
        cache(french, state, "with ETag", 1);

        service.setPublicScopePortletRenderHeaderOutputCache(newCache("withShortTimeToLive", 1, 0));
        final Visit header = new Visit("carol", "carol-1");
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> headerState =
                service.getPortletRenderHeaderState(header.request, header.windowId);
        headerState.getCacheControl().setETag("h1");
        service.cachePortletRenderHeaderOutput(
                header.windowId, header.request, headerState, output(headerState, "header", 1));

        assertEquals("no ETag", replayed(english));
        assertEquals("with ETag", replayed(french));
        assertNotNull(
                service.getPortletRenderHeaderState(header.request, header.windowId)
                        .getCachedPortletData());

        TimeUnit.MILLISECONDS.sleep(1100);

        assertNull(
                "an ETag doesn't keep output past the cache's time to live",
                service.getPortletRenderHeaderState(header.request, header.windowId)
                        .getCachedPortletData());

        assertNull("removed after 1 s", render(english).getCachedPortletData());
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> kept =
                render(french);
        assertNotNull("kept for its ETag", kept.getCachedPortletData());
        assertFalse(kept.isUseCachedData());
        assertEquals("v1", kept.getCacheControl().getETag());
    }

    @Test
    public void eachRenderPhaseHasItsOwnCache() {
        final Visit alice = new Visit("alice", "alice-1");
        renderAndCache(alice, "alice's output");

        assertNull(
                service.getPortletRenderHeaderState(alice.request, alice.windowId)
                        .getCachedPortletData());
        assertNull(
                service.getPortletResourceState(alice.request, alice.windowId)
                        .getCachedPortletData());
    }

    @Test
    public void purgingRemovesPublicOutputForEveryone() {
        when(descriptor.getCacheScope()).thenReturn(MimeResponse.PUBLIC_SCOPE);
        final Visit alice = new Visit("alice", "alice-1");
        renderAndCache(alice, "shared output");

        assertTrue(service.purgeCachedPortletData(alice.windowId, alice.request));

        assertNull(replayed(new Visit("bob", "bob-1")));
        assertNull(replayed(alice));
    }

    @Test
    public void purgingRemovesPrivateOutputOfThatSessionOnly() {
        final Visit alice = new Visit("alice", "alice-1");
        final Visit bob = new Visit("bob", "bob-1");
        renderAndCache(alice, "alice's output");
        renderAndCache(bob, "bob's output");

        assertTrue(service.purgeCachedPortletData(alice.windowId, alice.request));

        assertNull(replayed(alice));
        assertEquals("bob's output", replayed(bob));
        assertFalse(
                "nothing left to purge",
                service.purgeCachedPortletData(alice.windowId, alice.request));
    }

    @Test
    public void aResourceMatchingTheBrowsersETagIsNotSentAgain() {
        final Visit alice = new Visit("alice", "alice-1");
        final CacheState<CachedPortletResourceData<Long>, Long> state =
                service.getPortletResourceState(alice.request, alice.windowId);
        state.getCacheControl().setETag("v1");
        final CachedPortletData<Long> data =
                new CachedPortletData<>(1000L, "{}", null, "application/json", false, "v1", 300);
        service.cachePortletResourceOutput(
                alice.windowId,
                alice.request,
                state,
                new CachedPortletResourceData<>(
                        data, Collections.emptyMap(), null, null, null, null));

        alice.request.addHeader("If-None-Match", "v1");
        final CacheState<CachedPortletResourceData<Long>, Long> next =
                service.getPortletResourceState(alice.request, alice.windowId);
        assertTrue(next.isUseCachedData());
        assertTrue("the browser's copy is used", next.isUseBrowserData());

        final Visit stale = new Visit("alice", "alice-1");
        stale.request.addHeader("If-None-Match", "v0");
        final CacheState<CachedPortletResourceData<Long>, Long> other =
                service.getPortletResourceState(stale.request, stale.windowId);
        assertTrue(other.isUseCachedData());
        assertFalse("the cached copy is sent", other.isUseBrowserData());
    }

    @Test
    public void aWindowThatIsGoneGetsNoCachedOutput() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final CacheState<CachedPortletData<PortletRenderResult>, PortletRenderResult> state =
                service.getPortletRenderState(request, new MockPortletWindowId("gone"));
        assertNull(state.getCachedPortletData());
        assertFalse(state.isUseCachedData());
        assertFalse(state.getCacheControl().isPublicScope());
    }
}
