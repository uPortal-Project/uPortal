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

import java.util.Comparator;

/** Sort group mappings by their service and then by their name, those without one first */
public class ExternalAggregatedGroupMappingComparator
        implements Comparator<ExternalAggregatedGroupMapping> {
    private static final Comparator<String> NULLS_FIRST =
            Comparator.nullsFirst(Comparator.naturalOrder());

    public static final ExternalAggregatedGroupMappingComparator INSTANCE =
            new ExternalAggregatedGroupMappingComparator();

    private final Comparator<ExternalAggregatedGroupMapping> order =
            Comparator.comparing(ExternalAggregatedGroupMapping::getGroupService, NULLS_FIRST)
                    .thenComparing(ExternalAggregatedGroupMapping::getGroupName, NULLS_FIRST);

    private ExternalAggregatedGroupMappingComparator() {}

    @Override
    public int compare(ExternalAggregatedGroupMapping o1, ExternalAggregatedGroupMapping o2) {
        return order.compare(o1, o2);
    }
}
