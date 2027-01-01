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
package org.apereo.portal.health;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Two checks for load balancers and container platforms. Neither starts a session.
 *
 * <ul>
 *   <li>{@code /health-check/ready}: whether this server can serve a signed-in user now. 200, or
 *       503 with what it waits for. A load balancer sends requests only to servers that are ready.
 *   <li>{@code /health-check/live}: 200 as long as the portal answers at all. A platform restarts a
 *       server that isn't live. The check leaves out the database, because a restart doesn't repair
 *       that.
 * </ul>
 *
 * web.xml maps the servlet to exactly these paths.
 */
@RestController
public class ReadinessController {

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final List<IReadinessCheck> checks;
    private final WarmUp warmUp;
    private volatile List<String> lastWaitingFor = List.of();

    @Autowired
    public ReadinessController(List<IReadinessCheck> checks, WarmUp warmUp) {
        this.checks = checks;
        this.warmUp = warmUp;
    }

    @GetMapping(value = "/health-check/live", produces = "application/json")
    public ResponseEntity<Map<String, Object>> live() {
        return answer(HttpStatus.OK, Map.of("live", true));
    }

    @GetMapping(value = "/health-check/ready", produces = "application/json")
    public ResponseEntity<Map<String, Object>> ready(HttpServletRequest request) {
        final List<String> waitingFor =
                checks.stream()
                        .filter(check -> !check.isReady())
                        .map(IReadinessCheck::getName)
                        .sorted()
                        .collect(Collectors.toList());
        if (waitingFor.equals(List.of(warmUp.getName()))) {
            warmUp.start(addressOf(request));
        }
        if (!waitingFor.equals(lastWaitingFor)) {
            logger.info(
                    waitingFor.isEmpty() ? "This server is ready" : "This server waits for {}",
                    waitingFor);
            lastWaitingFor = waitingFor;
        }
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("ready", waitingFor.isEmpty());
        if (!waitingFor.isEmpty()) {
            body.put("waitingFor", waitingFor);
        }
        return answer(waitingFor.isEmpty() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE, body);
    }

    /** Where this server got the request, behind any load balancer. */
    private static URI addressOf(HttpServletRequest request) {
        final String address = request.getLocalAddr();
        return URI.create(
                "http://"
                        + (address.contains(":") ? "[" + address + "]" : address)
                        + ":"
                        + request.getLocalPort()
                        + request.getContextPath());
    }

    private static ResponseEntity<Map<String, Object>> answer(
            HttpStatus status, Map<String, Object> body) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(body);
    }
}
