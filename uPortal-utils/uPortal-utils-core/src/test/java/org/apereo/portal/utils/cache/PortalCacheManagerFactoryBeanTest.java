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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import javax.sql.DataSource;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;

/** The portal's cache manager from the cache list and the site's settings. */
public class PortalCacheManagerFactoryBeanTest {

    private final PortalCacheManagerFactoryBean factory = new PortalCacheManagerFactoryBean();

    private InvalidatingCacheManager build(String list, Map<String, String> site) throws Exception {
        factory.setRegions(new ByteArrayResource(list.getBytes(StandardCharsets.UTF_8)));
        factory.setSiteRegions(site);
        factory.setClusterEnabled(false);
        factory.afterPropertiesSet();
        return factory.getObject();
    }

    @Test
    public void theSitesSettingsChangeAndAddCaches() throws Exception {
        final InvalidatingCacheManager cacheManager =
                build(
                        "a = size=5, ttl=60, cluster=removals\n",
                        Collections.singletonMap("a", "size=9"));

        final CacheRegion region = cacheManager.getCache("a").getRegion();
        assertEquals(9, region.getMaximumSize());
        assertEquals(Duration.ofSeconds(60), region.getTimeToLive());
        assertEquals(ReplicationMode.REMOVALS, region.getReplication());
        factory.destroy();
    }

    @Test
    public void aWrongSettingNamesTheProperty() {
        final IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                build(
                                        "a = size=5, ttl=60, cluster=local\n",
                                        Collections.singletonMap("a", "size=many")));
        assertTrue(
                e.getMessage().contains("org.apereo.portal.cache.region.")
                        && e.getMessage().contains("a"),
                e.getMessage());
    }

    @Test
    public void theFormerPropertyStopsTheStart() {
        factory.setFormerEhcacheFile("ehcache-no-jgroups.xml");
        final IllegalStateException e =
                assertThrows(IllegalStateException.class, factory::afterPropertiesSet);
        assertTrue(
                e.getMessage().contains("org.apereo.portal.cache.cluster.enabled=false"),
                e.getMessage());
    }

    @Test
    public void anUnknownTransportStopsTheStart() throws Exception {
        build("a = size=5, ttl=60, cluster=local\n", Collections.emptyMap());
        factory.setClusterEnabled(true);
        factory.setTransport("carrier-pigeon");
        final IllegalStateException e =
                assertThrows(IllegalStateException.class, factory::afterPropertiesSet);
        assertTrue(
                e.getMessage().contains("org.apereo.portal.cache.cluster.transport"),
                e.getMessage());
    }

    @Test
    public void theDefaultTransportIsTheDatabase() throws Exception {
        final DataSource database = mock(DataSource.class);
        when(database.getConnection()).thenThrow(new SQLException("asked"));
        build("a = size=5, ttl=60, cluster=local\n", Collections.emptyMap());
        factory.setClusterEnabled(true);
        factory.setDataSource(database);
        final IllegalStateException e =
                assertThrows(IllegalStateException.class, factory::afterPropertiesSet);
        assertEquals("asked", e.getCause().getMessage());
    }

    /** A cache too small for its contents is in the health report, by name. */
    @Test
    public void aFullCacheIsReportedOnceThePortalIsUp() throws Exception {
        final CacheHealthReporterService reporter = mock(CacheHealthReporterService.class);
        final InvalidatingCacheManager cacheManager =
                build(
                        "small = size=1, ttl=none, cluster=local, report-when-full\n"
                                + "quiet = size=1, ttl=none, cluster=local\n",
                        Collections.emptyMap());
        overfill(cacheManager, "small");
        verifyNoInteractions(reporter);

        final GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean(CacheHealthReporterService.class, () -> reporter);
        context.addApplicationListener(factory);
        context.refresh();
        try {
            // The entry overfill leaves would push this one out
            cacheManager.getCache("small").clear();
            cacheManager.getCache("small").put("fits", "1");
            cacheManager.getCache("small").clear();
            cacheManager.cleanUp();
            verifyNoInteractions(reporter);

            overfill(cacheManager, "quiet");
            verifyNoInteractions(reporter);
            overfill(cacheManager, "small");
            verify(reporter, timeout(5000)).reportCacheSizeNotLargeEnough("small");
        } finally {
            context.close();
        }
    }

    private static void overfill(InvalidatingCacheManager cacheManager, String name)
            throws InterruptedException {
        final InvalidatingCache cache = cacheManager.getCache(name);
        cache.clear();
        cache.put("a", "1");
        cache.put("b", "2");
        for (int i = 0; i < 1000 && cache.getNativeCache().asMap().size() > 1; i++) {
            cacheManager.cleanUp();
            Thread.sleep(5);
        }
        assertEquals(1, cache.getNativeCache().asMap().size());
    }
}
