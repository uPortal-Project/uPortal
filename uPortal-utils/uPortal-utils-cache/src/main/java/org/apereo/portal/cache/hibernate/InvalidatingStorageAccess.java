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

import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.hibernate.cache.spi.access.SoftLock;
import org.hibernate.cache.spi.support.DomainDataStorageAccess;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.Cache;

/** One Hibernate region's reads and writes, on an {@link InvalidatingCache}. */
final class InvalidatingStorageAccess implements DomainDataStorageAccess {

    private final InvalidatingCache cache;

    InvalidatingStorageAccess(InvalidatingCache cache) {
        this.cache = cache;
    }

    @Override
    public @Nullable Object getFromCache(Object key, SharedSessionContractImplementor session) {
        final Cache.ValueWrapper value = cache.get(key);
        return value == null ? null : value.get();
    }

    @Override
    public void putIntoCache(Object key, Object value, SharedSessionContractImplementor session) {
        if (value instanceof SoftLock) {
            // Hibernate locks the entry before a change. After the commit it puts the new state, or
            // another lock when the first one is gone, as after a late removal from another node.
            // That lock replaces nothing here, but another node may have cached the old state.
            cache.putAndRemoveElsewhere(key, value);
        } else {
            cache.put(key, value);
        }
    }

    @Override
    public void removeFromCache(Object key, SharedSessionContractImplementor session) {
        cache.evict(key);
    }

    @Override
    public void clearCache(SharedSessionContractImplementor session) {
        cache.clear();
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
