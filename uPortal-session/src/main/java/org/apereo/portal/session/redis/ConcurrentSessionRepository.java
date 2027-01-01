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
package org.apereo.portal.session.redis;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

/**
 * Lets the threads of a request use a session of Spring Session at the same time.
 *
 * <p>The portal sends a page in pieces, and Spring Session saves the session when the first one is
 * sent. The portlets still render then, each in its own thread, and can set session attributes.
 * Spring Session keeps the changes to save in a plain map, and empties it after the save. So a
 * change made during the save was lost, or the save failed with a ConcurrentModificationException.
 *
 * <p>It relies on the default flush mode and save mode of Spring Session. With the flush mode
 * {@code IMMEDIATE}, setting an attribute saves the session, so it would wait for Redis. With the
 * save mode {@code ON_GET_ATTRIBUTE}, reading an attribute changes the map too, also during a save.
 */
class ConcurrentSessionRepository<S extends Session>
        implements FindByIndexNameSessionRepository<
                ConcurrentSessionRepository.ConcurrentSession<S>> {

    private final FindByIndexNameSessionRepository<S> target;

    ConcurrentSessionRepository(FindByIndexNameSessionRepository<S> target) {
        this.target = target;
    }

    @Override
    public ConcurrentSession<S> createSession() {
        return new ConcurrentSession<>(this.target.createSession());
    }

    @Override
    public ConcurrentSession<S> findById(String id) {
        final S session = this.target.findById(id);
        return session == null ? null : new ConcurrentSession<>(session);
    }

    @Override
    public void save(ConcurrentSession<S> session) {
        session.save(this.target);
    }

    @Override
    public void deleteById(String id) {
        this.target.deleteById(id);
    }

    @Override
    public Map<String, ConcurrentSession<S>> findByIndexNameAndIndexValue(
            String indexName, String indexValue) {
        final Map<String, ConcurrentSession<S>> sessions = new HashMap<>();
        this.target
                .findByIndexNameAndIndexValue(indexName, indexValue)
                .forEach((id, session) -> sessions.put(id, new ConcurrentSession<>(session)));
        return sessions;
    }

    /**
     * A session whose changes wait aside while it is saved.
     *
     * <p>The monitor of this object protects the target session and the changes that wait. No
     * thread holds it while it talks to Redis or serializes an attribute, because callers often
     * hold the session mutex or a lock of their own when they set an attribute. So setting an
     * attribute can't wait for Redis, and can't deadlock with a save.
     */
    static final class ConcurrentSession<S extends Session> implements Session {

        /** What a negative interval means, a session that never times out. */
        private static final Duration NEVER = Duration.ofSeconds(-1);

        /**
         * Stored for a session that never times out. With a negative interval, Spring Session gives
         * the session 299 seconds in Redis, and reports its end at each save. Each request starts
         * the time again.
         */
        private static final Duration STORED_NEVER = Duration.ofDays(365);

        /** Lets one save run at a time. Only a save and a new session id wait for it. */
        private final ReentrantLock saveLock = new ReentrantLock();

        /** Nobody changes it during a save, so the save can read it without the monitor. */
        private final S target;

        private boolean saving;

        /** The attributes set during the save, with null for a removed one. */
        private final Map<String, Object> waitingAttributes = new HashMap<>();

        private Instant waitingLastAccessedTime;

        private Duration waitingMaxInactiveInterval;

        private ConcurrentSession(S target) {
            this.target = target;
        }

        private void save(FindByIndexNameSessionRepository<S> repository) {
            this.saveLock.lock();
            try {
                // An attribute that saves the session while it is serialized is in this save
                // already
                if (this.saveLock.getHoldCount() == 1 && saveOnce(repository)) {
                    // This can be the last save of the request, so save what waited too. Only once
                    // more, so that a thread that keeps changing the session can't keep us here.
                    saveOnce(repository);
                }
            } finally {
                this.saveLock.unlock();
            }
        }

        /** Returns whether something changed during the save. */
        private boolean saveOnce(FindByIndexNameSessionRepository<S> repository) {
            synchronized (this) {
                this.saving = true;
            }
            final boolean changed;
            try {
                repository.save(this.target);
            } finally {
                changed = applyWaitingChanges();
            }
            return changed;
        }

        private synchronized boolean applyWaitingChanges() {
            final boolean changed =
                    !this.waitingAttributes.isEmpty()
                            || this.waitingLastAccessedTime != null
                            || this.waitingMaxInactiveInterval != null;
            this.saving = false;
            this.waitingAttributes.forEach(this.target::setAttribute);
            this.waitingAttributes.clear();
            if (this.waitingLastAccessedTime != null) {
                this.target.setLastAccessedTime(this.waitingLastAccessedTime);
                this.waitingLastAccessedTime = null;
            }
            if (this.waitingMaxInactiveInterval != null) {
                this.target.setMaxInactiveInterval(this.waitingMaxInactiveInterval);
                this.waitingMaxInactiveInterval = null;
            }
            return changed;
        }

        @Override
        public synchronized String getId() {
            return this.target.getId();
        }

        /**
         * Waits for a save, which would otherwise write to the old and the new id. So the caller
         * must not hold a lock that the {@code writeObject} of an attribute needs.
         */
        @Override
        public String changeSessionId() {
            this.saveLock.lock();
            try {
                synchronized (this) {
                    return this.target.changeSessionId();
                }
            } finally {
                this.saveLock.unlock();
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public synchronized <T> T getAttribute(String name) {
            return this.waitingAttributes.containsKey(name)
                    ? (T) this.waitingAttributes.get(name)
                    : this.target.getAttribute(name);
        }

        @Override
        public synchronized Set<String> getAttributeNames() {
            final Set<String> names = new HashSet<>(this.target.getAttributeNames());
            this.waitingAttributes.forEach(
                    (name, value) -> {
                        if (value == null) {
                            names.remove(name);
                        } else {
                            names.add(name);
                        }
                    });
            return names;
        }

        @Override
        public synchronized void setAttribute(String name, Object value) {
            if (this.saving) {
                this.waitingAttributes.put(name, value);
            } else {
                this.target.setAttribute(name, value);
            }
        }

        @Override
        public void removeAttribute(String name) {
            setAttribute(name, null);
        }

        @Override
        public synchronized Instant getCreationTime() {
            return this.target.getCreationTime();
        }

        @Override
        public synchronized void setLastAccessedTime(Instant time) {
            if (this.saving) {
                this.waitingLastAccessedTime = time;
            } else {
                this.target.setLastAccessedTime(time);
            }
        }

        @Override
        public synchronized Instant getLastAccessedTime() {
            return this.waitingLastAccessedTime != null
                    ? this.waitingLastAccessedTime
                    : this.target.getLastAccessedTime();
        }

        @Override
        public synchronized void setMaxInactiveInterval(Duration interval) {
            final Duration stored = interval.isNegative() ? STORED_NEVER : interval;
            if (this.saving) {
                this.waitingMaxInactiveInterval = stored;
            } else {
                this.target.setMaxInactiveInterval(stored);
            }
        }

        @Override
        public synchronized Duration getMaxInactiveInterval() {
            final Duration stored =
                    this.waitingMaxInactiveInterval != null
                            ? this.waitingMaxInactiveInterval
                            : this.target.getMaxInactiveInterval();
            return stored.equals(STORED_NEVER) ? NEVER : stored;
        }

        @Override
        public synchronized boolean isExpired() {
            final Duration interval = getMaxInactiveInterval();
            return !interval.isNegative()
                    && !Instant.now().minus(interval).isBefore(getLastAccessedTime());
        }
    }
}
