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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.util.ServletRequestPathUtils;

public class AdminPageConditionTest {

    private final AdminPageAccess access = mock(AdminPageAccess.class);
    private final AdminPageCondition condition = new AdminPageCondition("registry", access);

    @Test
    public void findsThePageByTheFnameInTheAddress() {
        when(access.isPublishedAs("registry", "portlet-admin")).thenReturn(true);

        assertSame(condition, matching("/portlet-admin"));
        assertSame(condition, matching("/portlet-admin/portlet/edit"));
        assertNull(matching("/translator"));
        assertNull(matching(""));
    }

    @Test
    public void findsThePageByAnFnameWithAnEncodedLetter() {
        when(access.isPublishedAs("registry", "portlet-admin")).thenReturn(true);

        assertSame(condition, matching("/%70ortlet-admin"));
    }

    private AdminPageCondition matching(String path) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        ServletRequestPathUtils.parseAndCache(request);
        return condition.getMatchingCondition(request);
    }
}
