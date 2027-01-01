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
package org.apereo.portal.layout.dlm;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The audience of a fragment names a group that isn't found, for example because it was deleted.
 * Nobody can tell who is a member, so the answer isn't "no": under a NOT, that would show the
 * fragment to more people than before.
 *
 * <p>This is not for a group that is found and whose source then fails to answer who is a member.
 * Some group stores answer "no" in that case.
 */
public class MissingGroupException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final Set<String> groups;

    public MissingGroupException(String groupName, String groupKey) {
        this(
                Collections.singleton(
                        "The group '" + groupName + "' (key " + groupKey + ") wasn't found"));
    }

    private MissingGroupException(Set<String> groups) {
        super(String.join(". ", groups));
        this.groups = Collections.unmodifiableSet(groups);
    }

    /** An exception for the groups of both. The other one can be null. */
    public MissingGroupException and(MissingGroupException other) {
        if (other == null) {
            return this;
        }
        final Set<String> both = new LinkedHashSet<>(other.groups);
        both.addAll(groups);
        return new MissingGroupException(both);
    }

    /** One sentence for each missing group */
    public Set<String> getGroups() {
        return groups;
    }
}
