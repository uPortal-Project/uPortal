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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.session.ExpiringSession;
import org.springframework.session.FindByIndexNameSessionRepository;

/**
 * Lets the threads of a request use a session of Spring Session at the same time.
 *
 * <p>The portal sends a page in pieces, and Spring Session saves the session when the first one is
 * sent. The portlets still render then, each in its own thread, and can set session attributes.
 * Spring Session keeps the changes to save in a plain map, and replaces it after the save. So a
 * change made during the save was lost, or the save failed with a ConcurrentModificationException.
 *
 * <p>It relies on the default flush mode of Spring Session. With the flush mode {@code IMMEDIATE},
 * setting an attribute saves the session, so it would wait for Redis.
 */
class ConcurrentSessionRepository<S extends ExpiringSession>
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
    public ConcurrentSession<S> getSession(String id) {
        final S session = this.target.getSession(id);
        return session == null ? null : new ConcurrentSession<>(session);
    }

    @Override
    public void save(ConcurrentSession<S> session) {
        session.save(this.target);
    }

    @Override
    public void delete(String id) {
        this.target.delete(id);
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
    static final class ConcurrentSession<S extends ExpiringSession> implements ExpiringSession {

        /** Lets one save run at a time. Only another save waits for it. */
        private final ReentrantLock saveLock = new ReentrantLock();

        /** Nobody changes it during a save, so the save can read it without the monitor. */
        private final S target;

        private boolean saving;

        /** The attributes set during the save, with null for a removed one. */
        private final Map<String, Object> waitingAttributes = new HashMap<>();

        private Long waitingLastAccessedTime;

        private Integer waitingMaxInactiveInterval;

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
                this.target.setMaxInactiveIntervalInSeconds(this.waitingMaxInactiveInterval);
                this.waitingMaxInactiveInterval = null;
            }
            return changed;
        }

        @Override
        public synchronized String getId() {
            return this.target.getId();
        }

        @Override
        @SuppressWarnings("unchecked")
        public synchronized <T> T getAttribute(String name) {
            return this.waitingAttributes.containsKey(name)
                    ? (T) this.waitingAttributes.get(name)
                    : this.target.<T>getAttribute(name);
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
        public synchronized long getCreationTime() {
            return this.target.getCreationTime();
        }

        @Override
        public synchronized void setLastAccessedTime(long time) {
            if (this.saving) {
                this.waitingLastAccessedTime = time;
            } else {
                this.target.setLastAccessedTime(time);
            }
        }

        @Override
        public synchronized long getLastAccessedTime() {
            return this.waitingLastAccessedTime != null
                    ? this.waitingLastAccessedTime
                    : this.target.getLastAccessedTime();
        }

        @Override
        public synchronized void setMaxInactiveIntervalInSeconds(int interval) {
            if (this.saving) {
                this.waitingMaxInactiveInterval = interval;
            } else {
                this.target.setMaxInactiveIntervalInSeconds(interval);
            }
        }

        @Override
        public synchronized int getMaxInactiveIntervalInSeconds() {
            return this.waitingMaxInactiveInterval != null
                    ? this.waitingMaxInactiveInterval
                    : this.target.getMaxInactiveIntervalInSeconds();
        }

        @Override
        public synchronized boolean isExpired() {
            final int interval = getMaxInactiveIntervalInSeconds();
            return interval >= 0
                    && System.currentTimeMillis() - TimeUnit.SECONDS.toMillis(interval)
                            >= getLastAccessedTime();
        }
    }
}
