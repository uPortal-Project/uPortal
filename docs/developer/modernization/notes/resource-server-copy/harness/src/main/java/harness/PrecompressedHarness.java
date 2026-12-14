/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package harness;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.servlet.Filter;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.apache.catalina.core.StandardContext;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.ContextConfig;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;

/**
 * Serves uPortal's built skin files from an embedded Tomcat 9 with the global default servlet of
 * Tomcat's conf/web.xml, uPortal's two skin filters in web.xml order, and connector compression
 * on.
 *
 * <ul>
 *   <li>before: the resource-server page cache, then its expires filter, as cacheContext.xml
 *       configures them on the integration branch
 *   <li>after: the copied expires filter only, and the "default" servlet declaration taken from
 *       uPortal's web.xml on this branch, merged over the global one as Tomcat merges a WAR's
 *       web.xml
 * </ul>
 *
 * <p>Arguments: the webroot (made by prepare-webroot.sh), then the modes.
 */
public class PrecompressedHarness {
    static final String CACHE =
            "org.apereo.portal.utils.cache.ConfigurablePageCachingFilter.PAGE_CACHE";
    static final File UPORTAL = new File("../../../../../..");

    static final String[] FILES = {
        "media/skins/respondr/defaultSkin.css",
        "media/skins/respondr/skin.aggr.min.js",
        "media/skins/common/css/skin.aggr.min.css",
    };

    public static void main(String[] args) throws Exception {
        final File webroot = new File(args[0]).getAbsoluteFile();
        for (int i = 1; i < args.length; i++) {
            run(webroot, args[i]);
        }
        System.exit(0);
    }

    static Map<String, Long> ages(boolean after) {
        // As cacheContext.xml configures CacheExpiresFilter, on the integration branch or on this one
        final Map<String, Long> ages = new LinkedHashMap<>();
        ages.put("/**/*.aggr.min.js", 31536000L);
        ages.put("/**/*.aggr.min.css", 31536000L);
        if (after) {
            ages.put("/webcomponents/assets/**/*", 31536000L);
            ages.put("/**/*.js", 0L);
            ages.put("/**/*.css", 0L);
        } else {
            ages.put("/**/*.min.js", 31536000L);
            ages.put("/**/*.min.css", 31536000L);
        }
        ages.put("/rs/**/*", 31536000L);
        if (!after) {
            ages.put("/webcomponents/assets/**/*", 31536000L);
        }
        ages.put("/**/*.jpg", 1800L);
        ages.put("/**/*.gif", 1800L);
        ages.put("/**/*.png", 1800L);
        ages.put("/**/*.ico", 1800L);
        return ages;
    }

    @SuppressWarnings("unchecked")
    static <T> T aggregated(Class<T> type, Object value) {
        return (T)
                Proxy.newProxyInstance(
                        PrecompressedHarness.class.getClassLoader(),
                        new Class<?>[] {type},
                        (p, m, a) -> m.getName().equals("getIncludedType") ? value : null);
    }

    static void addFilter(StandardContext ctx, String name, Filter f, String... patterns) {
        final FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(f);
        ctx.addFilterDef(def);
        final FilterMap map = new FilterMap();
        map.setFilterName(name);
        for (String p : patterns) map.addURLPattern(p);
        ctx.addFilterMap(map);
    }

    /** Tomcat 9's conf/web.xml, cut down to the default servlet and the two MIME types used. */
    static Path globalWebXml(Path dir) throws Exception {
        final String xml =
                "<web-app xmlns=\"http://xmlns.jcp.org/xml/ns/javaee\" version=\"4.0\">\n"
                        + "<servlet><servlet-name>default</servlet-name>\n"
                        + "<servlet-class>org.apache.catalina.servlets.DefaultServlet</servlet-class>\n"
                        + "<init-param><param-name>debug</param-name><param-value>0</param-value></init-param>\n"
                        + "<init-param><param-name>listings</param-name><param-value>false</param-value></init-param>\n"
                        + "<load-on-startup>1</load-on-startup></servlet>\n"
                        + "<servlet-mapping><servlet-name>default</servlet-name><url-pattern>/</url-pattern></servlet-mapping>\n"
                        + "<mime-mapping><extension>css</extension><mime-type>text/css</mime-type></mime-mapping>\n"
                        + "<mime-mapping><extension>js</extension><mime-type>text/javascript</mime-type></mime-mapping>\n"
                        + "</web-app>\n";
        return Files.write(dir.resolve("global-web.xml"), xml.getBytes(StandardCharsets.UTF_8));
    }

    /** The application's web.xml: uPortal's own "default" servlet declaration, if it has one. */
    static Path appWebXml(Path dir, boolean after) throws Exception {
        String servlet = "";
        if (after) {
            final String web =
                    new String(
                            Files.readAllBytes(
                                    new File(
                                                    UPORTAL,
                                                    "uPortal-webapp/src/main/webapp/WEB-INF/web.xml")
                                            .toPath()),
                            StandardCharsets.UTF_8);
            final Matcher m =
                    Pattern.compile(
                                    "<servlet>\\s*<servlet-name>default</servlet-name>.*?</servlet>",
                                    Pattern.DOTALL)
                            .matcher(web);
            if (!m.find()) {
                throw new IllegalStateException("uPortal's web.xml declares no default servlet");
            }
            servlet = m.group();
            System.out.println("from uPortal's web.xml:\n" + servlet);
        }
        final String xml =
                "<web-app xmlns=\"http://xmlns.jcp.org/xml/ns/javaee\" version=\"4.0\""
                        + " metadata-complete=\"true\">\n"
                        + servlet
                        + "\n</web-app>\n";
        return Files.write(dir.resolve("app-web.xml"), xml.getBytes(StandardCharsets.UTF_8));
    }

    static void run(File webroot, String mode) throws Exception {
        final boolean after = mode.equals("after");
        final File base = new File("build/tomcat-" + mode).getAbsoluteFile();
        base.mkdirs();
        final Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(base.getPath());
        final Connector c = new Connector();
        c.setPort(0);
        c.setProperty("compression", "on");
        tomcat.getService().addConnector(c);
        tomcat.setConnector(c);

        final StandardContext ctx = new StandardContext();
        ctx.setPath("/uPortal");
        ctx.setDocBase(webroot.getPath());
        ctx.setParentClassLoader(PrecompressedHarness.class.getClassLoader());
        final ContextConfig config = new ContextConfig();
        config.setDefaultWebXml(globalWebXml(base.toPath()).toString());
        ctx.addLifecycleListener(config);
        ctx.setAltDDName(appWebXml(base.toPath(), after).toString());

        CacheManager cm = null;
        if (after) {
            final org.apereo.portal.utils.web.resource.PathBasedCacheExpirationFilter expires =
                    new org.apereo.portal.utils.web.resource.PathBasedCacheExpirationFilter();
            expires.setResourcesElementsProvider(
                    aggregated(
                            org.apereo.portal.utils.web.resource.ResourcesElementsProvider.class,
                            org.apereo.portal.utils.web.resource.om.Included.AGGREGATED));
            expires.setCacheMaxAges(ages(after));
            addFilter(ctx, "CacheExpiresFilter", expires, "/media/*", "*.js", "*.css");
        } else {
            final Configuration conf = new Configuration();
            conf.setName("harness-" + mode);
            conf.addCache(
                    new CacheConfiguration(CACHE, 250)
                            .eternal(false)
                            .overflowToDisk(false)
                            .timeToIdleSeconds(900)
                            .timeToLiveSeconds(0)
                            .memoryStoreEvictionPolicy("LRU"));
            cm = new CacheManager(conf);
            final org.jasig.resourceserver.utils.cache.ConfigurablePageCachingFilter page =
                    new org.jasig.resourceserver.utils.cache.ConfigurablePageCachingFilter(
                            cm, CACHE);
            final org.jasig.resourceserver.utils.aggr.ResourcesElementsProvider provider =
                    aggregated(
                            org.jasig.resourceserver.utils.aggr.ResourcesElementsProvider.class,
                            org.jasig.resourceserver.aggr.om.Included.AGGREGATED);
            page.setResourcesElementsProvider(provider);
            addFilter(ctx, "pageCachingFilter", page, "*.js", "*.css");
            final org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter expires =
                    new org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter();
            expires.setResourcesElementsProvider(provider);
            expires.setCacheMaxAges(ages(after));
            addFilter(ctx, "CacheExpiresFilter", expires, "/media/*", "*.js", "*.css");
        }
        tomcat.getHost().addChild(ctx);
        tomcat.start();

        final String root = "http://localhost:" + c.getLocalPort() + "/uPortal/";
        final HttpClient client =
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        System.out.println("===== mode=" + mode);
        for (String file : FILES) {
            final byte[] plain = Files.readAllBytes(new File(webroot, file).toPath());
            for (String enc : new String[] {"gzip", "identity"}) {
                // The second request is the one a page cache answers from memory.
                send(client, root + file, enc);
                final HttpResponse<byte[]> r = send(client, root + file, enc);
                final boolean gzip =
                        r.headers().firstValue("content-encoding").orElse("").equals("gzip");
                final byte[] body = gzip ? gunzip(r.body()) : r.body();
                System.out.println(
                        file
                                + " accept="
                                + enc
                                + " status="
                                + r.statusCode()
                                + " bytes="
                                + r.body().length
                                + " sameAsFile="
                                + java.util.Arrays.equals(plain, body)
                                + " "
                                + headers(r));
                final HttpRequest.Builder cond =
                        HttpRequest.newBuilder(URI.create(root + file))
                                .header("Accept-Encoding", enc);
                r.headers().firstValue("etag").ifPresent(v -> cond.header("If-None-Match", v));
                r.headers()
                        .firstValue("last-modified")
                        .ifPresent(v -> cond.header("If-Modified-Since", v));
                final HttpResponse<byte[]> r2 =
                        client.send(cond.build(), HttpResponse.BodyHandlers.ofByteArray());
                System.out.println(
                        "  conditional status="
                                + r2.statusCode()
                                + " bytes="
                                + r2.body().length
                                + " "
                                + headers(r2));
            }
        }
        for (String file : new String[] {FILES[0], FILES[1]}) {
            for (int round = 0; round < 3; round++) {
                System.out.println(
                        String.format(
                                "  %s round %d: 1 thread %.0f req/s, 8 threads %.0f req/s",
                                file,
                                round,
                                rate(client, root + file, 2000, 1),
                                rate(client, root + file, 8000, 8)));
            }
        }
        tomcat.stop();
        tomcat.destroy();
        if (cm != null) cm.shutdown();
    }

    static HttpResponse<byte[]> send(HttpClient client, String url, String enc) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(url)).header("Accept-Encoding", enc).build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    static byte[] gunzip(byte[] b) throws Exception {
        try (GZIPInputStream in = new GZIPInputStream(new java.io.ByteArrayInputStream(b))) {
            return in.readAllBytes();
        }
    }

    static double rate(HttpClient client, String url, int n, int threads) throws Exception {
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        final HttpRequest req =
                HttpRequest.newBuilder(URI.create(url)).header("Accept-Encoding", "gzip").build();
        final long t0 = System.nanoTime();
        final List<Future<?>> fs = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            fs.add(
                    pool.submit(
                            () -> {
                                for (int i = 0; i < n / threads; i++)
                                    client.send(req, HttpResponse.BodyHandlers.discarding());
                                return null;
                            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        return n / ((System.nanoTime() - t0) / 1e9);
    }

    static String headers(HttpResponse<?> r) {
        final StringBuilder b = new StringBuilder();
        for (String h :
                new String[] {
                    "content-type",
                    "content-encoding",
                    "content-length",
                    "transfer-encoding",
                    "etag",
                    "last-modified",
                    "cache-control",
                    "expires",
                    "vary"
                }) {
            r.headers().firstValue(h).ifPresent(v -> b.append(h).append('=').append(v).append("; "));
        }
        return b.toString();
    }
}
