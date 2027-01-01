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
package org.apereo.portal.groups;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apereo.portal.utils.ReadAhead;
import org.springframework.cache.Cache;

/**
 * Keeps a reader from storing parent groups, or an answer that they are made of or that is made of
 * them, that it read before a change. A reader takes the count of changes before it reads, and
 * stores what it read only if nothing changed since then that its answer depends on. A change
 * raises the count and evicts the entries in one step, after its commit.
 *
 * <p>The guard is one for all caches of parent groups on this server. A change of a group counts
 * for every reader, and costs the others nothing but the cache entry. A sign-in counts only for the
 * readers of that person's groups. The guard doesn't cover changes on other servers.
 *
 * <p>Both also drop what was read ahead ({@link ReadAhead#changed()}).
 */
public final class ParentGroupsCacheGuard {

    /** With more sign-ins than this during one read, the answer of the read isn't stored. */
    static final int MAX_MEMBERS = 10_000;

    /** Not the class, which other code could lock too */
    private static final Object LOCK = new Object();

    private static long changes = 0;
    private static long lastForEveryone = 0;

    /** The last change of each member, the oldest first */
    private static final Map<String, Long> LAST_BY_MEMBER = new LinkedHashMap<>();

    private ParentGroupsCacheGuard() {}

    /** Whether the current thread is inside a step of the guard. Tests ask this. */
    public static boolean inStep() {
        return Thread.holdsLock(LOCK);
    }

    public static long changes() {
        synchronized (LOCK) {
            return changes;
        }
    }

    static void putIfUnchanged(Cache cache, Object key, Object value, long since) {
        runIfUnchanged(() -> cache.put(key, value), since);
    }

    static void runIfUnchanged(Runnable put, long since) {
        synchronized (LOCK) {
            if (lastForEveryone <= since) {
                put.run();
            }
        }
    }

    /** For the groups of a member, which also change with a sign-in. */
    public static void runIfUnchanged(String memberKey, Runnable put, long since) {
        synchronized (LOCK) {
            if (LAST_BY_MEMBER.getOrDefault(memberKey, 0L) <= since) {
                runIfUnchanged(put, since);
            }
        }
    }

    static void changed(Runnable evictions) {
        synchronized (LOCK) {
            lastForEveryone = ++changes;
            LAST_BY_MEMBER.clear();
            evictions.run();
            ReadAhead.changed(); // After the evictions, because it can come from those entries
        }
    }

    public static void memberChanged(String memberKey, Runnable evictions) {
        synchronized (LOCK) {
            LAST_BY_MEMBER.remove(memberKey);
            LAST_BY_MEMBER.put(memberKey, ++changes);
            if (LAST_BY_MEMBER.size() > MAX_MEMBERS) {
                // Without its entry, a change has to count for everyone
                final String oldest = LAST_BY_MEMBER.keySet().iterator().next();
                lastForEveryone = LAST_BY_MEMBER.remove(oldest);
            }
            evictions.run();
            ReadAhead.changed();
        }
    }
}
