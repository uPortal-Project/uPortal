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
package org.apereo.portal.cache.invalidation;

/**
 * What a cache region sends to the other nodes of a cluster. Only a {@link #COPY} region sends a
 * put of a new key.
 */
public enum ReplicationMode {
    /** Nothing. Each node keeps its own entries. */
    LOCAL,
    /**
     * Removals and clears. A put that replaces an entry stays on its node, as with {@code
     * replicateUpdates=false} in uPortal 5's {@code ehcache.xml}.
     */
    REMOVALS,
    /**
     * Removals, clears, and a removal for each put that replaced an entry, as with {@code
     * replicateUpdates=true, replicateUpdatesViaCopy=false} in uPortal 5's {@code ehcache.xml}.
     */
    INVALIDATE,
    /**
     * Removals, clears, and a copy of each put, new or replacing, as with {@code
     * replicatePuts=true, replicateUpdates=true, replicateUpdatesViaCopy=true}. For Hibernate's
     * update timestamps regions, where a missing entry reads as "table unchanged" and a removal
     * would hide a change.
     */
    COPY
}
