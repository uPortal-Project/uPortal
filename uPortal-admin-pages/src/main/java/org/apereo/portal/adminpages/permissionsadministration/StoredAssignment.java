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
package org.apereo.portal.adminpages.permissionsadministration;

import java.util.Comparator;
import java.util.Locale;

/** A permission that a person or group was granted or denied on a target. */
public final class StoredAssignment {

    static final Comparator<StoredAssignment> BY_NAME =
            Comparator.comparing(StoredAssignment::getPrincipalName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(StoredAssignment::getTargetName, String.CASE_INSENSITIVE_ORDER);

    private final String principal;
    private final String principalName;
    private final String target;
    private final String targetName;
    private final String type;

    StoredAssignment(
            String principal, String principalName, String target, String targetName, String type) {
        this.principal = principal;
        this.principalName = principalName;
        this.target = target;
        this.targetName = targetName;
        this.type = type;
    }

    /** The principal string, such as {@code 3.local.1}. */
    public String getPrincipal() {
        return principal;
    }

    public String getPrincipalName() {
        return principalName;
    }

    public String getTarget() {
        return target;
    }

    public String getTargetName() {
        return targetName;
    }

    /** {@code GRANT} or {@code DENY}. */
    public String getType() {
        return type;
    }

    /** The key of the message for the type. */
    public String getTypeKey() {
        return type.toLowerCase(Locale.ROOT);
    }

    boolean contains(String text) {
        final String lower = text.toLowerCase(Locale.ROOT);
        return principalName.toLowerCase(Locale.ROOT).contains(lower)
                || targetName.toLowerCase(Locale.ROOT).contains(lower);
    }
}
