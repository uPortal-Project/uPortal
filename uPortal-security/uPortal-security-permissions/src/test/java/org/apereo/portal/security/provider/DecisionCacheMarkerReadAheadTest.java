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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.apereo.portal.utils.ReadAhead;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCache;

public class DecisionCacheMarkerReadAheadTest {

    private String parent = "old";

    /** Another node that changes a group removes the marker here, and nothing else. */
    @Test
    public void aNewMarkerDropsWhatWasReadBeforeIt() {
        final ConcurrentMapCache cache = new ConcurrentMapCache(DecisionCacheMarker.CACHE_NAME);
        final DecisionCacheMarker marker = new DecisionCacheMarker(cache);
        final Function<List<String>, Map<String, List<String>>> reader =
                names -> Map.of("a", List.of(parent), "b", List.of(parent));
        try (ReadAhead ahead = ReadAhead.of(List.of("a", "b"))) {
            marker.current();
            assertEquals(List.of("old"), ReadAhead.find(this, "a", reader));

            parent = "new";
            marker.current();
            assertEquals(List.of("old"), ReadAhead.find(this, "b", reader));

            cache.evict(DecisionCacheMarker.KEY);
            marker.current();
            assertEquals(List.of("new"), ReadAhead.find(this, "b", reader));
        }
    }
}
