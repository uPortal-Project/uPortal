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

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.core.StandardContext;
import org.apache.catalina.startup.ContextConfig;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.apereo.portal.utils.web.resource.om.Included;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * The build writes a .gz copy of the skin files every page loads, and Tomcat sends it to clients
 * that accept gzip. The test serves the skin directory of this build from an embedded Tomcat, with
 * the "default" servlet of uPortal's web.xml merged over the one of Tomcat's conf/web.xml, and the
 * expires filter as cacheContext.xml configures it.
 */
public class PrecompressedSkinFilesTest {

    private static final File SKIN_WEBAPP = new File("build/generated-sources/skin/main/webapp");
    private static final String SKINS = "media/skins/respondr/";

    @TempDir public static File TEMP;

    private static Tomcat tomcat;
    private static String root;

    /** The files the build compresses, relative to the skin directory. */
    private static List<String> compressedFiles() throws IOException {
        final Path base = SKIN_WEBAPP.toPath();
        try (Stream<Path> files = Files.walk(base)) {
            return files.map(p -> base.relativize(p).toString().replace('\\', '/'))
                    .filter(
                            p ->
                                    p.endsWith(".aggr.min.js")
                                            || p.endsWith(".aggr.min.css")
                                            || p.matches("media/skins/respondr/[^/]+\\.css")
                                            // loaded from uPortal itself (resource="true")
                                            || p.equals("webjars/jstree/dist/jstree.min.js")
                                            || p.equals("webjars/underscore/underscore-umd-min.js"))
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    private static String aggregatedJs() throws IOException {
        return compressedFiles().stream()
                .filter(p -> p.endsWith(".aggr.min.js"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no aggregated JavaScript in the build"));
    }

    private static byte[] gunzip(byte[] bytes) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return in.readAllBytes();
        }
    }

    @Test
    public void buildWritesAGzipCopyOfEachSkinFile() throws IOException {
        final List<String> files = compressedFiles();
        assertTrue(files.contains(SKINS + "defaultSkin.css"), files.toString());
        assertTrue(files.contains(SKINS + "defaultSkin-rtl.css"), files.toString());
        assertTrue(files.contains("webjars/jstree/dist/jstree.min.js"), files.toString());
        assertTrue(files.contains("webjars/underscore/underscore-umd-min.js"), files.toString());
        assertTrue(files.stream().anyMatch(p -> p.endsWith(".aggr.min.js")), files.toString());
        assertTrue(files.stream().anyMatch(p -> p.endsWith(".aggr.min.css")), files.toString());
        for (String path : files) {
            final File file = new File(SKIN_WEBAPP, path);
            final File gz = new File(SKIN_WEBAPP, path + ".gz");
            assertTrue(gz.isFile(), gz.toString());
            assertArrayEquals(
                    Files.readAllBytes(file.toPath()),
                    gunzip(Files.readAllBytes(gz.toPath())),
                    path);
        }
    }

    /** Tomcat would send a .gz whose plain file is gone. */
    @Test
    public void buildLeavesNoGzipCopyWithoutItsFile() throws IOException {
        final Path base = SKIN_WEBAPP.toPath();
        try (Stream<Path> files = Files.walk(base)) {
            final List<String> orphans =
                    files.map(Path::toString)
                            .filter(p -> p.endsWith(".gz"))
                            .filter(p -> !new File(p.substring(0, p.length() - 3)).isFile())
                            .collect(Collectors.toList());
            assertEquals(new ArrayList<String>(), orphans);
        }
    }

    /** The cacheMaxAges map of the CacheExpiresFilter bean in cacheContext.xml, in order. */
    private static Map<String, Long> cacheMaxAges() throws Exception {
        final Document doc =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new File("src/main/resources/properties/contexts/cacheContext.xml"));
        final NodeList beans = doc.getElementsByTagName("bean");
        for (int i = 0; i < beans.getLength(); i++) {
            final Element bean = (Element) beans.item(i);
            if ("CacheExpiresFilter".equals(bean.getAttribute("id"))) {
                final Map<String, Long> result = new LinkedHashMap<>();
                final NodeList entries = bean.getElementsByTagName("entry");
                for (int j = 0; j < entries.getLength(); j++) {
                    final Element entry = (Element) entries.item(j);
                    result.put(
                            entry.getAttribute("key"), Long.valueOf(entry.getAttribute("value")));
                }
                return result;
            }
        }
        throw new AssertionError("no CacheExpiresFilter bean in cacheContext.xml");
    }

    /** uPortal's declaration of the "default" servlet, from its web.xml. */
    private static String defaultServlet() throws IOException {
        final String web =
                new String(
                        Files.readAllBytes(new File("src/main/webapp/WEB-INF/web.xml").toPath()),
                        StandardCharsets.UTF_8);
        final Matcher m =
                Pattern.compile(
                                "<servlet>\\s*<servlet-name>default</servlet-name>.*?</servlet>",
                                Pattern.DOTALL)
                        .matcher(web);
        assertTrue(m.find(), "web.xml declares the default servlet");
        return m.group();
    }

    @BeforeAll
    public static void startTomcat() throws Exception {
        final File base = Files.createDirectory(TEMP.toPath().resolve("tomcat")).toFile();
        // Tomcat's conf/web.xml, cut down to the default servlet and the MIME types used here
        final Path globalWebXml = base.toPath().resolve("global-web.xml");
        Files.write(
                globalWebXml,
                ("<web-app xmlns=\"http://xmlns.jcp.org/xml/ns/javaee\" version=\"4.0\">"
                                + "<servlet><servlet-name>default</servlet-name>"
                                + "<servlet-class>org.apache.catalina.servlets.DefaultServlet"
                                + "</servlet-class>"
                                + "<init-param><param-name>listings</param-name>"
                                + "<param-value>false</param-value></init-param>"
                                + "<load-on-startup>1</load-on-startup></servlet>"
                                + "<servlet-mapping><servlet-name>default</servlet-name>"
                                + "<url-pattern>/</url-pattern></servlet-mapping>"
                                + "<mime-mapping><extension>css</extension>"
                                + "<mime-type>text/css</mime-type></mime-mapping>"
                                + "<mime-mapping><extension>js</extension>"
                                + "<mime-type>text/javascript</mime-type></mime-mapping>"
                                + "</web-app>")
                        .getBytes(StandardCharsets.UTF_8));
        final Path appWebXml = base.toPath().resolve("web.xml");
        Files.write(
                appWebXml,
                ("<web-app xmlns=\"http://xmlns.jcp.org/xml/ns/javaee\" version=\"4.0\""
                                + " metadata-complete=\"true\">"
                                + defaultServlet()
                                + "</web-app>")
                        .getBytes(StandardCharsets.UTF_8));

        tomcat = new Tomcat();
        tomcat.setBaseDir(base.getPath());
        final Connector connector = new Connector();
        connector.setPort(0);
        // On-the-fly compression on, to show that it doesn't reach files over 48 KB
        connector.setProperty("compression", "on");
        tomcat.getService().addConnector(connector);
        tomcat.setConnector(connector);

        final StandardContext context = new StandardContext();
        context.setPath("/uPortal");
        context.setDocBase(SKIN_WEBAPP.getAbsolutePath());
        context.setParentClassLoader(PrecompressedSkinFilesTest.class.getClassLoader());
        context.setContainerSciFilter(".*");
        final StandardJarScanner scanner = new StandardJarScanner();
        scanner.setScanClassPath(false);
        context.setJarScanner(scanner);
        final ContextConfig config = new ContextConfig();
        config.setDefaultWebXml(globalWebXml.toString());
        context.addLifecycleListener(config);
        context.setAltDDName(appWebXml.toString());

        final PathBasedCacheExpirationFilter expires = new PathBasedCacheExpirationFilter();
        expires.setCacheMaxAges(cacheMaxAges());
        expires.setResourcesElementsProvider(
                (ResourcesElementsProvider)
                        Proxy.newProxyInstance(
                                PrecompressedSkinFilesTest.class.getClassLoader(),
                                new Class<?>[] {ResourcesElementsProvider.class},
                                (p, m, a) ->
                                        m.getName().equals("getIncludedType")
                                                ? Included.AGGREGATED
                                                : null));
        final FilterDef def = new FilterDef();
        def.setFilterName("CacheExpiresFilter");
        def.setFilter(expires);
        context.addFilterDef(def);
        final FilterMap map = new FilterMap();
        map.setFilterName("CacheExpiresFilter");
        // As web.xml maps it
        for (String pattern :
                new String[] {"/media/*", "*.js", "*.css", "*.png", "*.gif", "*.jpg", "*.ico"}) {
            map.addURLPattern(pattern);
        }
        context.addFilterMap(map);

        tomcat.getHost().addChild(context);
        tomcat.start();
        root = "http://localhost:" + connector.getLocalPort() + "/uPortal/";
    }

    @AfterAll
    public static void stopTomcat() throws Exception {
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
    }

    private static final class Reply {
        final int status;
        final Map<String, String> headers = new LinkedHashMap<>();
        final byte[] body;

        Reply(HttpURLConnection connection) throws IOException {
            status = connection.getResponseCode();
            for (String name : connection.getHeaderFields().keySet()) {
                if (name != null) {
                    headers.put(name.toLowerCase(), connection.getHeaderField(name));
                }
            }
            try (InputStream in = connection.getInputStream()) {
                body = in.readAllBytes();
            }
        }
    }

    private static Reply get(String path, String acceptEncoding) throws IOException {
        final HttpURLConnection connection =
                (HttpURLConnection) new URL(root + path).openConnection();
        connection.setRequestProperty("Accept-Encoding", acceptEncoding);
        try {
            return new Reply(connection);
        } finally {
            connection.disconnect();
        }
    }

    @Test
    public void sendsTheGzipCopyToClientsThatAcceptGzip() throws Exception {
        final List<String> paths = new ArrayList<>(compressedFiles());
        for (String path : paths) {
            final Reply reply = get(path, "gzip, deflate");
            assertEquals(200, reply.status, path);
            assertEquals("gzip", reply.headers.get("content-encoding"), path);
            assertEquals("accept-encoding", reply.headers.get("vary"), path);
            assertArrayEquals(
                    Files.readAllBytes(new File(SKIN_WEBAPP, path + ".gz").toPath()),
                    reply.body,
                    path);
        }
    }

    @Test
    public void sendsThePlainFileToClientsWithoutGzip() throws Exception {
        for (String path : compressedFiles()) {
            final Reply reply = get(path, "identity");
            assertEquals(200, reply.status, path);
            assertNull(reply.headers.get("content-encoding"), path);
            assertArrayEquals(
                    Files.readAllBytes(new File(SKIN_WEBAPP, path).toPath()), reply.body, path);
        }
    }

    @Test
    public void aggregatedFilesAreCachedForAYear() throws Exception {
        final Reply reply = get(aggregatedJs(), "gzip");
        assertEquals("public, max-age=31536000", reply.headers.get("cache-control"));
        assertTrue(reply.headers.containsKey("expires"));
    }

    /**
     * A year is safe only for names that change with the content. The aggregator names each
     * aggregated file by the MD5 of its content. Library files keep their names across versions.
     */
    @Test
    public void filesWithFixedNamesAreCheckedOnEachUse() throws Exception {
        for (String path :
                new String[] {
                    "webjars/jstree/dist/jstree.min.js",
                    "webjars/bootstrap/dist/css/bootstrap.min.css",
                    "rs/jquery/3.2.1/jquery-3.2.1.js"
                }) {
            assertTrue(new File(SKIN_WEBAPP, path).isFile(), path);
            final Reply reply = get(path, "gzip");
            assertEquals(200, reply.status, path);
            assertEquals("public, max-age=0", reply.headers.get("cache-control"), path);
        }
    }

    @Test
    public void skinStylesheetIsCheckedOnEachUse() throws Exception {
        final Reply reply = get(SKINS + "defaultSkin.css", "gzip");
        assertEquals("public, max-age=0", reply.headers.get("cache-control"));
        assertFalse(reply.headers.get("etag").isEmpty());
        final HttpURLConnection connection =
                (HttpURLConnection) new URL(root + SKINS + "defaultSkin.css").openConnection();
        connection.setRequestProperty("Accept-Encoding", "gzip");
        connection.setRequestProperty("If-None-Match", reply.headers.get("etag"));
        try {
            assertEquals(304, connection.getResponseCode());
        } finally {
            connection.disconnect();
        }
    }
}
