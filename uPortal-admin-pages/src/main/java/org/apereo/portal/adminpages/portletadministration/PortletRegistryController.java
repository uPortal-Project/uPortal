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
import java.util.Locale;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The list of portlets, the form's start for one of them, and the question before a removal. */
@AdminPage("portlet-administration")
public class PortletRegistryController {

    private final PortletList list;
    private final PortletAccess access;
    private final PortletAdministrationHelper helper;
    private final PortletDrafts drafts;

    PortletRegistryController(
            PortletList list,
            PortletAccess access,
            PortletAdministrationHelper helper,
            PortletDrafts drafts) {
        this.list = list;
        this.access = access;
        this.helper = helper;
        this.drafts = drafts;
    }

    @GetMapping
    public String show(PortletQuery query, AdminPageFrame page, Locale locale, Model model) {
        model.addAttribute("list", list.find(query, page.getPerson(), locale));
        return "portlet-administration/list";
    }

    @GetMapping("/portlet/edit")
    public String edit(@RequestParam String id, AdminPageFrame page, HttpSession session) {
        access.getEditable(page.getPerson(), id);
        final PortletDraft draft =
                new PortletDraft(helper.createPortletDefinitionForm(page.getPerson(), id));
        return "redirect:" + page.getPath() + "/draft/" + drafts.add(session, draft);
    }

    @GetMapping("/portlet/delete")
    public String confirmDelete(@RequestParam String id, AdminPageFrame page, Model model) {
        model.addAttribute("portlet", access.getDeletable(page.getPerson(), id));
        return "portlet-administration/delete";
    }

    @PostMapping("/portlet/delete")
    public String delete(
            @RequestParam String id,
            @RequestParam(required = false) @Nullable String cancel,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        if (cancel != null) {
            return "redirect:" + page.getPath();
        }
        final IPortletDefinition portlet = access.getDeletable(page.getPerson(), id);
        final String name = portlet.getName();
        helper.removePortletRegistration(
                page.getPerson(), helper.createPortletDefinitionForm(page.getPerson(), id));
        Notice.success(redirectAttributes, "portlet.manager.removed", name);
        return "redirect:" + page.getPath();
    }

    /** PortletAdministrationHelper checks the permissions too. */
    @ExceptionHandler(SecurityException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public void forbid() {
        // The status is the answer
    }
}
