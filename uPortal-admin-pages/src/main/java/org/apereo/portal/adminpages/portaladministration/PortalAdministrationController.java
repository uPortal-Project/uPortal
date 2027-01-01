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
package org.apereo.portal.adminpages.portaladministration;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPersonManager;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Lists links to the administration tools that the user may open. */
@AdminPage("portal-administration")
public class PortalAdministrationController {

    /** The fnames of the tools in each section of the page. */
    private static final Map<String, List<String>> SECTIONS =
            Map.of(
                    "entities",
                    List.of(
                            "user-administration",
                            "portlet-admin",
                            "groupsmanager",
                            "permissionsmanager",
                            "fragment-admin",
                            "tenant-manager"),
                    "portal",
                    List.of("cache-manager", "toggle-resources-aggregation", "fragment-audit"),
                    "import-export",
                    List.of("ImportExportPortlet"));

    private final IPortletDefinitionRegistry portletDefinitionRegistry;
    private final IPersonManager personManager;
    private final IAuthorizationService authorizationService;

    public PortalAdministrationController(
            IPortletDefinitionRegistry portletDefinitionRegistry,
            IPersonManager personManager,
            IAuthorizationService authorizationService) {
        this.portletDefinitionRegistry = portletDefinitionRegistry;
        this.personManager = personManager;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    public String show(HttpServletRequest request, Model model) {
        final EntityIdentifier identity =
                Objects.requireNonNull(personManager.getPerson(request)).getEntityIdentifier();
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(identity.getKey(), identity.getType());
        final Set<String> tools =
                SECTIONS.values().stream()
                        .flatMap(List::stream)
                        .filter(fname -> canOpen(principal, fname))
                        .collect(Collectors.toSet());
        model.addAttribute("tools", tools);
        model.addAttribute(
                "sections",
                SECTIONS.entrySet().stream()
                        .filter(section -> section.getValue().stream().anyMatch(tools::contains))
                        .map(Map.Entry::getKey)
                        .collect(Collectors.toList()));
        return "portal-administration/show";
    }

    private boolean canOpen(IAuthorizationPrincipal principal, String fname) {
        final IPortletDefinition tool =
                portletDefinitionRegistry.getPortletDefinitionByFname(fname);
        return tool != null && principal.canRender(tool.getPortletDefinitionId().getStringId());
    }
}
