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
package org.apereo.portal.url;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * The session ids that a sign-in replaced in the last few seconds.
 *
 * <p>A sign-in ends the session the browser had and starts a new one. Requests the browser sent
 * before the answer to the sign-in arrived still carry the old id. {@link ReplacedSessionFilter}
 * uses this list to answer them without starting yet another session, whose cookie would replace
 * the one from the sign-in.
 *
 * <p>The list is kept in the memory of this server. That is enough when every request of a browser
 * reaches the same server, as it must with Tomcat's own session store. With sessions shared between
 * servers, a late request can reach a server that doesn't know the id.
 */
public class ReplacedSessionIds {

    /** How long an id stays on the list after its sign-in. */
    static final Duration WINDOW = Duration.ofSeconds(10);

    private final ConcurrentMap<String, Instant> replacedAt = new ConcurrentHashMap<>();
    private final Clock clock;

    public ReplacedSessionIds() {
        this(Clock.systemUTC());
    }

    ReplacedSessionIds(Clock clock) {
        this.clock = clock;
    }

    /** Records that a sign-in has replaced the session with this id. */
    public void add(String sessionId) {
        final Instant now = clock.instant();
        replacedAt.values().removeIf(at -> isOver(at, now));
        replacedAt.put(sessionId, now);
    }

    /** Whether a sign-in replaced the session with this id in the last few seconds. */
    public boolean contains(String sessionId) {
        final Instant at = replacedAt.get(sessionId);
        return at != null && !isOver(at, clock.instant());
    }

    private static boolean isOver(Instant at, Instant now) {
        return at.plus(WINDOW).isBefore(now);
    }
}
