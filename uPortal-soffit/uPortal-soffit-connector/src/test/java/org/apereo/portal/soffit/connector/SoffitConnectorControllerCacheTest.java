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
package org.apereo.portal.soffit.connector;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import javax.portlet.PortletMode;
import javax.portlet.RenderRequest;
import javax.portlet.WindowState;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.message.BasicHeader;
import org.apereo.portal.soffit.Headers;
import org.apereo.portal.utils.cache.CacheEntryExpiry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/** The response cache of {@link SoffitConnectorController}: each entry lives for its max-age. */
public class SoffitConnectorControllerCacheTest {

    private static final String SERVICE_URL = "http://soffit.example/weather";
    private static final String CACHE_NAME =
            "org.apereo.portlet.soffit.connector.SoffitConnectorController.RESPONSE_CACHE";

    private final SoffitConnectorController controller = new SoffitConnectorController();
    private final Map<Object, Integer> timeToLive = new HashMap<>();
    private final RenderRequest request = mock(RenderRequest.class);

    @BeforeEach
    public void setUp() {
        controller.setCacheManager(new ConcurrentMapCacheManager(CACHE_NAME));
        controller.setCacheEntryExpiry(
                new CacheEntryExpiry() {
                    @Override
                    public long getTimeToLiveSeconds(Cache cache) {
                        return 0;
                    }

                    @Override
                    public void putWithTimeToLive(Cache cache, Object key, Object value, int ttl) {
                        timeToLive.put(key, ttl);
                        cache.put(key, value);
                    }
                });
        when(request.getPortletMode()).thenReturn(PortletMode.VIEW);
        when(request.getWindowState()).thenReturn(WindowState.NORMAL);
        when(request.getRemoteUser()).thenReturn("student");
    }

    @Test
    public void publicMaxAgeIsCachedForThatLong() {
        controller.extractResponseAndCacheIfAppropriate(
                response("public, max-age=300"), request, SERVICE_URL);

        assertEquals(1, timeToLive.size());
        assertEquals(Integer.valueOf(300), timeToLive.values().iterator().next());
        assertArrayEquals(
                "body".getBytes(),
                controller.fetchContentFromCacheIfAvailable(request, SERVICE_URL).getBytes());
    }

    @Test
    public void privateResponseIsCachedForThatUserOnly() {
        controller.extractResponseAndCacheIfAppropriate(
                response("private, max-age=60"), request, SERVICE_URL);
        assertEquals(Integer.valueOf(60), timeToLive.values().iterator().next());

        final RenderRequest other = mock(RenderRequest.class);
        when(other.getPortletMode()).thenReturn(PortletMode.VIEW);
        when(other.getWindowState()).thenReturn(WindowState.NORMAL);
        when(other.getRemoteUser()).thenReturn("faculty");
        assertNull(controller.fetchContentFromCacheIfAvailable(other, SERVICE_URL));
    }

    @Test
    public void noStoreIsNotCached() {
        controller.extractResponseAndCacheIfAppropriate(
                response(Headers.CACHE_CONTROL_NOSTORE), request, SERVICE_URL);
        assertEquals(0, timeToLive.size());
        assertNull(controller.fetchContentFromCacheIfAvailable(request, SERVICE_URL));
    }

    @Test
    public void missingCacheFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new SoffitConnectorController()
                                .setCacheManager(new ConcurrentMapCacheManager("other")));
    }

    private static ClassicHttpResponse response(String cacheControl) {
        final ClassicHttpResponse response = mock(ClassicHttpResponse.class);
        when(response.getEntity())
                .thenReturn(new ByteArrayEntity("body".getBytes(), ContentType.TEXT_HTML));
        when(response.getFirstHeader(Headers.CACHE_CONTROL.getName()))
                .thenReturn(new BasicHeader(Headers.CACHE_CONTROL.getName(), cacheControl));
        return response;
    }
}
