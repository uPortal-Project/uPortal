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
package org.apereo.portal.attribute;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The answer to a search for people.
 *
 * @param people who was found
 * @param complete false if more people match, because the source has a limit
 * @since 6.0
 */
public record PeopleFound(Set<PersonAttributes> people, boolean complete) {

    private static final PeopleFound NOBODY = new PeopleFound(Collections.emptySet(), true);

    public PeopleFound {
        people = Collections.unmodifiableSet(new LinkedHashSet<>(people));
    }

    /** Everybody who matches. */
    public static PeopleFound all(Set<? extends PersonAttributes> people) {
        return new PeopleFound(new LinkedHashSet<>(people), true);
    }

    public static PeopleFound nobody() {
        return NOBODY;
    }
}
