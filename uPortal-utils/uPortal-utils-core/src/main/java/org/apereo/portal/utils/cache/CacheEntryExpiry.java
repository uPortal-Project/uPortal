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

import org.springframework.cache.Cache;

/**
 * Per-entry expiry, which Spring's {@link Cache} doesn't have. The portlet output caches and the
 * Soffit response cache keep some entries for a shorter time than the cache's own settings, as the
 * portlet or the remote service asks. Each cache provider supplies an implementation.
 *
 * @since 6.0
 */
public interface CacheEntryExpiry {

    /**
     * @return the time to live that the cache gives its entries, in seconds, or 0 if it sets none
     */
    long getTimeToLiveSeconds(Cache cache);

    /** Stores the value so that it expires after the given number of seconds. */
    void putWithTimeToLive(Cache cache, Object key, Object value, int timeToLiveSeconds);
}
