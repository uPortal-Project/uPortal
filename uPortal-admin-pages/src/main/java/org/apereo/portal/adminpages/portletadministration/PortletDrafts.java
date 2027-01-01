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
package org.apereo.portal.adminpages.portletadministration;

import jakarta.servlet.http.HttpSession;
import java.util.function.Consumer;
import org.apereo.portal.adminpages.Drafts;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.apereo.portal.security.IPerson;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** The drafts of Portlet Administration. Each step checks that the user still may do the task. */
@Component
class PortletDrafts {

    private final Drafts drafts;
    private final PortletAccess access;
    private final PortletAdministrationHelper helper;

    PortletDrafts(Drafts drafts, PortletAccess access, PortletAdministrationHelper helper) {
        this.drafts = drafts;
        this.access = access;
        this.helper = helper;
    }

    String add(HttpSession session, PortletDraft draft) {
        return drafts.add(session, draft);
    }

    PortletDraft get(HttpSession session, String id, IPerson person) {
        final PortletDraft draft = drafts.get(session, id, PortletDraft.class);
        final String portletId = draft.getId();
        if (portletId != null) {
            access.getEditable(person, portletId);
        } else {
            checkType(person, draft.getForm().getTypeId());
        }
        return draft;
    }

    void change(HttpSession session, String id, Consumer<PortletDraft> change) {
        drafts.change(session, id, PortletDraft.class, change);
    }

    void remove(HttpSession session, String id) {
        drafts.remove(session, id);
    }

    /** Whether the user may publish portlets of this type. */
    void checkType(IPerson person, int typeId) {
        if (helper.getAllowableChannelPublishingDefinitions(person).keySet().stream()
                .noneMatch(type -> type.getId() == typeId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}
