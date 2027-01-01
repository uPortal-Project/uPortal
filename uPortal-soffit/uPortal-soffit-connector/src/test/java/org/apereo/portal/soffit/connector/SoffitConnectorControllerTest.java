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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.portlet.PortletMode;
import javax.portlet.PortletPreferences;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import javax.portlet.WindowState;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.core5.http.message.BasicHeader;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.apereo.portal.utils.cache.CacheEntryExpiry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * P5-d: the connector fetches the soffit's markup with HttpClient 5. A local HTTP server stands in
 * for the soffit. The test passes on the HttpClient 4 version too (with the HttpClient 4 header
 * class).
 */
public class SoffitConnectorControllerTest {

    private HttpServer server;
    private final List<String> receivedHeaders = new ArrayList<>();
    private volatile int status = 200;
    private volatile String cacheControl;
    private SoffitConnectorController controller;
    private final Map<Object, Integer> timeToLive = new HashMap<>();

    @BeforeEach
    public void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(
                "/soffit",
                exchange -> {
                    synchronized (receivedHeaders) {
                        receivedHeaders.add(exchange.getRequestHeaders().getFirst("X-Test"));
                    }
                    if (cacheControl != null) {
                        exchange.getResponseHeaders().add("Cache-Control", cacheControl);
                    }
                    final byte[] body = "<p>Zoë</p>".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(status, body.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                });
        server.start();

        final StaticApplicationContext context = new StaticApplicationContext();
        context.getBeanFactory()
                .registerSingleton(
                        "testHeader",
                        (IHeaderProvider) (req, res) -> new BasicHeader("X-Test", "abc"));
        context.refresh();

        controller = new SoffitConnectorController();
        ReflectionTestUtils.setField(controller, "maxConnectionsPerRoute", 20);
        ReflectionTestUtils.setField(controller, "maxConnectionsTotal", 50);
        controller.setCacheManager(
                new ConcurrentMapCacheManager(
                        "org.apereo.portlet.soffit.connector.SoffitConnectorController.RESPONSE_CACHE"));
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
        controller.setApplicationContext(context);
        controller.init();
    }

    @AfterEach
    public void tearDown() {
        server.stop(0);
    }

    private RenderRequest request() {
        final RenderRequest request = mock(RenderRequest.class);
        final PortletPreferences prefs = mock(PortletPreferences.class);
        when(prefs.getValue(
                        SoffitConnectorController.CONNECTOR_PREFERENCE_PREFIX + ".serviceUrl",
                        null))
                .thenReturn("http://127.0.0.1:" + server.getAddress().getPort() + "/soffit");
        when(request.getPreferences()).thenReturn(prefs);
        when(request.getRemoteUser()).thenReturn("student");
        when(request.getPortletMode()).thenReturn(PortletMode.VIEW);
        when(request.getWindowState()).thenReturn(WindowState.NORMAL);
        return request;
    }

    private static final class Rendered {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final StringWriter text = new StringWriter();
        final RenderResponse response = mock(RenderResponse.class);

        Rendered() throws Exception {
            when(response.getPortletOutputStream()).thenReturn(bytes);
            when(response.getWriter()).thenReturn(new PrintWriter(text, true));
        }
    }

    private Rendered render() throws Exception {
        final Rendered rendered = new Rendered();
        controller.invokeService(request(), rendered.response);
        return rendered;
    }

    @Test
    public void writesTheSoffitsMarkupAndSendsTheProvidersHeaders() throws Exception {
        for (int i = 0; i < 2; i++) {
            final Rendered rendered = render();
            assertEquals("<p>Zoë</p>", rendered.bytes.toString(StandardCharsets.UTF_8.name()));
        }
        assertEquals(List.of("abc", "abc"), receivedHeaders);
        assertTrue(timeToLive.isEmpty());
    }

    @Test
    public void reportsAnErrorStatus() throws Exception {
        status = 500;
        final Rendered rendered = render();
        assertEquals("FAILED!  statusCode=500", rendered.text.toString());
        assertEquals(0, rendered.bytes.size());
    }

    @Test
    public void cachesWhenTheSoffitAllowsIt() throws Exception {
        cacheControl = "private, max-age=300";
        render();
        assertEquals(1, timeToLive.size());
        assertEquals(Integer.valueOf(300), timeToLive.values().iterator().next());
        assertTrue(timeToLive.keySet().iterator().next().toString().contains("student"));
    }

    @Test
    public void doesNotCacheNoStore() throws Exception {
        cacheControl = "no-store";
        render();
        assertTrue(timeToLive.isEmpty());
    }

    @Test
    public void anUnreachableSoffitWritesNothing() throws Exception {
        server.stop(0);
        final Rendered rendered = render();
        assertEquals(0, rendered.bytes.size());
        assertEquals("", rendered.text.toString());
    }

    /** HttpClient 4's settings where HttpClient 5's defaults differ. */
    @Test
    public void keepsHttpClient4sConnectionSettings() {
        final ConnectionConfig connection =
                (ConnectionConfig) ReflectionTestUtils.getField(controller, "connectionConfig");
        assertEquals(Timeout.ofSeconds(10), connection.getConnectTimeout());
        assertEquals(Timeout.ofSeconds(10), connection.getSocketTimeout());
        assertEquals(TimeValue.ofSeconds(2), connection.getValidateAfterInactivity());
        final RequestConfig request =
                (RequestConfig) ReflectionTestUtils.getField(controller, "requestConfig");
        assertEquals(TimeValue.NEG_ONE_MILLISECOND, request.getConnectionKeepAlive());
    }
}
