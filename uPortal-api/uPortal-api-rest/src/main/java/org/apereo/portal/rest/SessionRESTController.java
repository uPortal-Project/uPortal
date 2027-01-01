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
package org.apereo.portal.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.Map;
import org.apereo.portal.events.IPortalEventFactory;
import org.apereo.portal.rest.utils.JsonAnswer;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@Controller
public class SessionRESTController {

    private IPersonManager personManager;
    private IPortalEventFactory portalEventFactory;
    private IdentitySwapperManager swapperManager;
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private String uPortalVersion;

    @Value("${org.apereo.portal.version}")
    public void setVersion(String version) {
        this.uPortalVersion = version;
    }

    @Autowired(required = true)
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    @Autowired(required = true)
    public void setSwapperManager(IdentitySwapperManager ism) {
        this.swapperManager = ism;
    }

    @Autowired
    public void setPortalEventFactory(IPortalEventFactory pef) {
        this.portalEventFactory = pef;
    }

    @RequestMapping(value = "/session.json", method = RequestMethod.GET)
    public ResponseEntity<Map<String, ?>> isAuthenticated(
            HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);

        if (session == null) {
            return JsonAnswer.of(HttpStatus.NOT_FOUND, Map.of());
        } else {
            final IPerson person = personManager.getPerson(request);
            final String key = portalEventFactory.getPortalEventSessionId(request, person);
            final Map<String, Object> attributes = new HashMap<String, Object>();
            attributes.put("userName", person.getUserName());
            attributes.put("displayName", person.isGuest() ? "Guest" : person.getFullName());
            attributes.put(
                    "sessionKey",
                    person.isGuest() ? null : key); // only provide keys to non guest users
            attributes.put("version", uPortalVersion);

            if (swapperManager != null) {
                String originalUsername = swapperManager.getOriginalUsername(session);
                if (originalUsername != null) {
                    attributes.put("originalUsername", originalUsername);
                }
            }

            // Timing information for smarter frontends
            long timeoutMS = 1000l * (long) session.getMaxInactiveInterval();
            attributes.put("timeoutMS", timeoutMS);

            try {
                attributes.put("serverName", InetAddress.getLocalHost().getHostName());
            } catch (UnknownHostException e) {
                logger.warn("Wasn't able to get server information", e);
                attributes.put("serverName", "unknown");
            }
            return JsonAnswer.of("person", attributes);
        }
    }
}
