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
package org.apereo.portal.rendering;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Recognizes a sign-out that lands while a page is already being served. A page request runs on the
 * session the user signed in with; a sign-out in another tab ends that session. Once the response
 * is committed the portal can no longer redirect or change the bytes already sent, so a later call
 * that needs the session fails. Both the portlet incorporation step and the render event at the end
 * of the pipeline use this check, so they stay in step.
 */
public final class SignOutDuringRender {

    private SignOutDuringRender() {}

    /**
     * Whether the request began with a session that is now gone and the response is already
     * committed.
     *
     * @param hadSession whether the request had a session before its page began to render
     */
    public static boolean sessionEndedAfterCommit(
            boolean hadSession, HttpServletRequest request, HttpServletResponse response) {
        return hadSession && response.isCommitted() && request.getSession(false) == null;
    }
}
