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

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Keeps a request from storing the parent groups of a member, or an answer that they are made of,
 * if that member signed in since it began to read.
 *
 * <p>It only counts for a {@link Read} of the same member. Sign-ins of others don't keep an answer
 * out of the cache.
 */
public final class ParentGroupsCacheGuard {

    private static final Set<Read> reads = Collections.newSetFromMap(new IdentityHashMap<>());

    private ParentGroupsCacheGuard() {}

    /** The groups of one member are being read. */
    public static final class Read implements AutoCloseable {
        private final Object member;
        private boolean outdated;

        private Read(Object member) {
            this.member = member;
        }

        /** Runs the put if the answer isn't outdated. */
        public void store(Runnable put) {
            synchronized (ParentGroupsCacheGuard.class) {
                if (!outdated) {
                    put.run();
                }
            }
        }

        @Override
        public void close() {
            synchronized (ParentGroupsCacheGuard.class) {
                reads.remove(this);
            }
        }
    }

    public static synchronized Read read(Object member) {
        final Read read = new Read(member);
        reads.add(read);
        return read;
    }

    public static synchronized void forget(Object member, Runnable evictions) {
        for (Read read : reads) {
            if (member.equals(read.member)) {
                read.outdated = true;
            }
        }
        evictions.run();
    }
}
