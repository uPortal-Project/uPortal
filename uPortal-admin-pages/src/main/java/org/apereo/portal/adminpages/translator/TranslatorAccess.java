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
package org.apereo.portal.adminpages.translator;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPersonManager;
import org.springframework.stereotype.Component;

/** Decides who may translate what. Every request asks, whether it reads or saves. */
@Component
public class TranslatorAccess {

    private final IPersonManager personManager;
    private final IAuthorizationService authorizationService;

    public TranslatorAccess(
            IPersonManager personManager, IAuthorizationService authorizationService) {
        this.personManager = personManager;
        this.authorizationService = authorizationService;
    }

    /** The texts of a portlet are for the users who may manage it in Portlet Administration. */
    boolean canTranslate(HttpServletRequest request, IPortletDefinition portlet) {
        return getPrincipal(request).canManage(portlet.getPortletDefinitionId().getStringId());
    }

    /** The messages are for the users with all permissions of the portal. */
    boolean canTranslateMessages(HttpServletRequest request) {
        return getPrincipal(request)
                .hasPermission(
                        IPermission.PORTAL_SYSTEM,
                        IPermission.ALL_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET);
    }

    private IAuthorizationPrincipal getPrincipal(HttpServletRequest request) {
        // AdminPageAccessInterceptor has let this person in
        final EntityIdentifier identity =
                Objects.requireNonNull(personManager.getPerson(request)).getEntityIdentifier();
        return authorizationService.newPrincipal(identity.getKey(), identity.getType());
    }
}
