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

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import javax.sql.DataSource;
import org.apereo.portal.cache.invalidation.CacheRegionList;
import org.apereo.portal.cache.invalidation.DatabaseInvalidationTransport;
import org.apereo.portal.cache.invalidation.EvictionListener;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.InvalidationChannel;
import org.apereo.portal.cache.invalidation.InvalidationTransport;
import org.apereo.portal.cache.invalidation.JGroupsInvalidationTransport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.util.StringUtils;

/**
 * Builds the portal's cache manager from the cache list and the site's own settings. On a cluster,
 * the servers send each other their cache removals through the database or over JGroups.
 *
 * @since 6.0
 */
public class PortalCacheManagerFactoryBean
        implements FactoryBean<InvalidatingCacheManager>,
                InitializingBean,
                DisposableBean,
                ApplicationListener<ContextRefreshedEvent> {

    /** The start of the properties that change or add a cache. The cache's name follows. */
    public static final String REGION_PROPERTY_PREFIX = "org.apereo.portal.cache.region.";

    /** Values of {@link #setTransport}. */
    private static final String JGROUPS = "jgroups";

    private static final String DATABASE = "database";

    private static final Logger logger =
            LoggerFactory.getLogger(PortalCacheManagerFactoryBean.class);

    private Resource regions;
    private Map<String, String> siteRegions = Collections.emptyMap();
    private boolean clusterEnabled = true;
    private boolean clearOnMerge = true;
    private String jgroupsConfiguration = "properties/jgroups.xml";
    private String transport = DATABASE;
    private DataSource dataSource;
    private long pollMillis = DatabaseInvalidationTransport.DEFAULT_POLL_INTERVAL.toMillis();
    private String formerEhcacheFile = "";
    private final FullCacheListener fullCacheListener = new FullCacheListener();
    private InvalidatingCacheManager cacheManager;

    /** The cache list, cache-regions.properties. */
    public void setRegions(Resource regions) {
        this.regions = regions;
    }

    /** The site's settings by cache name, in the format of the list. */
    public void setSiteRegions(Map<String, String> siteRegions) {
        this.siteRegions = siteRegions;
    }

    /**
     * Whether this server sends its cache removals to the other servers of a cluster and applies
     * theirs (org.apereo.portal.cache.cluster.enabled, default true).
     */
    public void setClusterEnabled(boolean clusterEnabled) {
        this.clusterEnabled = clusterEnabled;
    }

    /**
     * Whether this server empties its caches when a split cluster merges
     * (org.apereo.portal.cache.clearCachesOnMerge, default true).
     */
    public void setClearOnMerge(boolean clearOnMerge) {
        this.clearOnMerge = clearOnMerge;
    }

    /** The class path location of the JGroups stack. */
    public void setJgroupsConfiguration(String jgroupsConfiguration) {
        this.jgroupsConfiguration = jgroupsConfiguration;
    }

    /**
     * How the servers of a cluster send each other their cache removals: database or jgroups
     * (org.apereo.portal.cache.cluster.transport, default database).
     */
    public void setTransport(String transport) {
        this.transport = transport;
    }

    /** The database of the database transport. */
    public void setDataSource(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * The milliseconds between two reads of the database transport
     * (org.apereo.portal.cache.cluster.database.pollInterval, default 500).
     */
    public void setPollMillis(long pollMillis) {
        this.pollMillis = pollMillis;
    }

    /**
     * The value of org.apereo.portal.ehcache.filename, which chose the cache configuration up to
     * uPortal 5. A site that still sets it may count on a server that joins no cluster, so the
     * portal doesn't start.
     */
    public void setFormerEhcacheFile(String formerEhcacheFile) {
        this.formerEhcacheFile = formerEhcacheFile;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (StringUtils.hasText(formerEhcacheFile)) {
            throw new IllegalStateException(
                    "org.apereo.portal.ehcache.filename="
                            + formerEhcacheFile
                            + " has no effect any more. In its place, set"
                            + " org.apereo.portal.cache.cluster.enabled=false for a single server,"
                            + " and "
                            + REGION_PROPERTY_PREFIX
                            + "<name> for the settings of a cache. See docs/UPGRADING-6.0.md.");
        }
        final Resource former = new ClassPathResource("properties/ehcache.xml");
        if (former.exists()) {
            logger.warn(
                    "{} is not read any more. Set the caches that it changed with {}<name>, as"
                            + " docs/UPGRADING-6.0.md describes, and remove it.",
                    former,
                    REGION_PROPERTY_PREFIX);
        }
        final CacheRegionList list = readList();
        cacheManager =
                new InvalidatingCacheManager(
                        list.toRegions(fullCacheListener, RegionTaggedCacheEntryPurger::tagsOf),
                        clusterEnabled ? channel() : null,
                        list.getKeptOnClearAll());
        logger.info(
                "{} caches, {} the other servers of a cluster",
                list.getNames().size(),
                clusterEnabled ? "connected to" : "not connected to");
    }

    private CacheRegionList readList() throws IOException {
        final CacheRegionList list;
        try (InputStream in = regions.getInputStream()) {
            list = CacheRegionList.read(in);
        }
        for (Map.Entry<String, String> own : siteRegions.entrySet()) {
            logger.info(
                    "{} cache {}: {}",
                    list.getNames().contains(own.getKey()) ? "Changed" : "Added",
                    own.getKey(),
                    own.getValue());
        }
        try {
            return list.with(siteRegions);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "A property that starts with "
                            + REGION_PROPERTY_PREFIX
                            + " is wrong. "
                            + e.getMessage(),
                    e);
        }
    }

    private InvalidationChannel channel() throws Exception {
        return new InvalidationChannel(transport(), clearOnMerge);
    }

    private InvalidationTransport transport() throws Exception {
        switch (transport) {
            case JGROUPS:
                return new JGroupsInvalidationTransport(
                        jgroupsConfiguration, JGroupsInvalidationTransport.DEFAULT_CLUSTER_NAME);
            case DATABASE:
                return new DatabaseInvalidationTransport(
                        dataSource,
                        Duration.ofMillis(pollMillis),
                        DatabaseInvalidationTransport.DEFAULT_KEEP);
            default:
                throw new IllegalStateException(
                        "org.apereo.portal.cache.cluster.transport is "
                                + transport
                                + ", and has to be jgroups or database");
        }
    }

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        fullCacheListener.healthReporter =
                event.getApplicationContext()
                        .getBeanProvider(CacheHealthReporterService.class)
                        .getIfAvailable();
    }

    @Override
    public InvalidatingCacheManager getObject() {
        return cacheManager;
    }

    @Override
    public Class<?> getObjectType() {
        return InvalidatingCacheManager.class;
    }

    @Override
    public void destroy() {
        if (cacheManager != null) {
            cacheManager.close();
        }
    }

    /**
     * Reports a cache too small for its contents. It runs within the cache's removal of an entry,
     * so it must not wait for a lock. That is why it doesn't look the reporter up itself: Spring's
     * own lock is held during startup.
     */
    private static final class FullCacheListener implements EvictionListener {
        /** Null until the application context is ready. */
        private volatile CacheHealthReporterService healthReporter;

        @Override
        public void evicted(String region, Object key, Object value) {
            final CacheHealthReporterService reporter = healthReporter;
            if (reporter != null) {
                reporter.reportCacheSizeNotLargeEnough(region);
            }
        }
    }
}
