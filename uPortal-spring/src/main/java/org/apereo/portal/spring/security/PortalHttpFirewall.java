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
package org.apereo.portal.spring.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.firewall.FirewalledRequest;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.StrictHttpFirewall;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * Also refuses an address that Spring can't read, such as {@code /%61pi/groups}. Tomcat decodes the
 * address to find the servlet, and Spring looks for the servlet's path in the address as it was
 * sent. Without this check, Spring's exception answers the request with 500.
 */
public class PortalHttpFirewall extends StrictHttpFirewall {

    @Override
    public FirewalledRequest getFirewalledRequest(HttpServletRequest request)
            throws RequestRejectedException {
        final FirewalledRequest firewalled = super.getFirewalledRequest(request);
        try {
            ServletRequestPathUtils.parse(request);
        } catch (IllegalArgumentException e) {
            throw new RequestRejectedException("The address can't be read: " + e.getMessage());
        }
        return firewalled;
    }
}
