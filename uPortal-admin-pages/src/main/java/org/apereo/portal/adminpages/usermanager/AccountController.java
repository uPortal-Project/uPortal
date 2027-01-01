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
package org.apereo.portal.adminpages.usermanager;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.personlookup.PersonLookup;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.account.NewUsernameException;
import org.apereo.portal.portlets.account.PersonForm;
import org.apereo.portal.portlets.account.UserAccountHelper;
import org.apereo.portal.portlets.lookup.IPersonLookupHelper;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.BlankText;
import org.jspecify.annotations.Nullable;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Creates a local account and changes one. The form has the attributes that the administrator may
 * edit. The page never shows a password.
 */
@AdminPage("user-manager")
public class AccountController {

    private final UserAccountHelper accounts;
    private final PersonLookup personLookup;
    private final IPersonLookupHelper personLookupHelper;

    AccountController(
            UserAccountHelper accounts,
            PersonLookup personLookup,
            IPersonLookupHelper personLookupHelper) {
        this.accounts = accounts;
        this.personLookup = personLookup;
        this.personLookupHelper = personLookupHelper;
    }

    @GetMapping("/new")
    public String startNew(AdminPageFrame page, Model model) {
        final List<AccountField> fields = getFields(page.getPerson(), accounts.getNewAccountForm());
        return showForm(null, new AccountForm(), fields, Map.of(), model);
    }

    @PostMapping("/new")
    public String create(
            @ModelAttribute("form") AccountForm form,
            @RequestParam MultiValueMap<String, String> parameters,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final IPerson admin = page.getPerson();
        final String username = form.getUsername();
        final PersonForm account = accounts.getNewAccountForm();
        final List<AccountField> fields = getFields(admin, account);
        final Set<String> submitted = submit(fields, parameters);

        // The parameter of each field with an error, and the key of its message
        final Map<String, String> errors = new LinkedHashMap<>();
        if (!BlankText.looksBlank(username)) {
            UserController.require(accounts.canCreateUser(admin, username));
        }
        final String problem = accounts.getNewUsernameProblem(username);
        if (problem != null) {
            errors.put("username", problem);
        }
        validate(form, fields, errors);
        if (!errors.isEmpty()) {
            return showForm(null, form, fields, errors, model);
        }

        account.setUsername(username);
        copy(form, fields, submitted, account);
        try {
            accounts.createAccount(admin, account);
        } catch (NewUsernameException e) {
            // Another request was faster
            return showForm(null, form, fields, Map.of("username", e.getProblem()), model);
        }
        if (personLookupHelper.findPerson(admin, username) == null) {
            // The directory still remembers that there was nobody with this name
            Notice.success(redirectAttributes, "admin.user-manager.created-later", username);
            return "redirect:" + page.getPath();
        }
        Notice.success(redirectAttributes, "admin.user-manager.created", username);
        return UserController.redirectToUser(page, redirectAttributes, username);
    }

    @GetMapping("/user/edit")
    public String edit(@RequestParam String username, AdminPageFrame page, Model model) {
        final String name = getEditableUser(page, username);
        final List<AccountField> fields = getFields(page.getPerson(), accounts.getForm(name));
        return showForm(name, new AccountForm(), fields, Map.of(), model);
    }

    @PostMapping("/user/edit")
    public String save(
            @RequestParam String username,
            @ModelAttribute("form") AccountForm form,
            @RequestParam MultiValueMap<String, String> parameters,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final String name = getEditableUser(page, username);
        final PersonForm account = accounts.getForm(name);
        final List<AccountField> fields = getFields(page.getPerson(), account);
        final Set<String> submitted = submit(fields, parameters);

        final Map<String, String> errors = new LinkedHashMap<>();
        validate(form, fields, errors);
        if (!errors.isEmpty()) {
            return showForm(name, form, fields, errors, model);
        }

        copy(form, fields, submitted, account);
        accounts.updateAccount(page.getPerson(), account);
        Notice.success(redirectAttributes, "admin.user-manager.saved", name);
        return UserController.redirectToUser(page, redirectAttributes, name);
    }

    private String getEditableUser(AdminPageFrame page, String username) {
        final String name = personLookup.find(username, page.getPerson()).getName();
        UserController.require(accounts.canEditUser(page.getPerson(), name));
        return name;
    }

    private List<AccountField> getFields(IPerson admin, PersonForm account) {
        return accounts.getEditableUserAttributes(admin).stream()
                .map(attribute -> new AccountField(attribute, getValues(account, attribute)))
                .collect(Collectors.toList());
    }

    private static List<String> getValues(PersonForm account, Preference attribute) {
        final StringListAttribute values = account.getAttributes().get(attribute.getName());
        return values == null ? List.of() : values.getValue();
    }

    /**
     * Gives the fields what was entered, and returns the names of those that were in the form. The
     * administrator can get the permission for another attribute while the form is open. That
     * attribute then keeps its value.
     */
    private static Set<String> submit(
            List<AccountField> fields, MultiValueMap<String, String> parameters) {
        final Set<String> submitted =
                new HashSet<>(parameters.getOrDefault(AccountField.SHOWN, List.of()));
        parameters.keySet().stream()
                .filter(name -> name.startsWith(AccountField.PARAMETER_PREFIX))
                .map(name -> name.substring(AccountField.PARAMETER_PREFIX.length()))
                .forEach(submitted::add);
        UserController.require(
                fields.stream()
                        .map(AccountField::getName)
                        .collect(Collectors.toSet())
                        .containsAll(submitted));
        for (final AccountField field : fields) {
            if (submitted.contains(field.getName())) {
                field.submit(parameters.getOrDefault(field.getParameter(), List.of()));
            }
        }
        return submitted;
    }

    @SuppressFBWarnings(
            value = "HARD_CODE_PASSWORD",
            justification = "The text is the key of an error message")
    private static void validate(
            AccountForm form, List<AccountField> fields, Map<String, String> errors) {
        if (!form.getPassword().equals(form.getConfirmPassword())) {
            errors.put("password", "passwords.must.match");
        }
        for (final AccountField field : fields) {
            if (field.isTooLong()) {
                errors.put(field.getParameter(), "admin.user-manager.value-too-long");
            }
        }
    }

    private static void copy(
            AccountForm form,
            List<AccountField> fields,
            Set<String> submitted,
            PersonForm account) {
        account.setPassword(form.getPassword());
        account.setConfirmPassword(form.getConfirmPassword());
        for (final AccountField field : fields) {
            if (submitted.contains(field.getName())) {
                account.getAttributes()
                        .put(
                                field.getName(),
                                new StringListAttribute(new ArrayList<>(field.getValues())));
            }
        }
    }

    private static String showForm(
            @Nullable String username,
            AccountForm form,
            List<AccountField> fields,
            Map<String, String> errors,
            Model model) {
        model.addAttribute("username", username);
        model.addAttribute("form", form);
        model.addAttribute("fields", fields);
        model.addAttribute("errors", errors);
        model.addAttribute("firstError", errors.keySet().stream().findFirst().orElse(null));
        return "user-manager/account";
    }
}
