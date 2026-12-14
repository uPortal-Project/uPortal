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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The session ids that a sign-in replaced in the last few seconds.
 *
 * <p>A sign-in ends the session the browser had and starts a new one. Requests the browser sent
 * before the answer to the sign-in arrived still carry the old id. {@link ReplacedSessionFilter}
 * uses this list to answer them without starting yet another session, whose cookie would replace
 * the one from the sign-in.
 *
 * <p>An id stays on the list for the window (10 seconds unless set otherwise), and the list holds
 * at most {@link #MAX_IDS} ids: when it is full, the oldest id leaves it first.
 *
 * <p>The list is kept in the memory of this server. That is enough when every request of a browser
 * reaches the same server, as it must with Tomcat's own session store. With sessions shared between
 * servers, a late request can reach a server that doesn't know the id, and gets a new session there
 * as it did before this list existed.
 */
public final class ReplacedSessionIds {

    /** How long an id stays on the list after its sign-in, unless set otherwise. */
    public static final Duration DEFAULT_WINDOW = Duration.ofSeconds(10);

    /** The most ids the list holds. */
    static final int MAX_IDS = 10_000;

    /** Ids in the order they were added, each with the time it was added. */
    private final LinkedHashMap<String, Instant> replacedAt = new LinkedHashMap<>();

    private final Clock clock;
    private final Duration window;

    public ReplacedSessionIds() {
        this(DEFAULT_WINDOW);
    }

    /**
     * @param window how long an id stays on the list after its sign-in
     */
    public ReplacedSessionIds(Duration window) {
        this(window, Clock.systemUTC());
    }

    ReplacedSessionIds(Duration window, Clock clock) {
        if (window.isNegative()) {
            throw new IllegalArgumentException(
                    "org.apereo.portal.url.ReplacedSessionIds.windowSeconds can't be negative: "
                            + window.getSeconds()
                            + ". Use 0 to turn the check off.");
        }
        this.window = window;
        this.clock = clock;
    }

    /** How long an id stays on the list after its sign-in. */
    public Duration getWindow() {
        return window;
    }

    /** Records that a sign-in has replaced the session with this id. */
    public synchronized void add(String sessionId) {
        if (window.isZero()) {
            // The check is off
            return;
        }
        final Instant now = clock.instant();
        forgetOld(now);
        replacedAt.remove(sessionId);
        replacedAt.put(sessionId, now);
        final Iterator<String> oldest = replacedAt.keySet().iterator();
        while (replacedAt.size() > MAX_IDS) {
            oldest.next();
            oldest.remove();
        }
    }

    /** Whether a sign-in replaced the session with this id within the window. */
    public synchronized boolean contains(String sessionId) {
        final Instant at = replacedAt.get(sessionId);
        return at != null && !isOver(at, clock.instant());
    }

    synchronized int size() {
        return replacedAt.size();
    }

    /** Drops the ids whose window is over; they are the oldest, at the start of the map. */
    private void forgetOld(Instant now) {
        final Iterator<Map.Entry<String, Instant>> entries = replacedAt.entrySet().iterator();
        while (entries.hasNext() && isOver(entries.next().getValue(), now)) {
            entries.remove();
        }
    }

    private boolean isOver(Instant at, Instant now) {
        return at.plus(window).isBefore(now);
    }
}
