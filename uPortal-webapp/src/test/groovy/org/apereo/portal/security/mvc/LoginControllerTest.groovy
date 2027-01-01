/**
 * Licensed to Apereo under one or more contributor license
 * agreements. See the NOTICE file distributed with this work
 * for additional information regarding copyright ownership.
 * Apereo licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License.  You may obtain a
 * copy of the License at the following location:
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apereo.portal.security.mvc

import jakarta.servlet.http.HttpServletRequest

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull
import static org.junit.jupiter.api.Assertions.assertNull

class LoginControllerTest {

    @Test
    void testParseLocalRefUrl() {

        final HttpServletRequest req = [
            getRequestURL: { return new StringBuffer('http://localhost:8080/uPortal'); }
        ] as HttpServletRequest;

        final LoginController loginController = new LoginController();
        assertNull(loginController.parseLocalRefUrl(req, ""), "'' is blank")
        assertNotNull(loginController.parseLocalRefUrl(req, "/"), "'/' is local")
        assertNotNull(loginController.parseLocalRefUrl(req, "/foo"), "'/foo' is local")
        assertNotNull(loginController.parseLocalRefUrl(req, "/foo/bar"), "'/foo/bar' is local")
        assertNull(loginController.parseLocalRefUrl(req, "http://www.apereo.org/"), "'http://www.apereo.org/' is not local")
        assertNull(loginController.parseLocalRefUrl(req, "//www.apereo.org/"), "'//www.apereo.org/' is not local")

    }
}
