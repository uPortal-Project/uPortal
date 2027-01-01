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

import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletLifecycleEntry;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.apereo.portal.security.IPerson;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finds a portlet definition, and answers 404 or 403 when it doesn't exist or isn't allowed.
 *
 * <p>The permissions are the {@code MANAGE} activities of {@code UP_PORTLET_PUBLISH}, on all
 * portlets or on a category of the portlet. There is one for each lifecycle state, and the one for
 * a later state includes the earlier ones.
 */
@Component
class PortletAccess {

    private static final Pattern ID = Pattern.compile("[0-9]{1,18}");

    private final PortletAdministrationHelper helper;
    private final IPortletDefinitionRegistry definitions;
    private final IPortletCategoryRegistry categories;

    PortletAccess(
            PortletAdministrationHelper helper,
            IPortletDefinitionRegistry definitions,
            IPortletCategoryRegistry categories) {
        this.helper = helper;
        this.definitions = definitions;
        this.categories = categories;
    }

    /** A portlet whose form the user may open. */
    IPortletDefinition getEditable(IPerson person, String id) {
        final IPortletDefinition definition = find(id);
        if (!canEdit(person, definition)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return definition;
    }

    /** A portlet that the user may remove. */
    IPortletDefinition getDeletable(IPerson person, String id) {
        final IPortletDefinition definition = find(id);
        if (!canChange(person, definition)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return definition;
    }

    private IPortletDefinition find(String id) {
        final IPortletDefinition definition =
                ID.matcher(id).matches() ? definitions.getPortletDefinition(id) : null;
        if (definition == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return definition;
    }

    /** Whether the user may open the form, for which the weakest permission is enough. */
    boolean canEdit(IPerson person, IPortletDefinition definition) {
        return helper.hasLifecyclePermission(
                person, PortletLifecycleState.CREATED, getCategories(definition));
    }

    /**
     * Whether the user may save or remove the portlet. That needs the permission for its current
     * state and for the state that it is planned to have.
     */
    boolean canChange(IPerson person, IPortletDefinition definition) {
        final SortedSet<JsonEntityBean> portletCategories = getCategories(definition);
        final PortletLifecycleState current = definition.getLifecycleState();
        final List<IPortletLifecycleEntry> entries = definition.getLifecycle();
        final PortletLifecycleState last =
                entries.isEmpty() ? null : entries.get(entries.size() - 1).getLifecycleState();
        return helper.hasLifecyclePermission(person, current, portletCategories)
                && helper.hasLifecyclePermission(person, last, portletCategories);
    }

    SortedSet<JsonEntityBean> getCategories(IPortletDefinition definition) {
        final SortedSet<JsonEntityBean> result = new TreeSet<>();
        for (final PortletCategory category : categories.getParentCategories(definition)) {
            result.add(new JsonEntityBean(category));
        }
        return result;
    }
}
