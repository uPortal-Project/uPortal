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
package org.apereo.portal.adminpages.fragmentaudit;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.layout.dlm.FragmentOverview;
import org.apereo.portal.security.AdminEvaluator;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Lists the DLM fragments, the highest precedence first. A user who may open the page and isn't a
 * portal administrator doesn't get the list, as in {@code /api/fragmentList}.
 */
@AdminPage("fragment-audit")
public class FragmentAuditController {

    private final FragmentOverview fragmentOverview;
    private final IPersonManager personManager;

    public FragmentAuditController(
            FragmentOverview fragmentOverview, IPersonManager personManager) {
        this.fragmentOverview = fragmentOverview;
        this.personManager = personManager;
    }

    @GetMapping
    public String show(HttpServletRequest request, Model model) {
        // AdminPageAccessInterceptor has let this person in
        final IPerson person = Objects.requireNonNull(personManager.getPerson(request));
        if (AdminEvaluator.isAdmin(person)) {
            model.addAttribute("fragments", fragmentOverview.getFragments());
        }
        return "fragment-audit/show";
    }
}
