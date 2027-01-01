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
package org.apereo.portal.concurrency.caching;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.management.ObjectName;
import org.junit.jupiter.api.Test;

/** The JMX name escaping of {@link RequestCacheAspect}. */
public class RequestCacheAspectMbeanNameTest {

    @Test
    public void nameCharactersAreReplacedWithPeriods() throws Exception {
        final String signature = "List Dao.find(String,int)\nkey=value";
        final String safe = RequestCacheAspect.mbeanSafe(signature);

        assertEquals("List Dao.find(String.int).key.value", safe);
        // The result is valid in an ObjectName value
        new ObjectName("uPortal:section=Cache,RequestCache=RequestCache,name=" + safe);
    }

    @Test
    public void nullBecomesEmpty() {
        assertEquals("", RequestCacheAspect.mbeanSafe(null));
    }
}
