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

import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.dao.usertype.FunctionalNameType;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Decides who may use an admin page: whoever may see the portlet definition that the URL names. A
 * site grants and revokes access where it always did, on the definition. When it has published the
 * portlet more than once, the permission for one definition says nothing about the others.
 */
@Component
public class AdminPageAccess {

    private final AdminPageRegistry adminPageRegistry;
    private final IPortletDefinitionRegistry portletDefinitionRegistry;
    private final IAuthorizationService authorizationService;

    public AdminPageAccess(
            AdminPageRegistry adminPageRegistry,
            IPortletDefinitionRegistry portletDefinitionRegistry,
            IAuthorizationService authorizationService) {
        this.adminPageRegistry = adminPageRegistry;
        this.portletDefinitionRegistry = portletDefinitionRegistry;
        this.authorizationService = authorizationService;
    }

    /** Whether there is a definition with this fname, and it leads to the page. */
    boolean isPublishedAs(String page, String fname) {
        return findDefinition(page, fname) != null;
    }

    /**
     * The definition with this fname, or {@code null} when it doesn't lead to the page or the
     * person may not see it.
     */
    @Nullable IPortletDefinition findDefinition(String page, String fname, IPerson person) {
        final IPortletDefinition definition = findDefinition(page, fname);
        if (definition == null) {
            return null;
        }
        final EntityIdentifier identity = person.getEntityIdentifier();
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(identity.getKey(), identity.getType());
        return principal.canRender(definition.getPortletDefinitionId().getStringId())
                ? definition
                : null;
    }

    private @Nullable IPortletDefinition findDefinition(String page, String fname) {
        // The registry throws an exception for characters that no fname has
        final IPortletDefinition definition =
                FunctionalNameType.isValid(fname)
                        ? portletDefinitionRegistry.getPortletDefinitionByFname(fname)
                        : null;
        return definition != null && page.equals(adminPageRegistry.getPage(definition))
                ? definition
                : null;
    }
}
