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
package org.apereo.portal.adminpages;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.mvc.condition.RequestCondition;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.UriUtils;

/**
 * Finds the controller of a request by its portlet definition. The mappings of all pages start with
 * the same path variable, and this condition leaves only those of the page that the definition
 * leads to.
 */
final class AdminPageCondition implements RequestCondition<AdminPageCondition> {

    private final String page;
    private final AdminPageAccess access;

    AdminPageCondition(String page, AdminPageAccess access) {
        this.page = page;
        this.access = access;
    }

    /** Only classes have this condition, so there is never another one to combine it with. */
    @Override
    public AdminPageCondition combine(AdminPageCondition other) {
        return other;
    }

    @Override
    public @Nullable AdminPageCondition getMatchingCondition(HttpServletRequest request) {
        final String[] segments = ServletRequestPathUtils.getCachedPathValue(request).split("/", 3);
        if (segments.length < 2) {
            return null;
        }
        // The path is as the client sent it, where a letter may be encoded
        final String fname = UriUtils.decode(segments[1], StandardCharsets.UTF_8);
        return access.isPublishedAs(page, fname) ? this : null;
    }

    @Override
    public int compareTo(AdminPageCondition other, HttpServletRequest request) {
        return 0;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof AdminPageCondition
                && page.equals(((AdminPageCondition) other).page);
    }

    @Override
    public int hashCode() {
        return page.hashCode();
    }

    @Override
    public String toString() {
        return page;
    }
}
