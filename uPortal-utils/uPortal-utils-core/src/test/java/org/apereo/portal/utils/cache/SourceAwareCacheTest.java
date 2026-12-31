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

import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

public class SourceAwareCacheTest {

    private final ConcurrentMapCacheManager cacheManager =
            new ConcurrentMapCacheManager("answers", "answers.incomplete");
    private final SourceAwareCache cache = SourceAwareCache.require(cacheManager, "answers");

    @Test
    public void anIncompleteAnswerComesBackWithItsNote() {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            SourceFailures.add("ldap", new IllegalStateException("refused"));
            cache.put("zoe", "no groups", failures);
        }
        assertNull(cacheManager.getCache("answers").get("zoe"));

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals("no groups", cache.get("zoe").get());
            assertEquals(Collections.singleton("ldap"), failures.getSources());
        }
    }

    @Test
    public void aCompleteAnswerComesFirst() {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            cache.put("zoe", "staff", failures);
            SourceFailures.add("ldap", new IllegalStateException("refused"));
            cache.put("zoe", "no groups", failures);
        }

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertEquals("staff", cache.get("zoe").get());
            assertTrue(failures.isEmpty());
        }
        cache.evict("zoe");
        assertNull(cache.get("zoe"));
    }
}
