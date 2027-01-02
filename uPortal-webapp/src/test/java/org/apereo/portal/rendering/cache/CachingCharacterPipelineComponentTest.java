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
package org.apereo.portal.rendering.cache;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import org.apereo.portal.character.stream.CharacterEventBufferReader;
import org.apereo.portal.character.stream.CharacterEventReader;
import org.apereo.portal.character.stream.events.CharacterEvent;
import org.apereo.portal.rendering.CharacterPipelineComponent;
import org.apereo.portal.rendering.PipelineEventReader;
import org.apereo.portal.rendering.PipelineEventReaderImpl;
import org.apereo.portal.utils.cache.CacheKey;
import org.apereo.portal.utils.web.resource.ResourcesElementsProvider;
import org.apereo.portal.utils.web.resource.om.Included;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** */
public class CachingCharacterPipelineComponentTest {
    @Test
    public void testCacheMiss() {
        final MockHttpServletRequest mockReq = new MockHttpServletRequest();
        final MockHttpServletResponse mockRes = new MockHttpServletResponse();
        final CacheKey cacheKey = CacheKey.build("testCacheKey");
        final List<CharacterEvent> eventBuffer = Collections.emptyList();
        final PipelineEventReader<CharacterEventReader, CharacterEvent> eventReader =
                new PipelineEventReaderImpl<CharacterEventReader, CharacterEvent>(
                        new CharacterEventBufferReader(eventBuffer.listIterator()));

        final Cache cache = new ConcurrentMapCache("transform");
        final CharacterPipelineComponent targetComponent = mock(CharacterPipelineComponent.class);
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);
        when(targetComponent.getCacheKey(mockReq, mockRes)).thenReturn(cacheKey);
        when(targetComponent.getEventReader(mockReq, mockRes)).thenReturn(eventReader);

        final CachingCharacterPipelineComponent cachingComponent =
                new CachingCharacterPipelineComponent();
        cachingComponent.setCache(cache);
        cachingComponent.setWrappedComponent(targetComponent);
        cachingComponent.setResourcesElementsProvider(elementsProvider);

        final PipelineEventReader<CharacterEventReader, CharacterEvent> actualEventReader =
                cachingComponent.getEventReader(mockReq, mockRes);

        Assertions.assertNotNull(actualEventReader);
        Assertions.assertNotNull(actualEventReader.getEventReader());
        Assertions.assertFalse(actualEventReader.getEventReader().hasNext());

        Assertions.assertNotNull(cache.get(cacheKey), "the events are cached");
        verify(elementsProvider).getDefaultIncludedType();
        verify(targetComponent).getCacheKey(mockReq, mockRes);
        verify(targetComponent).getEventReader(mockReq, mockRes);
        verifyNoMoreInteractions(targetComponent, elementsProvider);
    }

    @Test
    public void testCacheHit() {
        final MockHttpServletRequest mockReq = new MockHttpServletRequest();
        final MockHttpServletResponse mockRes = new MockHttpServletResponse();
        final CacheKey cacheKey = CacheKey.build("testCacheKey");
        final CachedEventReader<CharacterEvent> eventReader =
                new CachedEventReader<CharacterEvent>(
                        Collections.EMPTY_LIST, Collections.EMPTY_MAP);

        final Cache cache = new ConcurrentMapCache("transform");
        final CharacterPipelineComponent targetComponent = mock(CharacterPipelineComponent.class);
        final ResourcesElementsProvider elementsProvider = mock(ResourcesElementsProvider.class);

        when(elementsProvider.getDefaultIncludedType()).thenReturn(Included.AGGREGATED);
        when(targetComponent.getCacheKey(mockReq, mockRes)).thenReturn(cacheKey);
        cache.put(cacheKey, eventReader);

        final CachingCharacterPipelineComponent cachingComponent =
                new CachingCharacterPipelineComponent();
        cachingComponent.setCache(cache);
        cachingComponent.setWrappedComponent(targetComponent);
        cachingComponent.setResourcesElementsProvider(elementsProvider);

        final PipelineEventReader<CharacterEventReader, CharacterEvent> actualEventReader =
                cachingComponent.getEventReader(mockReq, mockRes);

        Assertions.assertNotNull(actualEventReader);
        Assertions.assertNotNull(actualEventReader.getEventReader());
        Assertions.assertFalse(actualEventReader.getEventReader().hasNext());

        verify(elementsProvider).getDefaultIncludedType();
        verify(targetComponent).getCacheKey(mockReq, mockRes);
        verifyNoMoreInteractions(targetComponent, elementsProvider);
    }
}
