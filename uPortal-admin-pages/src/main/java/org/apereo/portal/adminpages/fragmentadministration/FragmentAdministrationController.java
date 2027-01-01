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
import org.apereo.portal.portlets.fragmentadmin.FragmentAdministrationHelper;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Signs users in as the owner of a fragment, so that they can edit its layout. It offers the
 * fragments whose owner the user may impersonate, and accepts no other user name.
 */
@AdminPage("fragment-administration")
public class FragmentAdministrationController {

    private final FragmentAdministrationHelper helper;
    private final IdentitySwapperManager identitySwapperManager;
    private final IPersonManager personManager;

    public FragmentAdministrationController(
            FragmentAdministrationHelper helper,
            IdentitySwapperManager identitySwapperManager,
            IPersonManager personManager) {
        this.helper = helper;
        this.identitySwapperManager = identitySwapperManager;
        this.personManager = personManager;
    }

    @GetMapping
    public String show(HttpServletRequest request, Model model) {
        final String username = getUsername(request);
        model.addAttribute("username", username);
        model.addAttribute("impersonating", identitySwapperManager.isImpersonating(request));
        model.addAttribute("fragments", helper.getAuthorizedDlmFragments(username));
        return "fragment-administration/show";
    }

    @PostMapping
    public String edit(
            @RequestParam(defaultValue = "") String owner,
            HttpServletRequest request,
            Model model) {
        final String username = getUsername(request);
        // The next sign-in of somebody who acts as another user already returns them to their own
        // account, so they can't go from here to a fragment
        if (identitySwapperManager.isImpersonating(request)
                || !helper.getAuthorizedDlmFragments(username).containsKey(owner)) {
            model.addAttribute("invalid", true);
            return show(request, model);
        }
        identitySwapperManager.impersonateUser(request.getSession(), username, owner);
        return "redirect:/Login";
    }

    private String getUsername(HttpServletRequest request) {
        // AdminPageAccessInterceptor has let this person in
        return Objects.requireNonNull(personManager.getPerson(request)).getUserName();
    }
}
