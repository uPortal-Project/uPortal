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
package org.apereo.portal.cache.hibernate;

import java.util.List;
import java.util.Map;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.hibernate.boot.spi.SessionFactoryOptions;
import org.hibernate.cache.CacheException;
import org.hibernate.cache.cfg.spi.DomainDataRegionBuildingContext;
import org.hibernate.cache.cfg.spi.DomainDataRegionConfig;
import org.hibernate.cache.cfg.spi.NaturalIdDataCachingConfig;
import org.hibernate.cache.spi.AbstractRegionFactory;
import org.hibernate.cache.spi.DomainDataRegion;
import org.hibernate.cache.spi.RegionFactory;
import org.hibernate.cache.spi.access.NaturalIdDataAccess;
import org.hibernate.cache.spi.support.DomainDataRegionTemplate;
import org.hibernate.cache.spi.support.DomainDataStorageAccess;
import org.hibernate.cache.spi.support.NaturalIdReadOnlyAccess;
import org.hibernate.cache.spi.support.RegionFactoryTemplate;
import org.hibernate.cache.spi.support.RegionNameQualifier;
import org.hibernate.cache.spi.support.StorageAccess;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.jspecify.annotations.Nullable;

/**
 * Hibernate's second-level cache over the regions of an {@link InvalidatingCacheManager}. Each
 * entity, collection, natural id, query results and timestamps region is a cache of the manager, so
 * it replicates as its region says, and a clear after a merge reaches it with the rest.
 *
 * <p>Hibernate takes the factory as an instance in {@code hibernate.cache.region.factory_class}. A
 * region that the manager doesn't have fails the session factory, with the region's name. The
 * default query results and timestamps regions fall back to their pre-5.3 names, as
 * hibernate-jcache does. {@link #releaseFromUse()} leaves the shared manager open.
 */
public class InvalidatingRegionFactory extends RegionFactoryTemplate {

    private static final long serialVersionUID = 1L;

    private final transient InvalidatingCacheManager cacheManager;

    public InvalidatingRegionFactory(InvalidatingCacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Override
    protected void prepareForUse(SessionFactoryOptions settings, Map configValues) {
        // The manager is built and started by its owner
    }

    @Override
    protected void releaseFromUse() {
        // The manager outlives the session factory
    }

    /**
     * Keeps the natural id of a new {@code READ_ONLY} entity out of the cache until somebody loads
     * the entity. Hibernate caches it before the insert has run, and when the insert fails, other
     * sessions find the id of a row that never exists. Its other access types wait as well.
     */
    @Override
    public DomainDataRegion buildDomainDataRegion(
            DomainDataRegionConfig regionConfig, DomainDataRegionBuildingContext buildingContext) {
        verifyStarted();
        return new DomainDataRegionTemplate(
                regionConfig,
                this,
                createDomainDataStorageAccess(regionConfig, buildingContext),
                getImplicitCacheKeysFactory(),
                buildingContext) {
            @Override
            protected NaturalIdDataAccess generateReadOnlyNaturalIdAccess(
                    NaturalIdDataCachingConfig accessConfig) {
                return new NaturalIdReadOnlyAccess(
                        this, getEffectiveKeysFactory(), getCacheStorageAccess(), accessConfig) {
                    @Override
                    public boolean insert(
                            SharedSessionContractImplementor session, Object key, Object value) {
                        return false;
                    }
                };
            }
        };
    }

    @Override
    protected DomainDataStorageAccess createDomainDataStorageAccess(
            DomainDataRegionConfig regionConfig, DomainDataRegionBuildingContext buildingContext) {
        return new InvalidatingStorageAccess(
                cache(regionConfig.getRegionName(), buildingContext.getSessionFactory()));
    }

    @Override
    protected StorageAccess createQueryResultsRegionStorageAccess(
            String regionName, SessionFactoryImplementor sessionFactory) {
        return new InvalidatingStorageAccess(
                defaulted(
                        regionName,
                        sessionFactory,
                        RegionFactory.DEFAULT_QUERY_RESULTS_REGION_UNQUALIFIED_NAME,
                        AbstractRegionFactory.LEGACY_QUERY_RESULTS_REGION_UNQUALIFIED_NAMES));
    }

    @Override
    protected StorageAccess createTimestampsRegionStorageAccess(
            String regionName, SessionFactoryImplementor sessionFactory) {
        final InvalidatingCache times =
                defaulted(
                        regionName,
                        sessionFactory,
                        RegionFactory.DEFAULT_UPDATE_TIMESTAMPS_REGION_UNQUALIFIED_NAME,
                        AbstractRegionFactory.LEGACY_UPDATE_TIMESTAMPS_REGION_UNQUALIFIED_NAMES);
        return new TimestampsStorageAccess(times, this::nextTimestamp);
    }

    private InvalidatingCache defaulted(
            String regionName,
            SessionFactoryImplementor sessionFactory,
            String defaultName,
            List<String> legacyNames) {
        if (defaultName.equals(regionName) && find(regionName, sessionFactory) == null) {
            for (String legacyName : legacyNames) {
                final InvalidatingCache legacy = find(legacyName, sessionFactory);
                if (legacy != null) {
                    return legacy;
                }
            }
        }
        return cache(regionName, sessionFactory);
    }

    private InvalidatingCache cache(String regionName, SessionFactoryImplementor sessionFactory) {
        final InvalidatingCache cache = find(regionName, sessionFactory);
        if (cache == null) {
            throw new CacheException(
                    "No cache region "
                            + qualify(regionName, sessionFactory)
                            + " in the region list");
        }
        return cache;
    }

    private @Nullable InvalidatingCache find(
            String regionName, SessionFactoryImplementor sessionFactory) {
        return cacheManager.getCache(qualify(regionName, sessionFactory));
    }

    private static String qualify(String regionName, SessionFactoryImplementor sessionFactory) {
        return RegionNameQualifier.INSTANCE.qualify(
                regionName, sessionFactory.getSessionFactoryOptions());
    }
}
