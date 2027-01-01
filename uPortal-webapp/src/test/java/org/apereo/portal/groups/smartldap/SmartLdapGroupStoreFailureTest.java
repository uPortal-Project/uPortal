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
package org.apereo.portal.groups.smartldap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Collections;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.Test;

public class SmartLdapGroupStoreFailureTest {

    /** The directory was never there, so the store has no groups at all. */
    @Test
    public void aTreeThatCannotBeBuiltIsAFailureOfTheSource() {
        final SmartLdapGroupStore store = new SmartLdapGroupStore();

        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            assertNull(store.find("cn=staff"));
            assertEquals(Collections.singleton("SmartLdap"), failures.getSources());
        }
    }
}
