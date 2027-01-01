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

import java.util.function.LongSupplier;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.hibernate.cache.spi.support.StorageAccess;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.jspecify.annotations.Nullable;

/**
 * The times of the last change of each table. Hibernate uses a cached query result only when its
 * session started after that time.
 *
 * <p>Hibernate writes a time twice for each change. Before the change it writes a mark, 60 seconds
 * ahead, so that no cached result of the table is used until the commit. After the commit it writes
 * the current time. A mark stays on this node: the others would keep the later time, and not use
 * their results for a minute. They don't need it. A result that another node read before the commit
 * is from a session that started before the commit's time arrives there, and that node stores the
 * time of arrival by its own clock.
 */
final class TimestampsStorageAccess implements StorageAccess {

    private final InvalidatingCache cache;
    private final LongSupplier clock;

    /**
     * @param clock the clock of Hibernate's sessions
     */
    TimestampsStorageAccess(InvalidatingCache cache, LongSupplier clock) {
        this.cache = cache;
        this.clock = clock;
        cache.useClock(clock);
    }

    @Override
    public @Nullable Object getFromCache(Object key, SharedSessionContractImplementor session) {
        return cache.get(key, Object.class);
    }

    @Override
    public void putIntoCache(Object key, Object value, SharedSessionContractImplementor session) {
        if ((Long) value > clock.getAsLong()) {
            cache.putHere(key, value);
        } else {
            cache.putNow(key);
        }
    }

    @Override
    public boolean contains(Object key) {
        return cache.get(key) != null;
    }

    @Override
    public void evictData() {
        cache.clear();
    }

    @Override
    public void evictData(Object key) {
        cache.evict(key);
    }

    @Override
    public void release() {
        // The region's cache belongs to the manager
    }
}
