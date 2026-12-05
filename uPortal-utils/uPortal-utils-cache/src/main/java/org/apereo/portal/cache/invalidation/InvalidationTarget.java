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

/** The local caches that {@link InvalidationChannel} applies the other nodes' batches to. */
interface InvalidationTarget {

    /** Removes the key from this node's region, without sending anything. */
    void remove(String region, Object key);

    /** Removes the region's entries tagged {@code tag} on this node, without sending anything. */
    void removeTagged(String region, Object tag);

    /** Puts another node's value into this node's region, without sending anything. */
    void put(String region, Object key, Object value);

    /** Whether this node's region copies its puts ({@link ReplicationMode#COPY}). */
    boolean copies(String region);

    /** Empties this node's region, without sending anything. */
    void clear(String region);

    /** Empties every region of this node but the excluded ones, without sending anything. */
    void clearAll();
}
