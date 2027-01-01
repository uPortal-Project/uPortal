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

import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * Keeps what a user has entered in the steps of a task until the last step saves it. Each task has
 * a draft of its own, and its id is in the URL of each step, so two tabs don't disturb each other.
 *
 * <p>Drafts are in the session. A session holds the last {@value #MAX_DRAFTS}, because users leave
 * tasks unfinished.
 */
@Component
public class Drafts {

    static final int MAX_DRAFTS = 20;

    private static final String ATTRIBUTE = Drafts.class.getName();

    /** Keeps a new draft and returns its id. */
    public String add(HttpSession session, Serializable draft) {
        final String id = UUID.randomUUID().toString();
        synchronized (WebUtils.getSessionMutex(session)) {
            final LinkedHashMap<String, Serializable> drafts = getDrafts(session);
            drafts.put(id, draft);
            if (drafts.size() > MAX_DRAFTS) {
                drafts.remove(drafts.keySet().iterator().next());
            }
            session.setAttribute(ATTRIBUTE, drafts);
        }
        return id;
    }

    /**
     * The draft with the id.
     *
     * @throws DraftGoneException when the session doesn't have it, or not of this type
     */
    public <T extends Serializable> T get(HttpSession session, String id, Class<T> type) {
        synchronized (WebUtils.getSessionMutex(session)) {
            final Serializable draft = getDrafts(session).get(id);
            if (!type.isInstance(draft)) {
                throw new DraftGoneException(id);
            }
            return type.cast(draft);
        }
    }

    /**
     * Changes the draft with the id. A site can keep its sessions outside the JVM, and then a
     * change is kept only when it is made here.
     */
    public <T extends Serializable> void change(
            HttpSession session, String id, Class<T> type, Consumer<T> change) {
        synchronized (WebUtils.getSessionMutex(session)) {
            change.accept(get(session, id, type));
            session.setAttribute(ATTRIBUTE, getDrafts(session));
        }
    }

    /** Forgets the draft, once it was saved or cancelled. */
    public void remove(HttpSession session, String id) {
        synchronized (WebUtils.getSessionMutex(session)) {
            final LinkedHashMap<String, Serializable> drafts = getDrafts(session);
            drafts.remove(id);
            session.setAttribute(ATTRIBUTE, drafts);
        }
    }

    @SuppressWarnings("unchecked")
    private static LinkedHashMap<String, Serializable> getDrafts(HttpSession session) {
        final Object drafts = session.getAttribute(ATTRIBUTE);
        return drafts == null
                ? new LinkedHashMap<>()
                : (LinkedHashMap<String, Serializable>) drafts;
    }

    /** The draft was saved, cancelled or pushed out by newer ones, or the session has ended. */
    public static class DraftGoneException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        DraftGoneException(String id) {
            super("No draft " + id);
        }
    }
}
