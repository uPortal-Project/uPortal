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

import java.io.Serializable;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.jspecify.annotations.Nullable;

/** A new portlet, or changes to one that exists, until the user saves them. */
class PortletDraft implements Serializable {

    private static final long serialVersionUID = 1L;

    private final PortletDefinitionForm form;
    private final PortletDetails stored;
    private PortletDetails details;
    private @Nullable EntitySelection selection;

    PortletDraft(PortletDefinitionForm form) {
        this.form = form;
        this.stored = PortletDetails.of(form);
        this.details = stored;
    }

    /** What is saved. */
    PortletDefinitionForm getForm() {
        return form;
    }

    /** The id of the portlet, or {@code null} for a new one. */
    @Nullable String getId() {
        return form.getId();
    }

    /** What the portlet had when the draft was made. */
    PortletDetails getStored() {
        return stored;
    }

    /** What the user has entered. It can be wrong, and is then not in {@link #getForm} yet. */
    PortletDetails getDetails() {
        return details;
    }

    void setDetails(PortletDetails details) {
        this.details = details;
    }

    /** The people, groups or categories that the user is choosing. */
    @Nullable EntitySelection getSelection() {
        return selection;
    }

    void setSelection(@Nullable EntitySelection selection) {
        this.selection = selection;
    }
}
