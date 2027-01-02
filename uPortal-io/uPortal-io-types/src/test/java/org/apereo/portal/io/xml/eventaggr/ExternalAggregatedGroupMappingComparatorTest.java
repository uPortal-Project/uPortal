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
package org.apereo.portal.io.xml.eventaggr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The order of the groups in an exported file */
public class ExternalAggregatedGroupMappingComparatorTest {

    @Test
    public void sortsByServiceAndThenByName() {
        final List<ExternalAggregatedGroupMapping> sorted =
                new ArrayList<>(
                        List.of(
                                mapping("local", "Students"),
                                mapping("ldap", "b"),
                                mapping("local", null),
                                mapping(null, "z"),
                                mapping("ldap", "a"),
                                mapping("local", "Faculty"),
                                mapping(null, null)));
        Collections.shuffle(sorted);

        sorted.sort(ExternalAggregatedGroupMappingComparator.INSTANCE);

        assertEquals(
                List.of(
                        "null null",
                        "null z",
                        "ldap a",
                        "ldap b",
                        "local null",
                        "local Faculty",
                        "local Students"),
                sorted.stream().map(m -> m.getGroupService() + ' ' + m.getGroupName()).toList());
    }

    private static ExternalAggregatedGroupMapping mapping(String service, String name) {
        final ExternalAggregatedGroupMapping mapping = new ExternalAggregatedGroupMapping();
        mapping.setGroupService(service);
        mapping.setGroupName(name);
        return mapping;
    }
}
