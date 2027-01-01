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
package org.apereo.portal.adminpages.customgroup;

import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelection;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The steps that create a custom group, whose members are the people who are in some groups and not
 * in others: its name, the groups to include, the groups to exclude, and a review. They are at
 * {@code /custom-group} below the page's own path. A page gets them with a subclass that has the
 * page's {@code @AdminPage} annotation and nothing else, and offers them with {@link
 * EntitySelection#withCustomGroups}.
 */
public abstract class CustomGroupController {

    /** The rule of PagsService, for a message at the field. */
    private static final Pattern NAME = Pattern.compile("[^\\p{Cc}/\\\\]{5,500}");

    /** The length of a description in PagsService. */
    private static final int MAX_DESCRIPTION = 500;

    private final CustomGroups customGroups;

    protected CustomGroupController(CustomGroups customGroups) {
        this.customGroups = customGroups;
    }

    @GetMapping("/custom-group")
    public String start(
            @RequestParam String parent,
            @RequestParam String from,
            AdminPageFrame page,
            Model model) {
        checkParent(parent, from, page);
        model.addAttribute("name", "");
        model.addAttribute("from", from);
        return "custom-group/name";
    }

    @PostMapping("/custom-group")
    public String saveName(
            @RequestParam String parent,
            @RequestParam String from,
            @RequestParam String name,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        checkParent(parent, from, page);
        if (!isValid(name)) {
            return showNameError(name, from, "admin.custom-group.name.invalid", model);
        }
        final CustomGroupDraft draft =
                new CustomGroupDraft(
                        parent,
                        from,
                        name,
                        customGroups.newSelection(),
                        customGroups.newSelection());
        return redirect(page, customGroups.drafts.add(session, draft), "/include");
    }

    @GetMapping("/custom-group/{draft}/{list:include|exclude}")
    public String showGroups(
            @PathVariable String draft,
            @PathVariable String list,
            @RequestParam(required = false) @Nullable String entity,
            @RequestParam(required = false) @Nullable String q,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final CustomGroupDraft group =
                customGroups.drafts.get(session, draft, CustomGroupDraft.class);
        model.addAttribute("path", "/custom-group/" + draft + "/" + list);
        model.addAttribute("list", list);
        model.addAttribute("name", group.getName());
        model.addAttribute(
                "selector",
                customGroups.entitySelector.view(
                        getSelection(group, list), entity, q, page.getPerson()));
        return "custom-group/groups";
    }

    @PostMapping("/custom-group/{draft}/{list:include|exclude}")
    public String changeGroups(
            @PathVariable String draft,
            @PathVariable String list,
            EntitySelector.Change change,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final boolean include = "include".equals(list);
        final CustomGroupDraft group =
                customGroups.drafts.get(session, draft, CustomGroupDraft.class);
        if (change.cancels() || change.goesBack() && include) {
            customGroups.drafts.remove(session, draft);
            return "redirect:" + page.getPath() + group.getReturnTo();
        }
        customGroups.drafts.change(
                session,
                draft,
                CustomGroupDraft.class,
                changed ->
                        customGroups.entitySelector.apply(
                                change, getSelection(changed, list), page.getPerson()));
        if (change.goesBack()) {
            return redirect(page, draft, "/include");
        }
        if (change.goesOn()) {
            return redirect(page, draft, include ? "/exclude" : "");
        }
        change.addTo(redirectAttributes);
        return redirect(page, draft, "/" + list);
    }

    @GetMapping("/custom-group/{draft}")
    public String review(
            @PathVariable String draft, AdminPageFrame page, HttpSession session, Model model) {
        final CustomGroupDraft group =
                customGroups.drafts.get(session, draft, CustomGroupDraft.class);
        model.addAttribute("draft", draft);
        model.addAttribute("name", group.getName());
        model.addAttribute("description", describe(group, page.getPerson()));
        model.addAttribute("incomplete", isIncomplete(group, page.getPerson()));
        final List<String> lost = new ArrayList<>();
        for (final EntitySelection selection : List.of(group.getIncludes(), group.getExcludes())) {
            lost.addAll(customGroups.entitySelector.getLostNames(selection, page.getPerson()));
        }
        model.addAttribute("lost", String.join(", ", lost));
        final List<List<String>> names = getAllNames(group, page.getPerson());
        customGroups.drafts.change(
                session, draft, CustomGroupDraft.class, changed -> changed.setReviewed(names));
        return "custom-group/review";
    }

    @PostMapping("/custom-group/{draft}")
    public String create(
            @PathVariable String draft,
            @RequestParam String name,
            AdminPageFrame page,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        customGroups.drafts.change(
                session, draft, CustomGroupDraft.class, group -> group.setName(name));
        final CustomGroupDraft group =
                customGroups.drafts.get(session, draft, CustomGroupDraft.class);
        customGroups.checkParent(page.getPerson(), group.getParentKey());
        if (!getAllNames(group, page.getPerson()).equals(group.getReviewed())) {
            // Without a group to exclude, for example, more people would be in the new group
            model.addAttribute("changed", true);
            return review(draft, page, session, model);
        }
        if (isIncomplete(group, page.getPerson())) {
            return redirect(page, draft, "");
        }
        if (!isValid(name)) {
            model.addAttribute("nameError", "admin.custom-group.name.invalid");
            return review(draft, page, session, model);
        }
        try {
            customGroups.create(
                    page.getPerson(),
                    group.getParentKey(),
                    name,
                    describe(group, page.getPerson()),
                    getNames(group.getIncludes(), page.getPerson()),
                    getNames(group.getExcludes(), page.getPerson()));
        } catch (IllegalArgumentException e) {
            // The name was checked, so another group has it
            model.addAttribute("nameError", "admin.custom-group.name.taken");
            return review(draft, page, session, model);
        }
        customGroups.drafts.remove(session, draft);
        Notice.success(redirectAttributes, "admin.custom-group.created", name);
        redirectAttributes.addAttribute("entity", EntityEnum.GROUP + ":" + group.getParentKey());
        return "redirect:" + page.getPath() + group.getReturnTo();
    }

    private void checkParent(String parent, String from, AdminPageFrame page) {
        if (!AdminPageFrame.isPathOfPage(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        customGroups.checkParent(page.getPerson(), parent);
    }

    private static boolean isValid(String name) {
        return !name.isBlank() && NAME.matcher(name).matches();
    }

    private static String showNameError(String name, String from, String error, Model model) {
        model.addAttribute("name", name);
        model.addAttribute("from", from);
        model.addAttribute("nameError", error);
        return "custom-group/name";
    }

    /** Without a test, everybody would be a member. */
    private boolean isIncomplete(CustomGroupDraft group, IPerson person) {
        return getNames(group.getIncludes(), person).isEmpty()
                && getNames(group.getExcludes(), person).isEmpty();
    }

    /** Says who is in the group. It is stored, so it is in the language of whoever creates it. */
    private String describe(CustomGroupDraft group, IPerson person) {
        final String includes = String.join(", ", getNames(group.getIncludes(), person));
        final String excludes = String.join(", ", getNames(group.getExcludes(), person));
        final String key;
        if (excludes.isEmpty()) {
            key = "admin.custom-group.members.of";
        } else if (includes.isEmpty()) {
            key = "admin.custom-group.members.not.of";
        } else {
            key = "admin.custom-group.members.of.but.not.of";
        }
        final String description =
                customGroups.messageSource.getMessage(
                        key,
                        includes.isEmpty()
                                ? new Object[] {excludes}
                                : new Object[] {includes, excludes},
                        LocaleContextHolder.getLocale());
        return description.codePointCount(0, description.length()) <= MAX_DESCRIPTION
                ? description
                : description.substring(0, description.offsetByCodePoints(0, MAX_DESCRIPTION - 1))
                        + "…";
    }

    private List<List<String>> getAllNames(CustomGroupDraft group, IPerson person) {
        return List.of(
                getNames(group.getIncludes(), person), getNames(group.getExcludes(), person));
    }

    private List<String> getNames(EntitySelection selection, IPerson person) {
        return customGroups.entitySelector.getSelected(selection, person).stream()
                .map(JsonEntityBean::getName)
                .collect(Collectors.toList());
    }

    private static EntitySelection getSelection(CustomGroupDraft group, String list) {
        return "include".equals(list) ? group.getIncludes() : group.getExcludes();
    }

    private static String redirect(AdminPageFrame page, String draft, String step) {
        return "redirect:" + page.getPath() + "/custom-group/" + draft + step;
    }
}
