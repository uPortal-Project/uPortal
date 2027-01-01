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
import java.util.Collections;
import java.util.Set;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Removes the entries with a tag from every cache that has {@code tagged} in
 * cache-regions.properties. A cache that sends its removals to the other servers of a cluster
 * removes the entries there too, if its entries can have a tag of that type. The others get no
 * message: an entity manager's tag, for one, is purged on every request and is in local caches
 * only.
 *
 * @since 6.0
 */
@Service
public class RegionTaggedCacheEntryPurger implements TaggedCacheEntryPurger {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private InvalidatingCacheManager cacheManager;

    @Autowired
    public void setCacheManager(InvalidatingCacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Override
    public int purgeCacheEntries(CacheEntryTag tag) {
        int purged = 0;
        for (String name : cacheManager.getCacheNames()) {
            final InvalidatingCache cache = cacheManager.getCache(name);
            if (cache != null && cache.getRegion().getTagger() != null) {
                final Set<String> types = cache.getRegion().getTagTypes();
                final int removed =
                        types.isEmpty() || types.contains(tag.getTagType())
                                ? cache.evictTagged(tag)
                                : cache.removeTaggedLocally(tag);
                logger.debug("Removed {} entries from {} for tag {}", removed, name, tag);
                purged += removed;
            }
        }
        return purged;
    }

    /** The tags of an entry: its key's, or else its value's. */
    public static Collection<?> tagsOf(Object key, Object value) {
        final Object tagged = key instanceof TaggedCacheEntry ? key : value;
        final Set<CacheEntryTag> tags =
                tagged instanceof TaggedCacheEntry ? ((TaggedCacheEntry) tagged).getTags() : null;
        return tags == null ? Collections.emptySet() : tags;
    }
}
