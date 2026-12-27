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

import java.util.Collection;

/**
 * Size and hit counts of the portal's caches, for the Cache Manager portlet. Spring's {@link
 * org.springframework.cache.Cache} has no statistics, so each cache provider supplies its own
 * implementation.
 *
 * @since 6.0
 */
public interface CacheStatisticsProvider {

    /**
     * @return the names of the running caches this provider reports on
     */
    Collection<String> getCacheNames();

    /**
     * @return the summary of the named cache, or null if it doesn't exist or isn't running
     */
    CacheManagementHelper.CacheStatistics getStatistics(String cacheName);

    /**
     * @return the details of the named cache, or null if it doesn't exist or isn't running
     */
    CacheDetails getDetails(String cacheName);

    /**
     * @return whether the named cache keeps its entries when all caches are cleared
     */
    default boolean isKeptOnClearAll(String cacheName) {
        return false;
    }
}
