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
package org.apereo.portal.security.provider;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.Element;
import net.sf.ehcache.event.CacheEventListener;

/**
 * Wraps a cache of permission decisions so that it can be cleared when permissions change without a
 * check that began before the change storing its (now stale) answer afterward.
 *
 * <p>A caller reads {@link #generation()} before it computes an answer and stores the answer with
 * {@link #putIfCurrent(long, Element)}. {@link #clear()} advances the generation, so a put from an
 * earlier generation is dropped. Removals replicated from other servers also advance the
 * generation, because they reach this cache as a <code>removeAll</code> event.
 */
final class PermissionDecisionCache {

    private final Ehcache cache;
    private final AtomicLong generation = new AtomicLong();
    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    PermissionDecisionCache(Ehcache cache) {
        this.cache = cache;
        this.cache.getCacheEventNotificationService().registerListener(new RemoveAllListener());
    }

    Element get(Object key) {
        return cache.get(key);
    }

    long generation() {
        return generation.get();
    }

    /** Stores the element unless the cache was cleared after {@code generation} was read. */
    void putIfCurrent(long expectedGeneration, Element element) {
        lock.readLock().lock();
        try {
            if (generation.get() == expectedGeneration) {
                cache.put(element);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Removes every entry, here and (when the cache replicates removals) on other servers. */
    void clear() {
        lock.writeLock().lock();
        try {
            generation.incrementAndGet();
            cache.removeAll();
        } finally {
            lock.writeLock().unlock();
        }
    }

    private final class RemoveAllListener implements CacheEventListener {
        @Override
        public void notifyRemoveAll(Ehcache ignored) {
            generation.incrementAndGet();
        }

        @Override
        public void notifyElementRemoved(Ehcache c, Element e) {}

        @Override
        public void notifyElementPut(Ehcache c, Element e) {}

        @Override
        public void notifyElementUpdated(Ehcache c, Element e) {}

        @Override
        public void notifyElementExpired(Ehcache c, Element e) {}

        @Override
        public void notifyElementEvicted(Ehcache c, Element e) {}

        @Override
        public void dispose() {}

        @Override
        public Object clone() throws CloneNotSupportedException {
            throw new CloneNotSupportedException();
        }
    }
}
