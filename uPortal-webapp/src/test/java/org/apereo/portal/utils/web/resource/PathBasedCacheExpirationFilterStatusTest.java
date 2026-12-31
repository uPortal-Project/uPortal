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
package org.apereo.portal.utils.web.resource;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.zip.GZIPOutputStream;
import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.ErrorPage;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apereo.portal.utils.web.resource.om.Included;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.CacheControlHeadersWriter;

/**
 * Which responses of Tomcat get the long lifetime. Spring Security's header filter runs in front of
 * the expires filter, as in web.xml, and gives its own headers to a response without any.
 */
public class PathBasedCacheExpirationFilterStatusTest {

    private static final String YEAR = "public, max-age=31536000";
    private static final String NO_STORE = "no-cache, no-store, max-age=0, must-revalidate";

    /** Longer than Tomcat's buffer, so that Tomcat commits the response while it is written. */
    private static final byte[] LARGE = new byte[100_000];

    @TempDir public static File TEMP;

    private static Tomcat tomcat;
    private static String root;

    private interface Handler {
        void handle(HttpServletRequest request, HttpServletResponse response)
                throws IOException, ServletException;
    }

    private static void addServlet(Context context, String path, Handler handler) {
        final HttpServlet servlet =
                new HttpServlet() {
                    @Override
                    protected void service(HttpServletRequest request, HttpServletResponse response)
                            throws IOException, ServletException {
                        handler.handle(request, response);
                    }
                };
        final Wrapper wrapper = Tomcat.addServlet(context, path, servlet);
        wrapper.setAsyncSupported(true);
        context.addServletMappingDecoded(path, path);
    }

    private static void addFilter(Context context, String name, Filter filter) {
        final FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        def.setAsyncSupported("true");
        context.addFilterDef(def);
        final FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPattern("/*");
        context.addFilterMap(map);
    }

    @BeforeAll
    public static void startTomcat() throws Exception {
        final Path docBase = Files.createDirectory(TEMP.toPath().resolve("webapp"));
        Files.write(docBase.resolve("small.aggr.min.js"), "small".getBytes(StandardCharsets.UTF_8));
        Files.write(docBase.resolve("large.aggr.min.js"), LARGE);
        Files.write(docBase.resolve("empty.aggr.min.js"), new byte[0]);
        final ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(gz)) {
            out.write(LARGE);
        }
        Files.write(docBase.resolve("large.aggr.min.js.gz"), gz.toByteArray());

        tomcat = new Tomcat();
        final File base = Files.createDirectory(TEMP.toPath().resolve("tomcat")).toFile();
        tomcat.setBaseDir(base.getPath());
        final Connector connector = new Connector();
        connector.setPort(0);
        tomcat.getService().addConnector(connector);
        tomcat.setConnector(connector);

        final Context context = tomcat.addContext("", docBase.toString());
        context.setParentClassLoader(
                PathBasedCacheExpirationFilterStatusTest.class.getClassLoader());
        final Wrapper files =
                Tomcat.addServlet(
                        context, "default", "org.apache.catalina.servlets.DefaultServlet");
        files.addInitParameter("precompressed", "gzip=.gz");
        context.addServletMappingDecoded("/", "default");

        addServlet(
                context,
                "/error",
                (request, response) -> {
                    response.setStatus(404);
                    response.getOutputStream().write(LARGE);
                });
        addServlet(
                context,
                "/errorPage",
                (request, response) -> response.getOutputStream().write(LARGE));
        addServlet(
                context,
                "/forward.aggr.min.js",
                (request, response) ->
                        request.getRequestDispatcher("/error").forward(request, response));
        addServlet(
                context,
                "/written.aggr.min.js",
                (request, response) -> {
                    response.getOutputStream().print("a start");
                    response.sendError(503);
                });
        addServlet(
                context,
                "/thrown.aggr.min.js",
                (request, response) -> {
                    throw new ServletException("expected by the test");
                });
        addServlet(
                context,
                "/own.aggr.min.js",
                (request, response) -> {
                    response.setHeader("Cache-Control", "private");
                    response.getOutputStream().print("own");
                });
        addServlet(context, "/async200.aggr.min.js", async(200));
        addServlet(context, "/async404.aggr.min.js", async(404));
        final ErrorPage page = new ErrorPage();
        page.setErrorCode(410);
        page.setLocation("/errorPage");
        context.addErrorPage(page);
        addServlet(
                context,
                "/gone.aggr.min.js",
                (request, response) -> response.sendError(410, "gone"));

        addFilter(
                context,
                "security",
                new HeaderWriterFilter(Collections.singletonList(new CacheControlHeadersWriter())) {
                    /** It writes its headers when the filters return, before an async answer. */
                    @Override
                    protected boolean shouldNotFilter(HttpServletRequest request) {
                        return request.getServletPath().startsWith("/async");
                    }
                });
        final PathBasedCacheExpirationFilter expires = new PathBasedCacheExpirationFilter();
        expires.setResourcesElementsProvider(
                (ResourcesElementsProvider)
                        Proxy.newProxyInstance(
                                PathBasedCacheExpirationFilterStatusTest.class.getClassLoader(),
                                new Class<?>[] {ResourcesElementsProvider.class},
                                (proxy, method, args) ->
                                        method.getName().equals("getIncludedType")
                                                ? Included.AGGREGATED
                                                : null));
        addFilter(context, "expires", expires);

        tomcat.start();
        root = "http://localhost:" + connector.getLocalPort();
    }

    /** Answers after the filters have returned. */
    private static Handler async(int status) {
        return (request, response) -> {
            final AsyncContext async = request.startAsync(request, response);
            async.start(
                    () -> {
                        try {
                            Thread.sleep(200);
                            final HttpServletResponse later =
                                    (HttpServletResponse) async.getResponse();
                            later.setStatus(status);
                            later.getOutputStream().write(LARGE);
                        } catch (IOException | InterruptedException e) {
                            throw new IllegalStateException(e);
                        } finally {
                            async.complete();
                        }
                    });
        };
    }

    @AfterAll
    public static void stopTomcat() throws Exception {
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
    }

    private static HttpURLConnection request(String method, String path, String... headers)
            throws IOException {
        final HttpURLConnection connection =
                (HttpURLConnection) new URL(root + path).openConnection();
        connection.setRequestMethod(method);
        for (int i = 0; i < headers.length; i += 2) {
            connection.setRequestProperty(headers[i], headers[i + 1]);
        }
        connection.getResponseCode();
        return connection;
    }

    private static void assertYear(int status, HttpURLConnection connection) throws IOException {
        assertEquals(status, connection.getResponseCode());
        assertEquals(YEAR, connection.getHeaderField("Cache-Control"));
        final long days =
                (connection.getHeaderFieldDate("Expires", 0) - System.currentTimeMillis())
                        / 86_400_000L;
        assertEquals(364.5, days, 0.5);
        assertNull(connection.getHeaderField("Pragma"));
    }

    private static void assertNotStored(int status, HttpURLConnection connection)
            throws IOException {
        assertEquals(status, connection.getResponseCode());
        assertEquals(NO_STORE, connection.getHeaderField("Cache-Control"));
        assertEquals("0", connection.getHeaderField("Expires"));
        assertEquals("no-cache", connection.getHeaderField("Pragma"));
    }

    @Test
    public void aFileIsCachedForAYear() throws Exception {
        assertYear(200, request("GET", "/small.aggr.min.js"));
        assertYear(200, request("GET", "/large.aggr.min.js", "Accept-Encoding", "identity"));
        assertYear(200, request("GET", "/empty.aggr.min.js"));
        assertYear(200, request("HEAD", "/large.aggr.min.js"));
    }

    @Test
    public void theGzipCopyIsCachedForAYear() throws Exception {
        final HttpURLConnection gzip =
                request("GET", "/large.aggr.min.js", "Accept-Encoding", "gzip");
        assertEquals("gzip", gzip.getHeaderField("Content-Encoding"));
        assertYear(200, gzip);
    }

    @Test
    public void aPartOfAFileIsCachedForAYear() throws Exception {
        assertYear(206, request("GET", "/large.aggr.min.js", "Range", "bytes=0-9"));
    }

    @Test
    public void anUnchangedFileIsCachedForAYear() throws Exception {
        final String etag = request("GET", "/small.aggr.min.js").getHeaderField("ETag");
        assertNotNull(etag);
        assertYear(304, request("GET", "/small.aggr.min.js", "If-None-Match", etag));
    }

    @Test
    public void aMissingFileIsNotCached() throws Exception {
        assertNotStored(404, request("GET", "/missing.aggr.min.js"));
        assertNotStored(404, request("HEAD", "/missing.aggr.min.js"));
    }

    @Test
    public void otherErrorsAreNotCached() throws Exception {
        assertNotStored(416, request("GET", "/large.aggr.min.js", "Range", "bytes=999999-"));
        assertNotStored(412, request("GET", "/small.aggr.min.js", "If-Match", "\"other\""));
        assertNotStored(503, request("GET", "/written.aggr.min.js"));
        assertNotStored(500, request("GET", "/thrown.aggr.min.js"));
    }

    @Test
    public void errorPagesAreNotCached() throws Exception {
        assertNotStored(404, request("GET", "/forward.aggr.min.js"));
        assertNotStored(410, request("GET", "/gone.aggr.min.js"));
    }

    @Test
    public void anAsynchronousResponseGetsTheHeadersForItsStatus() throws Exception {
        assertYear(200, request("GET", "/async200.aggr.min.js"));
        final HttpURLConnection missing = request("GET", "/async404.aggr.min.js");
        assertEquals(404, missing.getResponseCode());
        assertNull(missing.getHeaderField("Cache-Control"));
        assertNull(missing.getHeaderField("Expires"));
    }

    @Test
    public void aHeaderFromTheResourceStays() throws Exception {
        assertEquals("private", request("GET", "/own.aggr.min.js").getHeaderField("Cache-Control"));
    }
}
