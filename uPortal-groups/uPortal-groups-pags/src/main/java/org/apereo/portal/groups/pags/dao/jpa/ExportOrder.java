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
package org.apereo.portal.groups.pags.dao.jpa;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/**
 * The order of the members, test groups and tests of a PAGS group. It depends only on what is in
 * the database, so two exports of the same data are the same file.
 *
 * <p>It is the order in which uPortal 5 exported them, because sites compare their exports in
 * version control. There it was the order of a {@link HashMap} with a hash of the content.
 */
final class ExportOrder {
    private ExportOrder() {}

    /**
     * @param id orders items with the same hash, and those that share a bucket of the map
     * @param hash must depend only on the content
     */
    static <T> Set<T> of(Collection<T> items, ToLongFunction<T> id, ToIntFunction<T> hash) {
        final List<T> byId = new ArrayList<>(items);
        byId.sort(Comparator.comparingLong(id));
        // Grows from the default size, as the sets that Hibernate filled did
        final Map<Integer, List<T>> byHash = new HashMap<>();
        for (T item : byId) {
            // computeIfAbsent would add to the start of a bucket. A HashSet adds to its end.
            final int key = hash.applyAsInt(item);
            List<T> sameHash = byHash.get(key);
            if (sameHash == null) {
                sameHash = new ArrayList<>();
                byHash.put(key, sameHash);
            }
            sameHash.add(item);
        }
        final Set<T> ordered = new LinkedHashSet<>();
        byHash.values().forEach(ordered::addAll);
        return ordered;
    }
}
