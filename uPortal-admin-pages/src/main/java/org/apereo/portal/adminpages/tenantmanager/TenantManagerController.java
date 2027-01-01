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
package org.apereo.portal.adminpages.tenantmanager;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.tenants.ITenantManagementAction;
import org.apereo.portal.tenants.ITenantOperationsListener;
import org.apereo.portal.tenants.ResetPasswordTenantOperationsListener;
import org.apereo.portal.tenants.TenantOperationResponse;
import org.apereo.portal.tenants.TenantService;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

/**
 * Adds, changes and removes tenants. The URL has the fname of the tenant, so two tabs can't mix up
 * two tenants. A question comes before a change that can't be taken back.
 */
@AdminPage("tenant-manager")
public class TenantManagerController {

    private static final String REPORT = "report";
    private static final String NAME = "name";
    private static final String FNAME = "fname";
    private static final String HINT_PREFIX = "tenant.manager.addTenant.placeholder.";

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final TenantService tenantService;
    private final Map<String, String> attributeLabels;

    /**
     * @param attributeLabels the attributes of a tenant in the order of the form, with the message
     *     keys of their labels ({@code servicesContext.xml})
     */
    public TenantManagerController(
            TenantService tenantService,
            @Value("#{tenantManagerAttributes}") Map<String, String> attributeLabels) {
        this.tenantService = tenantService;
        this.attributeLabels = attributeLabels;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute(
                "tenants",
                tenantService.getTenantsList().stream().map(Row::new).collect(Collectors.toList()));
        return "tenant-manager/list";
    }

    @GetMapping("/add")
    public String showAdd(Model model) {
        return showAdd(Map.of(), Map.of(), null, model);
    }

    @PostMapping("/add")
    public String add(
            @RequestParam Map<String, String> parameters,
            @RequestParam(required = false) @Nullable Set<String> optionalListener,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final Set<String> chosen = optionalListener != null ? optionalListener : Set.of();
        final String name = parameters.getOrDefault(NAME, "").trim();
        // The fname the administrator typed, or else one made from the name
        final String typed = parameters.getOrDefault(FNAME, "").trim();
        final String fname = typed.isEmpty() ? TenantFnames.fromName(name) : typed;

        final Map<String, String> errors = findInvalidAttributes(parameters);
        if (!isValid(() -> tenantService.validateName(name))) {
            errors.put(NAME, "enter.tenant.name");
        } else if (tenantService.nameExists(name)) {
            errors.put(NAME, "admin.tenant-manager.name-taken");
        }
        if (!isValid(() -> tenantService.validateFname(fname))) {
            errors.put(FNAME, "tenant.manager.fname.invalid");
        } else if (tenantService.fnameExists(fname)) {
            errors.put(FNAME, "admin.tenant-manager.fname-taken");
        }
        if (!errors.isEmpty()) {
            return showAdd(parameters, errors, chosen, model);
        }

        final Set<String> skipped =
                tenantService.getOptionalOperationsListeners().stream()
                        .map(ITenantOperationsListener::getFname)
                        .filter(listener -> !chosen.contains(listener))
                        .collect(Collectors.toSet());
        final List<TenantOperationResponse> responses = new ArrayList<>();
        tenantService.createTenant(name, fname, getAttributes(parameters), skipped, responses);
        return report(
                new TenantReport("tenant.manager.add", true, responses), page, redirectAttributes);
    }

    @GetMapping("/tenant/{tenant}")
    public String showDetails(@PathVariable("tenant") String fname, Model model) {
        final ITenant tenant = getTenant(fname);
        return showDetails(tenant, tenant.getAttributesMap(), Map.of(), model);
    }

    /** Asks before the update, with the entered values in the form of the question. */
    @PostMapping("/tenant/{tenant}")
    public String askToUpdate(
            @PathVariable("tenant") String fname,
            @RequestParam Map<String, String> parameters,
            Model model) {
        final ITenant tenant = getTenant(fname);
        final Map<String, String> errors = findInvalidAttributes(parameters);
        if (!errors.isEmpty()) {
            return showDetails(tenant, parameters, errors, model);
        }
        model.addAttribute("tenant", tenant);
        model.addAttribute("attributes", getAttributes(parameters));
        return "tenant-manager/update";
    }

    @PostMapping("/tenant/{tenant}/update")
    public String update(
            @PathVariable("tenant") String fname,
            @RequestParam Map<String, String> parameters,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final ITenant tenant = getTenant(fname);
        final Map<String, String> errors = findInvalidAttributes(parameters);
        if (!errors.isEmpty()) {
            return showDetails(tenant, parameters, errors, model);
        }
        final List<TenantOperationResponse> responses = new ArrayList<>();
        tenantService.updateTenant(tenant, getAttributes(parameters), responses);
        return report(
                new TenantReport("tenant.manager.update.attributes", true, responses),
                page,
                redirectAttributes);
    }

    @GetMapping("/tenant/{tenant}/remove")
    public String askToRemove(@PathVariable("tenant") String fname, Model model) {
        model.addAttribute("tenant", getTenant(fname));
        return "tenant-manager/remove";
    }

    @PostMapping("/tenant/{tenant}/remove")
    public String remove(
            @PathVariable("tenant") String fname,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        getTenant(fname);
        final List<TenantOperationResponse> responses = new ArrayList<>();
        try {
            tenantService.deleteTenantByFName(fname, responses);
        } catch (RuntimeException e) {
            // Unlike the other operations, this one throws after a step aborts
            if (responses.stream().noneMatch(TenantManagerController::isAbort)) {
                throw e;
            }
            logger.warn("The tenant {} wasn't removed", fname, e);
        }
        return report(
                new TenantReport("tenant.manager.remove.tenant", false, responses),
                page,
                redirectAttributes);
    }

    @GetMapping("/tenant/{tenant}/action/{action}")
    public String askToAct(
            @PathVariable("tenant") String fname,
            @PathVariable("action") String actionFname,
            Model model) {
        model.addAttribute("tenant", getTenant(fname));
        model.addAttribute("action", getAction(actionFname));
        return "tenant-manager/action";
    }

    @PostMapping("/tenant/{tenant}/action/{action}")
    public String act(
            @PathVariable("tenant") String fname,
            @PathVariable("action") String actionFname,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        final ITenant tenant = getTenant(fname);
        final ITenantManagementAction action = getAction(actionFname);
        return report(
                new TenantReport(action.getMessageCode(), false, List.of(action.invoke(tenant))),
                page,
                redirectAttributes);
    }

    /** Shows the report once. Afterwards, such as after a reload, the list is all there is. */
    @GetMapping("/report")
    public String showReport(AdminPageFrame page, Model model) {
        return model.containsAttribute(REPORT)
                ? "tenant-manager/report"
                : "redirect:" + page.getPath();
    }

    private static boolean isAbort(TenantOperationResponse response) {
        return response.getResult() == TenantOperationResponse.Result.ABORT;
    }

    private static String report(
            TenantReport report, AdminPageFrame page, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute(REPORT, report);
        return "redirect:" + page.getPath() + "/report";
    }

    /**
     * @param chosen the optional steps to do, or {@code null} for all
     */
    private String showAdd(
            Map<String, String> values,
            Map<String, String> errors,
            @Nullable Set<String> chosen,
            Model model) {
        final List<TenantField> fields = new ArrayList<>();
        fields.add(field(NAME, "tenant.manager.name", "enter.tenant.name", values, errors));
        fields.add(field(FNAME, "tenant.manager.fname", "enter.tenant.fname", values, errors));
        fields.addAll(attributeFields(values, errors));
        model.addAttribute("fields", fields);
        final List<ITenantOperationsListener> listeners =
                tenantService.getOptionalOperationsListeners();
        model.addAttribute("listeners", listeners);
        model.addAttribute(
                "chosen",
                chosen != null
                        ? chosen
                        : listeners.stream()
                                .map(ITenantOperationsListener::getFname)
                                .collect(Collectors.toSet()));
        return "tenant-manager/add";
    }

    private String showDetails(
            ITenant tenant, Map<String, String> values, Map<String, String> errors, Model model) {
        model.addAttribute("tenant", tenant);
        model.addAttribute("fields", attributeFields(values, errors));
        model.addAttribute(
                "actions",
                tenantService.getAllAvailableActions().stream()
                        .sorted(Comparator.comparing(ITenantManagementAction::getFname))
                        .collect(Collectors.toList()));
        return "tenant-manager/details";
    }

    private List<TenantField> attributeFields(
            Map<String, String> values, Map<String, String> errors) {
        return attributeLabels.entrySet().stream()
                .map(
                        attribute ->
                                field(
                                        attribute.getKey(),
                                        attribute.getValue(),
                                        HINT_PREFIX + attribute.getKey(),
                                        values,
                                        errors))
                .collect(Collectors.toList());
    }

    private static TenantField field(
            String name,
            String label,
            String hint,
            Map<String, String> values,
            Map<String, String> errors) {
        return new TenantField(
                name, label, hint, StringUtils.defaultString(values.get(name)), errors.get(name));
    }

    /** The attributes that have a value. The others keep the one they have. */
    private Map<String, String> getAttributes(Map<String, String> parameters) {
        final Map<String, String> result = new LinkedHashMap<>();
        for (final String name : attributeLabels.keySet()) {
            final String value = parameters.get(name);
            if (StringUtils.isNotBlank(value)) {
                result.put(name, value);
            }
        }
        return result;
    }

    /** The message key of what is wrong, by the name of the attribute. */
    private Map<String, String> findInvalidAttributes(Map<String, String> parameters) {
        final Map<String, String> attributes = getAttributes(parameters);
        final Map<String, String> errors = new LinkedHashMap<>();
        for (final String name : attributeLabels.keySet()) {
            if (!isValid(() -> tenantService.validateAttribute(name, attributes.get(name)))) {
                errors.put(name, HINT_PREFIX + name);
            }
        }
        return errors;
    }

    /** TenantService and its listeners refuse a value with an exception. */
    private boolean isValid(Validation validation) {
        try {
            validation.run();
            return true;
        } catch (Exception e) {
            logger.debug("A value for a tenant isn't valid", e);
            return false;
        }
    }

    private ITenant getTenant(String fname) {
        try {
            return tenantService.getTenantByFName(fname);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
        }
    }

    private ITenantManagementAction getAction(String fname) {
        return tenantService.getAllAvailableActions().stream()
                .filter(action -> action.getFname().equals(fname))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private interface Validation {
        void run() throws Exception;
    }

    /** A tenant in the list. */
    public static final class Row {
        private final String name;
        private final String fname;
        private final String contact;
        private final String contactAddress;

        private Row(ITenant tenant) {
            name = tenant.getName();
            fname = tenant.getFname();
            contact =
                    StringUtils.defaultString(
                            tenant.getAttribute(
                                    ResetPasswordTenantOperationsListener.ADMIN_CONTACT_USERNAME));
            contactAddress =
                    "mailto:"
                            + UriUtils.encode(
                                            StringUtils.defaultString(
                                                    tenant.getAttribute(
                                                            ResetPasswordTenantOperationsListener
                                                                    .ADMIN_CONTACT_EMAIL)),
                                            StandardCharsets.UTF_8)
                                    .replace("%40", "@");
        }

        public String getName() {
            return name;
        }

        public String getFname() {
            return fname;
        }

        public String getContact() {
            return contact;
        }

        /** Where the link of the contact leads, always a {@code mailto:} address. */
        public String getContactAddress() {
            return contactAddress;
        }
    }
}
