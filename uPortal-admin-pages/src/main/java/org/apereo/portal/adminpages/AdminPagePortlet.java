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

import javax.portlet.GenericPortlet;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;

/**
 * The class in {@code WEB-INF/portlet.xml} of every portlet that became an admin page. The portlet
 * keeps its name there, because the portlet definitions of a site refer to it. The portal renders
 * the channel itself ({@code AdminPageChannelRenderer}), so this portlet renders nothing.
 */
public class AdminPagePortlet extends GenericPortlet {

    @Override
    protected void doView(RenderRequest request, RenderResponse response) {
        // Intentionally empty: see the class comment.
    }
}
