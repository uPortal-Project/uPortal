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
package org.apereo.portal.adminpages.tenantmanager;

import org.jspecify.annotations.Nullable;

/** A text field of the forms. */
public final class TenantField {

    private final String name;
    private final String label;
    private final String hint;
    private final String value;
    private final @Nullable String error;

    /**
     * @param label the message key of the label
     * @param hint the message key of what the field accepts
     * @param error the message key of what is wrong with the value, or {@code null}
     */
    TenantField(String name, String label, String hint, String value, @Nullable String error) {
        this.name = name;
        this.label = label;
        this.hint = hint;
        this.value = value;
        this.error = error;
    }

    public String getName() {
        return name;
    }

    public String getLabel() {
        return label;
    }

    /** What the page says below the field: what is wrong, or else what the field accepts. */
    public String getHelp() {
        return error != null ? error : hint;
    }

    public String getValue() {
        return value;
    }

    public boolean isInvalid() {
        return error != null;
    }
}
