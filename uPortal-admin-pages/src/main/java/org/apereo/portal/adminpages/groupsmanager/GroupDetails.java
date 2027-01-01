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
package org.apereo.portal.adminpages.groupsmanager;

import java.io.Serializable;
import org.springframework.validation.Errors;

/** The form for a group's name and description. */
public class GroupDetails implements Serializable {

    private static final long serialVersionUID = 1L;

    /** UP_GROUP.GROUP_NAME and UP_GROUP.DESCRIPTION hold 255 characters (MOD-I272) */
    private static final int MAX_LENGTH = 255;

    private String name = "";
    private String description = "";

    public GroupDetails() {}

    GroupDetails(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    void validate(Errors errors) {
        if (name.isBlank()) {
            errors.rejectValue("name", "please.enter.name");
        }
        checkLength("name", name, errors);
        checkLength("description", description, errors);
    }

    /** Counts characters, not UTF-16 units, as the columns do. */
    private static void checkLength(String field, String value, Errors errors) {
        if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            errors.rejectValue(field, "field.too.long", new Object[] {MAX_LENGTH}, null);
        }
    }
}
