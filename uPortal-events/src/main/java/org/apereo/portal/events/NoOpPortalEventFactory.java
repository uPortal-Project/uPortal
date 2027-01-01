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
package org.apereo.portal.events;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Map;
import java.util.UUID;
import javax.xml.namespace.QName;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.rendering.worker.HungWorkerCounter;
import org.apereo.portal.portlet.rendering.worker.IPortletExecutionWorker;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.url.IPortalRequestInfo;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

/**
 * A silent implementation of {@link IPortalEventFactory}: no publish method creates a portal event,
 * so no listener of these events runs.
 *
 * <p>Activate with the <code>stub-events</code> Spring profile, which deactivates {@link
 * PortalEventFactoryImpl}. Both register under the bean name <code>portalEventFactory</code> and
 * are mutually exclusive.
 *
 * <p>Its purpose is diagnostic. When a page is slow, a transaction behaves oddly or a refactor
 * breaks something, switching the events subsystem off answers "is event capture involved?" in one
 * restart rather than by reading configuration. It is the technique of a stubbed audio subsystem in
 * a game engine: the subsystem is real work, but the rest of the application must not depend on it
 * having happened.
 *
 * <p>Not for production. Analytics aggregation, the usage reports built on it, and anything else
 * reading the <code>UP_EVENT*</code> tables see no new data while this profile is active.
 *
 * <p>Two things that the portal does when it gets an event happen here too: the cached data of a
 * user is purged at the sign-out, and portlets that hang are counted. The marketplace doesn't load
 * its list ahead at a sign-in.
 *
 * <p>Pages have no analytics data about their portlets, since that data comes from the events of
 * the request. <code>POST /api/analytics</code> doesn't look at the values that it gets: it answers
 * 201 where the portal otherwise answers 400 for a type or an address that it can't use.
 *
 * <p>{@link #getPortalEventSessionId} still returns an id of its own for each session. The key of
 * the page cache contains it, and <code>/api/session.json</code> returns it.
 *
 * @see EventsSubsystemBoundaryTest for the rule that keeps this substitution meaningful
 */
@Service("portalEventFactory")
@Profile("stub-events")
public class NoOpPortalEventFactory implements IPortalEventFactory {

    private static final String STUB_EVENT_SESSION_ID = "stub-events-no-session";
    private static final String SESSION_ID_ATTR = NoOpPortalEventFactory.class.getName() + ".ID";

    private UsernameTaggedCacheEntryPurger usernameTaggedCacheEntryPurger;
    private HungWorkerCounter hungWorkerCounter;

    @Autowired
    public void setUsernameTaggedCacheEntryPurger(UsernameTaggedCacheEntryPurger purger) {
        this.usernameTaggedCacheEntryPurger = purger;
    }

    @Autowired
    public void setHungWorkerCounter(HungWorkerCounter hungWorkerCounter) {
        this.hungWorkerCounter = hungWorkerCounter;
    }

    /** An id for the session of the request, or a constant without a request. */
    @Override
    public String getPortalEventSessionId(HttpServletRequest request, IPerson person) {
        if (request == null) {
            return STUB_EVENT_SESSION_ID;
        }
        final HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            String id = (String) session.getAttribute(SESSION_ID_ATTR);
            if (id == null) {
                id = UUID.randomUUID().toString();
                session.setAttribute(SESSION_ID_ATTR, id);
            }
            return id;
        }
    }

    /** Gives the session its id at the sign-in, before requests in parallel ask for it. */
    @Override
    public void publishLoginEvent(HttpServletRequest request, Object source, IPerson person) {
        getPortalEventSessionId(request, person);
    }

    /** Purges the cached data of the user, as the listener of the event does. */
    @Override
    public void publishLogoutEvent(HttpServletRequest request, Object source, IPerson person) {
        usernameTaggedCacheEntryPurger.purgeTaggedCacheEntries(person.getUserName());
    }

    @Override
    public void publishPortletAddedToLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String parentFolderId,
            String fname) {}

    @Override
    public void publishPortletAddedToLayoutPortalEvent(
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String parentFolderId,
            String fname) {}

    @Override
    public void publishPortletMovedInLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String newParentFolderId,
            String fname) {}

    @Override
    public void publishPortletMovedInLayoutPortalEvent(
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String newParentFolderId,
            String fname) {}

    @Override
    public void publishPortletDeletedFromLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String fname) {}

    @Override
    public void publishPortletDeletedFromLayoutPortalEvent(
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String fname) {}

    @Override
    public void publishFolderAddedToLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String newFolderId) {}

    @Override
    public void publishFolderAddedToLayoutPortalEvent(
            Object source, IPerson layoutOwner, long layoutId, String newFolderId) {}

    @Override
    public void publishFolderMovedInLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String movedFolderId) {}

    @Override
    public void publishFolderMovedInLayoutPortalEvent(
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String movedFolderId) {}

    @Override
    public void publishFolderDeletedFromLayoutPortalEvent(
            HttpServletRequest request,
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String deletedFolderId,
            String deletedFolderName) {}

    @Override
    public void publishFolderDeletedFromLayoutPortalEvent(
            Object source,
            IPerson layoutOwner,
            long layoutId,
            String oldParentFolderId,
            String deletedFolderId,
            String deletedFolderName) {}

    @Override
    public void publishPortletHungEvent(
            HttpServletRequest request, Object source, IPortletExecutionWorker<?> worker) {
        hungWorkerCounter.countHungWorker(worker);
    }

    @Override
    public void publishPortletHungCompleteEvent(Object source, IPortletExecutionWorker<?> worker) {
        hungWorkerCounter.countHungCompleteWorker(worker);
    }

    @Override
    public void publishPortletActionExecutionEvent(
            HttpServletRequest request,
            Object source,
            IPortletWindowId portletWindowId,
            long executionTime) {}

    @Override
    public void publishPortletEventExecutionEvent(
            HttpServletRequest request,
            Object source,
            IPortletWindowId portletWindowId,
            long executionTime,
            QName eventName) {}

    @Override
    public void publishPortletRenderHeaderExecutionEvent(
            HttpServletRequest request,
            Object source,
            IPortletWindowId portletWindowId,
            long executionTime,
            boolean targeted,
            boolean cached) {}

    @Override
    public void publishPortletRenderExecutionEvent(
            HttpServletRequest request,
            Object source,
            IPortletWindowId portletWindowId,
            long executionTime,
            boolean targeted,
            boolean cached) {}

    @Override
    public void publishPortletResourceExecutionEvent(
            HttpServletRequest request,
            Object source,
            IPortletWindowId portletWindowId,
            long executionTime,
            boolean usedBrowserCache,
            boolean usedPortalCache) {}

    @Override
    public void publishPortalRenderEvent(
            HttpServletRequest request,
            Object source,
            String requestPathInfo,
            long executionTime,
            IPortalRequestInfo portalRequestInfo) {}

    @Override
    public void publishTenantCreatedTenantEvent(
            HttpServletRequest request, Object source, ITenant tenant) {}

    @Override
    public void publishTenantUpdatedTenantEvent(
            HttpServletRequest request, Object source, ITenant tenant) {}

    @Override
    public void publishTenantRemovedTenantEvent(
            HttpServletRequest request, Object source, ITenant tenant) {}

    @Override
    public void publishAnalyticsPortalEvents(
            HttpServletRequest request,
            Object source,
            Map<String, Object> analyticsData,
            IPerson person) {}

    @Override
    public void publishSearchRequestEvent(
            HttpServletRequest request, Object source, String searchTerms) {}
}
