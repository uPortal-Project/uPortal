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
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The steps that choose who may use a portlet, and its categories. */
@AdminPage("portlet-administration")
public class PortletSelectionController {

    private static final String PRINCIPALS = "principals";

    private final PortletDrafts drafts;
    private final EntitySelector entitySelector;
    private final IGroupListHelper groupListHelper;

    PortletSelectionController(
            PortletDrafts drafts, EntitySelector entitySelector, IGroupListHelper groupListHelper) {
        this.drafts = drafts;
        this.entitySelector = entitySelector;
        this.groupListHelper = groupListHelper;
    }

    @GetMapping("/draft/{draft}/{list:principals|categories}/start")
    public String start(
            @PathVariable String draft,
            @PathVariable String list,
            AdminPageFrame page,
            HttpSession session) {
        final IPerson person = page.getPerson();
        final PortletDefinitionForm form = drafts.get(session, draft, person).getForm();
        final EntitySelection selection =
                PRINCIPALS.equals(list) ? newPrincipals(person) : newCategories(person);
        for (final JsonEntityBean entity :
                PRINCIPALS.equals(list) ? form.getPrincipals() : form.getCategories()) {
            selection.addStored(entity);
        }
        drafts.change(session, draft, changed -> changed.setSelection(selection));
        return PortletDraftController.redirect(page, draft, "/" + list);
    }

    @GetMapping("/draft/{draft}/{list:principals|categories}")
    public String show(
            @PathVariable String draft,
            @PathVariable String list,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final PortletDraft portlet = drafts.get(session, draft, page.getPerson());
        final EntitySelection selection = getSelection(portlet, list);
        if (selection == null) {
            return PortletDraftController.redirect(page, draft, "");
        }
        model.addAttribute("path", "/draft/" + draft + "/" + list);
        model.addAttribute("list", list);
        model.addAttribute("name", portlet.getDetails().getName());
        model.addAttribute("selector", entitySelector.view(selection, entity, q, page.getPerson()));
        return "portlet-administration/selection";
    }

    @PostMapping("/draft/{draft}/{list:principals|categories}")
    public String change(
            @PathVariable String draft,
            @PathVariable String list,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final IPerson person = page.getPerson();
        final EntitySelection selection = getSelection(drafts.get(session, draft, person), list);
        if (selection == null || change.cancels()) {
            drafts.change(session, draft, changed -> changed.setSelection(null));
            return PortletDraftController.redirect(page, draft, "");
        }
        drafts.change(session, draft, changed -> entitySelector.apply(change, selection, person));
        if (!change.goesOn()) {
            change.addTo(redirectAttributes);
            return PortletDraftController.redirect(page, draft, "/" + list);
        }
        final List<JsonEntityBean> selected = entitySelector.getSelected(selection, person);
        drafts.change(
                session,
                draft,
                changed -> {
                    if (PRINCIPALS.equals(list)) {
                        setPrincipals(changed.getForm(), selected);
                    } else {
                        changed.getForm().setCategories(new TreeSet<>(selected));
                    }
                    changed.setSelection(null);
                });
        return PortletDraftController.redirect(page, draft, "");
    }

    /** Whoever is new may find and use the portlet. The others keep what they may do. */
    private static void setPrincipals(PortletDefinitionForm form, List<JsonEntityBean> selected) {
        final Set<String> before =
                form.getPrincipals().stream()
                        .map(JsonEntityBean::getTypeAndIdHash)
                        .collect(Collectors.toSet());
        form.setPrincipals(Set.copyOf(selected), false);
        for (final JsonEntityBean principal : selected) {
            final String key = principal.getTypeAndIdHash();
            if (!before.contains(key)) {
                form.addPermission(key + "_" + IPermission.PORTLET_BROWSE_ACTIVITY);
                form.addPermission(key + "_" + IPermission.PORTLET_SUBSCRIBER_ACTIVITY);
            }
        }
    }

    /** What the user is choosing, unless it is the other list, in another tab. */
    private static @Nullable EntitySelection getSelection(PortletDraft portlet, String list) {
        final EntitySelection selection = portlet.getSelection();
        return selection != null
                        && selection.getTypes().contains(EntityEnum.CATEGORY)
                                != PRINCIPALS.equals(list)
                ? selection
                : null;
    }

    private EntitySelection newPrincipals(IPerson person) {
        return new EntitySelection(
                        List.of(EntityEnum.GROUP, EntityEnum.PERSON),
                        true,
                        root(
                                EntityEnum.GROUP.toString(),
                                groupListHelper.getIndividualBestRootEntity(
                                        person,
                                        EntityEnum.GROUP.toString(),
                                        IPermission.PORTAL_GROUPS,
                                        IPermission.VIEW_GROUP_ACTIVITY)))
                .withCustomGroups();
    }

    private EntitySelection newCategories(IPerson person) {
        return new EntitySelection(
                List.of(EntityEnum.CATEGORY),
                true,
                root(
                        EntityEnum.CATEGORY.toString(),
                        groupListHelper.getIndividualBestRootEntity(
                                person,
                                EntityEnum.CATEGORY.toString(),
                                IPermission.PORTAL_PUBLISH,
                                IPermission.PORTLET_MANAGER_MANAGE_ACTIVITIES)));
    }

    /** Someone without a permission on a group can still search. */
    private JsonEntityBean root(String type, @Nullable JsonEntityBean best) {
        return best != null ? best : groupListHelper.getRootEntity(type);
    }
}
