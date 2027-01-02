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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import org.apache.commons.io.IOUtils;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.utils.cache.resource.CachedResource;
import org.apereo.portal.utils.cache.resource.CachingResourceLoaderImpl;
import org.apereo.portal.utils.cache.resource.LoadedResource;
import org.apereo.portal.utils.cache.resource.LoadedResourceImpl;
import org.apereo.portal.utils.cache.resource.Loader;
import org.apereo.portal.utils.web.resource.ResourcesElementsProvider;
import org.apereo.portal.utils.web.resource.om.Included;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/**
 * Each case runs on Spring's {@code ConcurrentMapCache} and on the portal's own {@link
 * InvalidatingCache}.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("providers")
public class CachingResourceLoaderImplTest {
    public static Collection<Object[]> providers() {
        return Arrays.asList(new Object[][] {{"ConcurrentMapCache"}, {"InvalidatingCache"}});
    }

    @Parameter public String provider;

    private Cache newCache() {
        if ("InvalidatingCache".equals(provider)) {
            return new InvalidatingCacheManager(
                            Collections.singletonList(
                                    CacheRegion.named("resources").maximumSize(10).build()),
                            null)
                    .getCache("resources");
        }
        return new ConcurrentMapCache("resources");
    }

    private static File doc1;

    @BeforeAll
    public static void setupResources() throws Exception {
        final InputStream doc1In =
                CachingResourceLoaderImplTest.class.getResourceAsStream(
                        "CachingResourceLoaderImplTest_doc1.txt");
        doc1 = File.createTempFile("CachingResourceLoaderImplTest_doc1.", ".txt");

        final FileOutputStream doc1Out = new FileOutputStream(doc1);
        IOUtils.copy(doc1In, doc1Out);
        IOUtils.closeQuietly(doc1In);
        IOUtils.closeQuietly(doc1Out);
        doc1.deleteOnExit();
    }

    @Test
    public void testUncachedLoadNoDigest() throws Exception {
        final Resource doc1Resouce = new FileSystemResource(doc1);

        final CachingResourceLoaderImpl loader = new CachingResourceLoaderImpl();

        final Cache cache = newCache();
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);

        loader.setResourceCache(cache);
        loader.setResourcesElementsProvider(elementsProvider);

        final CachedResource<String> cachedResource1 =
                loader.getResource(doc1Resouce, StringResourceBuilder.INSTANCE);

        verify(elementsProvider).getDefaultIncludedType();
        verifyNoMoreInteractions(elementsProvider);

        assertNotNull(cachedResource1);
        final String expected = IOUtils.toString(new FileReader(doc1));
        assertEquals(expected, cachedResource1.getCachedResource());
        // The loaded resource is the cache entry now
        assertSame(cachedResource1, cache.get(doc1Resouce).get());
    }

    @Test
    public void testUncachedLoad() throws Exception {
        final Resource doc1Resouce = new FileSystemResource(doc1);

        final CachingResourceLoaderImpl loader = new CachingResourceLoaderImpl();

        final Cache cache = newCache();
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);

        loader.setResourceCache(cache);
        loader.setResourcesElementsProvider(elementsProvider);

        final CachedResource<String> cachedResource1 =
                loader.getResource(doc1Resouce, StringResourceBuilder.INSTANCE);

        verify(elementsProvider).getDefaultIncludedType();
        verifyNoMoreInteractions(elementsProvider);

        assertNotNull(cachedResource1);
        final String expected = IOUtils.toString(new FileReader(doc1));
        assertEquals(expected, cachedResource1.getCachedResource());
        // The loaded resource is the cache entry now
        assertSame(cachedResource1, cache.get(doc1Resouce).get());
    }

    @Test
    public void testCachedModifiedLoad() throws Exception {
        final Resource doc1Resouce = new FileSystemResource(doc1);

        final CachingResourceLoaderImpl loader = new CachingResourceLoaderImpl();

        final Cache cache = newCache();
        final CachedResource<?> cachedResource = mock(CachedResource.class);
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);
        cache.put(doc1Resouce, cachedResource);

        final long lastModified = doc1.lastModified();

        when(cachedResource.getResource()).thenReturn(doc1Resouce);
        when(cachedResource.getLastCheckTime())
                .thenReturn(lastModified - TimeUnit.MINUTES.toMillis(5));
        when(cachedResource.getLastLoadTime())
                .thenReturn(lastModified - TimeUnit.MINUTES.toMillis(5));

        loader.setResourceCache(cache);
        loader.setResourcesElementsProvider(elementsProvider);

        final CachedResource<String> cachedResource1 =
                loader.getResource(doc1Resouce, StringResourceBuilder.INSTANCE);

        verify(elementsProvider).getDefaultIncludedType();
        verify(cachedResource).getResource();
        verify(cachedResource).getLastCheckTime();
        verify(cachedResource).getLastLoadTime();
        verifyNoMoreInteractions(cachedResource, elementsProvider);

        assertNotNull(cachedResource1);
        final String expected = IOUtils.toString(new FileReader(doc1));
        assertEquals(expected, cachedResource1.getCachedResource());
        // The loaded resource is the cache entry now
        assertSame(cachedResource1, cache.get(doc1Resouce).get());
    }

    @Test
    public void testCachedNotModified() throws Exception {
        final Resource doc1Resouce = new FileSystemResource(doc1);

        final CachingResourceLoaderImpl loader = new CachingResourceLoaderImpl();

        final Cache cache = newCache();
        final CachedResource<?> cachedResource = mock(CachedResource.class);
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);
        cache.put(doc1Resouce, cachedResource);

        final long lastModified = doc1.lastModified();

        when(cachedResource.getResource()).thenReturn(doc1Resouce);
        when(cachedResource.getLastCheckTime()).thenReturn(0L);
        when(cachedResource.getLastLoadTime())
                .thenReturn(lastModified + TimeUnit.MINUTES.toMillis(5));
        when(cachedResource.getAdditionalResources()).thenReturn(Collections.EMPTY_MAP);

        loader.setResourceCache(cache);
        loader.setResourcesElementsProvider(elementsProvider);

        final CachedResource<String> cachedResource1 =
                loader.getResource(doc1Resouce, StringResourceBuilder.INSTANCE);

        verify(elementsProvider).getDefaultIncludedType();
        verify(cachedResource).getResource();
        verify(cachedResource).getLastCheckTime();
        verify(cachedResource).getLastLoadTime();
        verify(cachedResource).getAdditionalResources();
        verify(cachedResource).setLastCheckTime(anyLong());
        verifyNoMoreInteractions(cachedResource, elementsProvider);

        assertNotNull(cachedResource1);
        assertTrue(cachedResource1 == cachedResource);
        assertSame(cachedResource, cache.get(doc1Resouce).get());
    }

    @Test
    public void testCachedWithinInterval() throws Exception {
        final Resource doc1Resouce = new FileSystemResource(doc1);

        final CachingResourceLoaderImpl loader = new CachingResourceLoaderImpl();

        final Cache cache = newCache();
        final CachedResource<?> cachedResource = mock(CachedResource.class);
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);
        cache.put(doc1Resouce, cachedResource);

        when(cachedResource.getLastCheckTime()).thenReturn(System.currentTimeMillis());

        loader.setResourceCache(cache);
        loader.setResourcesElementsProvider(elementsProvider);

        final CachedResource<String> cachedResource1 =
                loader.getResource(doc1Resouce, StringResourceBuilder.INSTANCE);

        verify(elementsProvider).getDefaultIncludedType();
        verify(cachedResource).getLastCheckTime();
        verifyNoMoreInteractions(cachedResource, elementsProvider);

        assertNotNull(cachedResource1);
        assertTrue(cachedResource1 == cachedResource);
        assertSame(cachedResource, cache.get(doc1Resouce).get());
    }

    private static class StringResourceBuilder implements Loader<String> {
        public static final StringResourceBuilder INSTANCE = new StringResourceBuilder();

        @Override
        public LoadedResource<String> loadResource(Resource resource) throws IOException {
            final InputStream stream = resource.getInputStream();
            try {
                final String string = IOUtils.toString(stream);
                return new LoadedResourceImpl<String>(string);
            } finally {
                IOUtils.closeQuietly(stream);
            }
        }
    }
}
