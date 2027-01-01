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
package org.apereo.portal.events.aggr.tabs;

import com.google.common.base.Function;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apereo.portal.events.aggr.BaseMappingLookupDao;
import org.apereo.portal.jpa.BaseAggrEventsJpaDao;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.jpa.OpenEntityManager;
import org.apereo.portal.jpa.cache.EntityManagerCache;
import org.apereo.portal.utils.Tuple;
import org.apereo.portal.utils.cache.CacheKey;
import org.apereo.portal.utils.cache.CacheLookup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Repository;

/** JPA dao to manage aggregated tab mappings */
@Repository
public class JpaAggregatedTabLookupDao extends BaseMappingLookupDao
        implements AggregatedTabLookupDao {
    private static final Pattern DLM_NODE = Pattern.compile("^u(\\d+)l(\\d+)s(\\d+)$");

    private CriteriaQuery<AggregatedTabMappingImpl> findAllTabMappingsQuery;

    private EntityManagerCache entityManagerCache;
    private JdbcOperations portalJdbcOperations;
    static final String LAYOUT_NODE_ID_NAME_RESOLUTION_CACHE_NAME =
            "org.apereo.portal.events.aggr.tabrender.TabRenderAggregator.layoutNodeIdNameResolver";

    private Cache layoutNodeIdNameResolutionCache;

    @Autowired
    public void setCacheManager(CacheManager cacheManager) {
        this.setLayoutNodeIdNameResolutionCache(
                CacheLookup.requireCache(cacheManager, LAYOUT_NODE_ID_NAME_RESOLUTION_CACHE_NAME));
    }

    public void setLayoutNodeIdNameResolutionCache(Cache layoutNodeIdNameResolutionCache) {
        this.layoutNodeIdNameResolutionCache = layoutNodeIdNameResolutionCache;
    }

    @Autowired
    @Qualifier(BasePortalJpaDao.PERSISTENCE_UNIT_NAME)
    public void setPortalJdbcOperations(JdbcOperations portalJdbcOperations) {
        this.portalJdbcOperations = portalJdbcOperations;
    }

    @Autowired
    public void setEntityManagerCache(EntityManagerCache entityManagerCache) {
        this.entityManagerCache = entityManagerCache;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        this.findAllTabMappingsQuery =
                this.createCriteriaQuery(
                        new Function<CriteriaBuilder, CriteriaQuery<AggregatedTabMappingImpl>>() {
                            @Override
                            public CriteriaQuery<AggregatedTabMappingImpl> apply(
                                    CriteriaBuilder cb) {
                                final CriteriaQuery<AggregatedTabMappingImpl> criteriaQuery =
                                        cb.createQuery(AggregatedTabMappingImpl.class);
                                criteriaQuery.from(AggregatedTabMappingImpl.class);
                                return criteriaQuery;
                            }
                        });
    }

    @OpenEntityManager(unitName = BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME)
    @Override
    public AggregatedTabMapping getMappedTabForLayoutId(String layoutNodeId) {
        final Tuple<String, String> resolveTabName = this.resolveTabName(layoutNodeId);
        return getTabMapping(resolveTabName.first, resolveTabName.second);
    }

    @OpenEntityManager(unitName = BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME)
    @Override
    public AggregatedTabMapping getTabMapping(final String fragmentName, final String tabName) {
        final CacheKey key = CacheKey.build(this.getClass().getName(), fragmentName, tabName);

        AggregatedTabMapping tabMapping =
                this.entityManagerCache.get(BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME, key);
        if (tabMapping != null) {
            return tabMapping;
        }

        tabMapping = findTabMapping(fragmentName, tabName);
        if (tabMapping == null) {
            tabMapping =
                    this.findOrCreateMapping(
                            () -> findTabMapping(fragmentName, tabName),
                            () -> new AggregatedTabMappingImpl(fragmentName, tabName));
        }
        this.entityManagerCache.put(BaseAggrEventsJpaDao.PERSISTENCE_UNIT_NAME, key, tabMapping);
        return tabMapping;
    }

    private AggregatedTabMapping findTabMapping(String fragmentName, String tabName) {
        final NaturalIdQuery<AggregatedTabMappingImpl> query =
                this.createNaturalIdQuery(AggregatedTabMappingImpl.class);
        query.using(AggregatedTabMappingImpl_.fragmentName, fragmentName);
        query.using(AggregatedTabMappingImpl_.tabName, tabName);
        return query.load();
    }

    @Override
    public Set<AggregatedTabMapping> getTabMappings() {
        final TypedQuery<AggregatedTabMappingImpl> cachedQuery =
                this.createCachedQuery(this.findAllTabMappingsQuery);
        cachedQuery.setFlushMode(FlushModeType.COMMIT);

        return new LinkedHashSet<AggregatedTabMapping>(cachedQuery.getResultList());
    }

    protected final Tuple<String, String> resolveTabName(final String targetedLayoutNodeId) {
        if (targetedLayoutNodeId == null) {
            // No layout node id, return null placeholder. A cache key can't be null (MOD-I225).
            return new Tuple<String, String>(
                    AggregatedTabMapping.MISSING_TAB_FRAGMENT_NAME,
                    AggregatedTabMapping.MISSING_TAB_NAME);
        }

        // Check the cache first
        final Cache.ValueWrapper cached = layoutNodeIdNameResolutionCache.get(targetedLayoutNodeId);
        if (cached != null) {
            return (Tuple<String, String>) cached.get();
        }

        final String fragmentName;
        final String tabName;
        final Matcher nodeIdMatcher = DLM_NODE.matcher(targetedLayoutNodeId);
        if (nodeIdMatcher.matches()) {
            final int userId = Integer.parseInt(nodeIdMatcher.group(1));
            final int layoutId = Integer.parseInt(nodeIdMatcher.group(2));
            final int nodeId = Integer.parseInt(nodeIdMatcher.group(3));

            final List<String> tabNameResult =
                    this.portalJdbcOperations.queryForList(
                            "SELECT NAME FROM UP_LAYOUT_STRUCT where USER_ID = ? AND LAYOUT_ID = ? AND STRUCT_ID = ?",
                            String.class,
                            userId,
                            layoutId,
                            nodeId);
            if (tabNameResult.isEmpty()) {
                // No tab name found, fall back to using the bare layout node id
                tabName = targetedLayoutNodeId;
            } else {
                // Use the found tab name
                tabName = tabNameResult.iterator().next();
            }

            final List<String> userNameResult =
                    this.portalJdbcOperations.queryForList(
                            "SELECT USER_NAME FROM UP_USER WHERE USER_ID=?", String.class, userId);
            if (userNameResult.isEmpty()) {
                // No user name found, use the missing user placeholder
                fragmentName = AggregatedTabMapping.MISSING_USER_FRAGMENT_NAME;
            } else {
                // Use the found user name
                fragmentName = userNameResult.iterator().next();
            }
        } else {
            // Node isn't from DLM return personal placeholder
            fragmentName = AggregatedTabMapping.PERSONAL_TAB_FRAGMENT_NAME;
            tabName = AggregatedTabMapping.PERSONAL_TAB_NAME;
        }

        // cache the resolution
        final Tuple<String, String> tuple = new Tuple<String, String>(fragmentName, tabName);
        layoutNodeIdNameResolutionCache.put(targetedLayoutNodeId, tuple);
        return tuple;
    }

    @Override
    public AggregatedTabMapping getTabMapping(long tabMappingId) {
        return this.getEntityManager().find(AggregatedTabMappingImpl.class, tabMappingId);
    }
}
