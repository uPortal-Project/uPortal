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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A server that is about to stop isn't ready any more. Whoever stops it creates a file first, and
 * waits until the load balancers have asked again. They then send the users elsewhere while this
 * server still answers.
 *
 * <p>Tomcat closes its port as soon as it is told to stop. Some load balancers keep a user on the
 * same server until the server says that it isn't ready, and these users would get an error.
 *
 * <p>A file from before the start is deleted.
 */
@Component
public final class StopFileReadinessCheck implements IReadinessCheck {

    private static final Logger logger = LoggerFactory.getLogger(StopFileReadinessCheck.class);

    private final Path file;

    public StopFileReadinessCheck(
            @Value("${org.apereo.portal.readiness.stopFile:${java.io.tmpdir}/uportal-is-stopping}")
                    String file)
            throws IOException {
        this.file = Path.of(file);
        if (Files.deleteIfExists(this.file)) {
            logger.info("Deleted {}, which was there before this start", file);
        }
    }

    @Override
    public String getName() {
        return "stop";
    }

    @Override
    public boolean isReady() {
        return !Files.exists(file);
    }
}
