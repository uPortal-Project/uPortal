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
package org.apereo.portal.adminpages.fragmentadministration;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.portlet.rendering.adminpage.ExitFragmentAdministrationChannel;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Takes an administrator who edits a fragment as its owner back to their own account. The bar at
 * the top of the owner's pages ({@link ExitFragmentAdministrationChannel}) posts here. For anybody
 * else it does nothing.
 */
@AdminPage("exit-fragment-administration")
public class ExitFragmentAdministrationController {

    private final IdentitySwapperManager identitySwapperManager;
    private final IPersonManager personManager;

    public ExitFragmentAdministrationController(
            IdentitySwapperManager identitySwapperManager, IPersonManager personManager) {
        this.identitySwapperManager = identitySwapperManager;
        this.personManager = personManager;
    }

    @GetMapping
    public String show(HttpServletRequest request, Model model) {
        model.addAttribute(
                "username", Objects.requireNonNull(personManager.getPerson(request)).getUserName());
        model.addAttribute("impersonating", identitySwapperManager.isImpersonating(request));
        return "exit-fragment-administration/show";
    }

    @PostMapping
    public String exit(HttpServletRequest request, AdminPageFrame page) {
        return identitySwapperManager.isImpersonating(request)
                ? "redirect:/Logout"
                : "redirect:" + page.getPath();
    }
}
