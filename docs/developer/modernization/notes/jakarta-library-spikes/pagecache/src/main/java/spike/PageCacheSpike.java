package spike;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;
import javax.servlet.Filter;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.jasig.resourceserver.aggr.om.Included;
import org.jasig.resourceserver.utils.aggr.ResourcesElementsProvider;
import org.jasig.resourceserver.utils.cache.ConfigurablePageCachingFilter;
import org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter;

/**
 * Serves uPortal-like aggregated skin files from Tomcat's DefaultServlet, with uPortal's filter
 * chain from web.xml and cacheContext.xml ("current") or without the page cache ("nocache").
 */
public class PageCacheSpike {
    static final String CACHE = "org.apereo.portal.utils.cache.ConfigurablePageCachingFilter.PAGE_CACHE";

    public static void main(String[] args) throws Exception {
        for (String mode : args) run(mode);
        System.exit(0);
    }

    static ResourcesElementsProvider aggregated() {
        return (ResourcesElementsProvider) Proxy.newProxyInstance(PageCacheSpike.class.getClassLoader(),
                new Class<?>[] {ResourcesElementsProvider.class},
                (p, m, a) -> m.getName().equals("getIncludedType") ? Included.AGGREGATED : null);
    }

    static void addFilter(Context ctx, String name, Filter f, String... patterns) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(f);
        ctx.addFilterDef(def);
        FilterMap map = new FilterMap();
        map.setFilterName(name);
        for (String p : patterns) map.addURLPattern(p);
        ctx.addFilterMap(map);
    }

    static void run(String mode) throws Exception {
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(new File("build/tomcat-" + mode).getAbsolutePath());
        Connector c = new Connector();
        c.setPort(0);
        c.setProperty("compression", "on");
        if (mode.equals("nosendfile")) c.setProperty("useSendfile", "false");
        tomcat.getService().addConnector(c);
        tomcat.setConnector(c);
        Context ctx = tomcat.addContext("/uPortal", new File("webroot").getAbsolutePath());
        Wrapper def = Tomcat.addServlet(ctx, "default", "org.apache.catalina.servlets.DefaultServlet");
        def.setLoadOnStartup(1);
        if (mode.equals("precompressed")) def.addInitParameter("precompressed", "true");
        ctx.addServletMappingDecoded("/", "default");
        ctx.addMimeMapping("css", "text/css");
        ctx.addMimeMapping("js", "text/javascript");

        CacheManager cm = null;
        if (mode.equals("current")) {
            Configuration conf = new Configuration();
            conf.setName("spike-" + mode);
            conf.addCache(new CacheConfiguration(CACHE, 250).eternal(false).overflowToDisk(false)
                    .timeToIdleSeconds(900).timeToLiveSeconds(0).memoryStoreEvictionPolicy("LRU").statistics(true));
            cm = new CacheManager(conf);
            ConfigurablePageCachingFilter page = new ConfigurablePageCachingFilter(cm, CACHE);
            page.setResourcesElementsProvider(aggregated());
            addFilter(ctx, "pageCachingFilter", page, "*.js", "*.css");
        }
        PathBasedCacheExpirationFilter expires = new PathBasedCacheExpirationFilter();
        expires.setResourcesElementsProvider(aggregated());
        Map<String, Long> ages = new LinkedHashMap<>();
        ages.put("/**/*.aggr.min.js", 31536000L);
        ages.put("/**/*.aggr.min.css", 31536000L);
        ages.put("/**/*.min.js", 31536000L);
        ages.put("/**/*.min.css", 31536000L);
        ages.put("/rs/**/*", 31536000L);
        ages.put("/**/*.png", 1800L);
        expires.setCacheMaxAges(ages);
        addFilter(ctx, "CacheExpiresFilter", expires, "/media/*", "*.js", "*.css", "*.png");

        tomcat.start();
        int port = c.getLocalPort();
        String base = "http://localhost:" + port + "/uPortal/media/skins/respondr/respondr.aggr.min.";
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        System.out.println("===== mode=" + mode);
        for (String ext : new String[] {"css", "js"}) {
            for (String enc : new String[] {"gzip", "identity"}) {
                HttpResponse<byte[]> r = client.send(HttpRequest.newBuilder(URI.create(base + ext))
                        .header("Accept-Encoding", enc).build(), HttpResponse.BodyHandlers.ofByteArray());
                r = client.send(HttpRequest.newBuilder(URI.create(base + ext))
                        .header("Accept-Encoding", enc).build(), HttpResponse.BodyHandlers.ofByteArray());
                System.out.println(ext + " " + enc + " status=" + r.statusCode() + " bytes=" + r.body().length + " " + headers(r));
                Optional<String> etag = r.headers().firstValue("ETag");
                Optional<String> lm = r.headers().firstValue("Last-Modified");
                HttpRequest.Builder cond = HttpRequest.newBuilder(URI.create(base + ext)).header("Accept-Encoding", enc);
                etag.ifPresent(v -> cond.header("If-None-Match", v));
                lm.ifPresent(v -> cond.header("If-Modified-Since", v));
                HttpResponse<byte[]> r2 = client.send(cond.build(), HttpResponse.BodyHandlers.ofByteArray());
                System.out.println("  conditional status=" + r2.statusCode() + " bytes=" + r2.body().length);
            }
        }
        // a query string makes a new key in the page cache
        for (int i = 0; i < 3; i++) {
            client.send(HttpRequest.newBuilder(URI.create(base + "css?v=" + i)).header("Accept-Encoding", "gzip").build(),
                    HttpResponse.BodyHandlers.discarding());
        }
        if (cm != null) {
            net.sf.ehcache.Ehcache cache = cm.getEhcache(CACHE);
            System.out.println("page cache keys=" + new ArrayList<Object>(cache.getKeys()));
            for (Object k : cache.getKeys()) { net.sf.ehcache.Element e = cache.get(k); System.out.println("  key=" + k + " tti=" + e.getTimeToIdle() + " ttl=" + e.getTimeToLive() + " eternal=" + e.isEternal()); }
        }
        // throughput: sequential and 8 threads, gzip, JS file
        for (int round = 0; round < 3; round++) {
            System.out.println(String.format("  round %d sequential 2000 gzip js: %.0f req/s", round, rate(client, base + "js", 2000, 1)));
            System.out.println(String.format("  round %d 8 threads 8000 gzip js: %.0f req/s", round, rate(client, base + "js", 8000, 8)));
        }
        tomcat.stop();
        tomcat.destroy();
        if (cm != null) cm.shutdown();
    }

    static double rate(HttpClient client, String url, int n, int threads) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("Accept-Encoding", "gzip").build();
        long t0 = System.nanoTime();
        List<Future<?>> fs = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            fs.add(pool.submit(() -> {
                for (int i = 0; i < n / threads; i++) client.send(req, HttpResponse.BodyHandlers.discarding());
                return null;
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        return n / ((System.nanoTime() - t0) / 1e9);
    }

    static String headers(HttpResponse<?> r) {
        StringBuilder b = new StringBuilder();
        for (String h : new String[] {"content-encoding", "content-length", "transfer-encoding", "etag", "last-modified", "cache-control", "expires", "vary"}) {
            r.headers().firstValue(h).ifPresent(v -> b.append(h).append('=').append(v).append("; "));
        }
        return b.toString();
    }
}
