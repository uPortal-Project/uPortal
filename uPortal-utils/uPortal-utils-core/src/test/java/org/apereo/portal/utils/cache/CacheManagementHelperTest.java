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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import org.junit.Before;
import org.junit.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/** The Cache Manager portlet's helper, on Spring caches and a statistics provider. */
public class CacheManagementHelperTest {

    private final ConcurrentMapCacheManager cacheManager =
            new ConcurrentMapCacheManager("alpha", "Beta", "kept");
    private final CacheManagementHelper helper = new CacheManagementHelper();
    private final CacheDetails alphaDetails =
            new CacheDetails(1, 2, 3, 4, 5, 6, 7, 8, "Best Effort");

    @Before
    public void setUp() {
        helper.setCacheManager(cacheManager);
        helper.setStatisticsProvider(
                new CacheStatisticsProvider() {
                    @Override
                    public Collection<String> getCacheNames() {
                        return Arrays.asList("Beta", "alpha", "stopped", "kept");
                    }

                    @Override
                    public CacheManagementHelper.CacheStatistics getStatistics(String name) {
                        if ("stopped".equals(name)) {
                            return null;
                        }
                        final CacheManagementHelper.CacheStatistics result =
                                new CacheManagementHelper.CacheStatistics();
                        result.size = name.length();
                        return result;
                    }

                    @Override
                    public CacheDetails getDetails(String name) {
                        return "alpha".equals(name) ? alphaDetails : null;
                    }

                    @Override
                    public boolean isKeptOnClearAll(String name) {
                        return "kept".equals(name);
                    }
                });
        cacheManager.getCache("alpha").put("k", "v");
        cacheManager.getCache("Beta").put("k", "v");
        cacheManager.getCache("kept").put("k", "v");
    }

    @Test
    public void listsRunningCachesInCaseInsensitiveOrder() {
        final Map<String, CacheManagementHelper.CacheStatistics> all =
                helper.getAllCacheStatistics();
        assertEquals(Arrays.asList("alpha", "Beta", "kept"), Arrays.asList(all.keySet().toArray()));
        assertEquals(5, all.get("alpha").getSize());
    }

    @Test
    public void detailsComeFromTheProvider() {
        assertSame(alphaDetails, helper.getCacheStatistics("alpha"));
        assertNull(helper.getCacheStatistics("unknown"));
    }

    @Test
    public void clearCacheEmptiesOnlyThatCache() {
        helper.clearCache("alpha");
        helper.clearCache("unknown"); // ignored
        assertNull(cacheManager.getCache("alpha").get("k"));
        assertNotNull(cacheManager.getCache("Beta").get("k"));
    }

    @Test
    public void aKeptCacheCanBeClearedByName() {
        helper.clearCache("kept");
        assertNull(cacheManager.getCache("kept").get("k"));
        assertNotNull(cacheManager.getCache("alpha").get("k"));
    }

    @Test
    public void clearAllCachesEmptiesEveryListedCacheButTheKeptOnes() {
        helper.clearAllCaches();
        assertNull(cacheManager.getCache("alpha").get("k"));
        assertNull(cacheManager.getCache("Beta").get("k"));
        assertNotNull(cacheManager.getCache("kept").get("k"));
    }
}
