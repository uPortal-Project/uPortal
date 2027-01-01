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
package org.apereo.portal.adminpages.customgroup;

import java.io.Serializable;
import java.util.List;
import org.apereo.portal.adminpages.entityselector.EntitySelection;

/** A group whose members follow from other groups, until the user saves it. */
class CustomGroupDraft implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String parentKey;
    private final String returnTo;
    private final EntitySelection includes;
    private final EntitySelection excludes;
    private String name;
    private List<List<String>> reviewed = List.of();

    CustomGroupDraft(
            String parentKey,
            String returnTo,
            String name,
            EntitySelection includes,
            EntitySelection excludes) {
        this.parentKey = parentKey;
        this.returnTo = returnTo;
        this.name = name;
        this.includes = includes;
        this.excludes = excludes;
    }

    String getParentKey() {
        return parentKey;
    }

    /** The path of the page that the user came from. */
    String getReturnTo() {
        return returnTo;
    }

    String getName() {
        return name;
    }

    void setName(String name) {
        this.name = name;
    }

    /** The names of the groups to include and to exclude that the user has seen in the review. */
    List<List<String>> getReviewed() {
        return reviewed;
    }

    void setReviewed(List<List<String>> reviewed) {
        this.reviewed = reviewed;
    }

    /** The groups that a member has to be in. */
    EntitySelection getIncludes() {
        return includes;
    }

    /** The groups that a member can't be in. */
    EntitySelection getExcludes() {
        return excludes;
    }
}
