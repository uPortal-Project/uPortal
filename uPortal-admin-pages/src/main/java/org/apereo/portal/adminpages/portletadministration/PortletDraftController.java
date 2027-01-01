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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.adminpages.entityselector.EntitySelector;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portletpublishing.xml.PortletPublishingDefinition;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.portlets.portletadmin.PortletAdministrationHelper;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.apereo.portal.portlets.portletadmin.xmlsupport.IChannelPublishingDefinitionDao;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.BindingResult;
import org.springframework.validation.Errors;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

/**
 * The form of a portlet, and the steps before it for a new one: its type, and the portlet when the
 * type doesn't say which. Nothing is saved before the user presses Save.
 */
@AdminPage("portlet-administration")
public class PortletDraftController {

    /** The permissions that the form grants, by the end of the field's name. */
    private static final List<String> ACTIVITIES =
            List.of(
                    IPermission.PORTLET_BROWSE_ACTIVITY,
                    IPermission.PORTLET_SUBSCRIBER_ACTIVITY,
                    IPermission.PORTLET_MODE_CONFIG);

    private final PortletDrafts drafts;
    private final PortletAccess access;
    private final PortletAdministrationHelper helper;
    private final IPortletDefinitionRegistry definitions;
    private final IChannelPublishingDefinitionDao types;
    private final EntitySelector entitySelector;
    private final IAuthorizationService authorizationService;

    PortletDraftController(
            PortletDrafts drafts,
            PortletAccess access,
            PortletAdministrationHelper helper,
            IPortletDefinitionRegistry definitions,
            IChannelPublishingDefinitionDao types,
            EntitySelector entitySelector,
            IAuthorizationService authorizationService) {
        this.drafts = drafts;
        this.access = access;
        this.helper = helper;
        this.definitions = definitions;
        this.types = types;
        this.entitySelector = entitySelector;
        this.authorizationService = authorizationService;
    }

    /* The type of a new portlet */

    @GetMapping("/portlet/new")
    public String start(AdminPageFrame page, HttpSession session, Model model) {
        final Set<IPortletType> allowed = getTypes(page.getPerson());
        if (allowed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (allowed.size() == 1) {
            return createDraft(allowed.iterator().next().getId(), page, session);
        }
        return showTypes("/portlet/new", 0, page, model);
    }

    @PostMapping("/portlet/new")
    public String chooseFirstType(
            @RequestParam(defaultValue = "0") int typeId,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        if (typeId == 0) {
            model.addAttribute("typeMissing", true);
            return showTypes("/portlet/new", 0, page, model);
        }
        return createDraft(typeId, page, session);
    }

    @GetMapping("/draft/{draft}/type")
    public String showType(
            @PathVariable String draft, AdminPageFrame page, HttpSession session, Model model) {
        final PortletDraft portlet = getNew(session, draft, page);
        return showTypes("/draft/" + draft + "/type", portlet.getForm().getTypeId(), page, model);
    }

    @PostMapping("/draft/{draft}/type")
    public String chooseType(
            @PathVariable String draft,
            @RequestParam int typeId,
            AdminPageFrame page,
            HttpSession session) {
        final PortletDraft portlet = getNew(session, draft, page);
        if (portlet.getForm().getTypeId() != typeId) {
            drafts.checkType(page.getPerson(), typeId);
            drafts.change(session, draft, changed -> setType(changed, typeId));
        }
        return redirectAfterType(page, draft, portlet.getForm());
    }

    private String createDraft(int typeId, AdminPageFrame page, HttpSession session) {
        drafts.checkType(page.getPerson(), typeId);
        final PortletDraft portlet = new PortletDraft(new PortletDefinitionForm());
        setType(portlet, typeId);
        return redirectAfterType(page, drafts.add(session, portlet), portlet.getForm());
    }

    private void setType(PortletDraft portlet, int typeId) {
        final PortletDefinitionForm form = portlet.getForm();
        form.setTypeId(typeId);
        form.setFramework(false);
        form.setApplicationId("");
        form.setPortletName("");
        form.getParameters().clear();
        form.getPortletPreferences().clear();
        form.getPortletPreferenceReadOnly().clear();
        form.setChannelPublishingDefinition(types.getChannelPublishingDefinition(typeId));
        if (!helper.offerPortletSelection(form)) {
            loadDefaults(portlet);
        }
    }

    /** Takes the names and the modes from the portlet's entry in its {@code portlet.xml}. */
    private void loadDefaults(PortletDraft portlet) {
        helper.loadDefaultsFromPortletDefinitionIfNew(portlet.getForm());
        portlet.setDetails(PortletDetails.of(portlet.getForm()));
    }

    private String redirectAfterType(
            AdminPageFrame page, String draft, PortletDefinitionForm form) {
        return redirect(page, draft, helper.offerPortletSelection(form) ? "/portlet" : "");
    }

    private Set<IPortletType> getTypes(IPerson person) {
        return helper.getAllowableChannelPublishingDefinitions(person).keySet();
    }

    private String showTypes(String path, int typeId, AdminPageFrame page, Model model) {
        model.addAttribute("path", path);
        model.addAttribute("typeId", typeId);
        model.addAttribute("types", getTypes(page.getPerson()));
        return "portlet-administration/type";
    }

    /* The portlet, for a type that doesn't say which */

    @GetMapping("/draft/{draft}/portlet")
    public String showPortlets(
            @PathVariable String draft, AdminPageFrame page, HttpSession session, Model model) {
        final PortletDefinitionForm form = getNew(session, draft, page).getForm();
        if (!helper.offerPortletSelection(form)) {
            return redirect(page, draft, "");
        }
        model.addAttribute("draft", draft);
        model.addAttribute("applications", helper.getPortletApplications());
        model.addAttribute("application", form.getApplicationId());
        model.addAttribute("portlet", form.getPortletName());
        return "portlet-administration/portlet";
    }

    @PostMapping("/draft/{draft}/portlet")
    public String choosePortlet(
            @PathVariable String draft,
            @RequestParam(defaultValue = "") String portlet,
            AdminPageFrame page,
            HttpSession session,
            Model model) {
        final PortletDefinitionForm form = getNew(session, draft, page).getForm();
        if (!helper.offerPortletSelection(form)) {
            return redirect(page, draft, "");
        }
        final PortletDefinition chosen =
                helper.getPortletApplications().stream()
                        .flatMap(application -> application.getPortlets().stream())
                        .filter(candidate -> keyOf(candidate).equals(portlet))
                        .findFirst()
                        .orElse(null);
        if (chosen == null) {
            model.addAttribute("portletMissing", true);
            return showPortlets(draft, page, session, model);
        }
        final String application = chosen.getApplication().getName();
        if (!application.equals(form.getApplicationId())
                || !chosen.getPortletName().equals(form.getPortletName())) {
            drafts.change(
                    session,
                    draft,
                    changed -> {
                        changed.getForm().setApplicationId(application);
                        changed.getForm().setPortletName(chosen.getPortletName());
                        loadDefaults(changed);
                    });
        }
        return redirect(page, draft, "");
    }

    /** The value of a portlet in the list of choices. */
    static String keyOf(PortletDefinition portlet) {
        return portlet.getApplication().getName() + " " + portlet.getPortletName();
    }

    /* The form */

    @GetMapping("/draft/{draft}")
    public String showForm(
            @PathVariable String draft, AdminPageFrame page, HttpSession session, Model model) {
        final PortletDraft portlet = drafts.get(session, draft, page.getPerson());
        if (portlet.getForm().getPortletName().isEmpty()) {
            return redirect(page, draft, "/portlet");
        }
        model.addAttribute("details", portlet.getDetails());
        return showForm(draft, portlet, page, model);
    }

    /** Each button of the form sends all of it, so no step loses what the user entered. */
    @PostMapping("/draft/{draft}")
    public String change(
            @PathVariable String draft,
            @ModelAttribute("details") PortletDetails details,
            BindingResult errors,
            @RequestParam MultiValueMap<String, String> request,
            AdminPageFrame page,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        final IPerson person = page.getPerson();
        final PortletDraft portlet = drafts.get(session, draft, person);
        if (request.containsKey("cancel")) {
            drafts.remove(session, draft);
            return "redirect:" + page.getPath();
        }
        drafts.change(
                session,
                draft,
                changed -> {
                    changed.setDetails(details);
                    getSettings(changed.getForm()).apply(request);
                    applyPermissions(changed.getForm(), request, person);
                });
        if (request.containsKey("back") && portlet.getId() == null) {
            return redirect(page, draft, "/type");
        }
        if (request.containsKey("principals")) {
            return redirect(page, draft, "/principals/start");
        }
        if (request.containsKey("categories")) {
            return redirect(page, draft, "/categories/start");
        }
        final String added = request.getFirst("newPreference");
        final String removed = request.getFirst("removePreference");
        final String extended = request.getFirst("addValue");
        if (removed != null) {
            drafts.change(session, draft, changed -> removePreference(changed.getForm(), removed));
            return redirectToField(page, draft, "newPreference", redirectAttributes);
        }
        if (added != null && !added.isBlank()) {
            final String name = added.trim();
            drafts.change(session, draft, changed -> addPreference(changed.getForm(), name));
            return redirectToField(page, draft, name, redirectAttributes);
        }
        if (extended != null) {
            return redirectToField(page, draft, extended, redirectAttributes);
        }
        if (!request.containsKey("save") && !request.containsKey("configure")) {
            return redirect(page, draft, "");
        }

        final String portletId = portlet.getId();
        if (portletId != null && !access.canChange(person, access.getEditable(person, portletId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        drafts.change(
                session,
                draft,
                changed -> {
                    details.applyTo(
                            changed.getForm(),
                            changed.getStored(),
                            getStates(changed, person),
                            Instant.now(),
                            errors);
                    checkUnique(changed, errors);
                    getSettings(changed.getForm()).validate(errors);
                });
        if (errors.hasErrors()) {
            return showForm(draft, portlet, page, model);
        }
        return save(
                draft,
                portlet,
                request.containsKey("configure"),
                page,
                session,
                redirectAttributes);
    }

    private String save(
            String draft,
            PortletDraft portlet,
            boolean configure,
            AdminPageFrame page,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        final IPerson person = page.getPerson();
        final PortletDefinitionForm form = portlet.getForm();
        final PortletDefinitionForm saved = helper.savePortletRegistration(person, form);
        drafts.remove(session, draft);
        if (configure && helper.supportsConfigMode(saved)) {
            if (canOpenConfiguration(person, saved.getId())) {
                return "redirect:/p/"
                        + UriUtils.encodePathSegment(saved.getFname(), StandardCharsets.UTF_8)
                        + "/max/render.uP?pCm=config";
            }
            Notice.warning(
                    redirectAttributes,
                    "admin.portlet-administration.not.configurable",
                    form.getName());
        } else {
            Notice.success(
                    redirectAttributes,
                    form.isNew() ? "portlet.manager.registered" : "portlet.manager.edited",
                    form.getName());
        }
        if (helper.shouldDisplayLayoutLink(person, form, saved.getId())) {
            redirectAttributes.addFlashAttribute("layoutLink", true);
        }
        return "redirect:" + page.getPath();
    }

    /** The portlet opens at its own URL, so the user needs the permission to use it too. */
    private boolean canOpenConfiguration(IPerson person, String portletId) {
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(
                        person.getEntityIdentifier().getKey(),
                        person.getEntityIdentifier().getType());
        return principal.canConfigure(portletId) && principal.canRender(portletId);
    }

    /** The database has a rule for the name only, and the user would get an error page. */
    private void checkUnique(PortletDraft portlet, Errors errors) {
        final PortletDefinitionForm form = portlet.getForm();
        if (!errors.hasFieldErrors("fname")
                && isOther(definitions.getPortletDefinitionByFname(form.getFname()), portlet)) {
            errors.rejectValue("fname", "fname.in.use");
        }
        if (!errors.hasFieldErrors("name")
                && isOther(definitions.getPortletDefinitionByName(form.getName()), portlet)) {
            errors.rejectValue("name", "name.in.use");
        }
    }

    private static boolean isOther(@Nullable IPortletDefinition found, PortletDraft portlet) {
        return found != null
                && !found.getPortletDefinitionId().getStringId().equals(portlet.getId());
    }

    private static void addPreference(PortletDefinitionForm form, String name) {
        if (!form.getPortletPreferences().containsKey(name)) {
            form.getPortletPreferences().put(name, new StringListAttribute());
        }
    }

    private void removePreference(PortletDefinitionForm form, String name) {
        if (getSettings(form).getPreferences().stream()
                .anyMatch(field -> field.getKey().equals(name))) {
            form.getPortletPreferences().remove(name);
            form.getPortletPreferenceReadOnly().remove(name);
        }
    }

    private void applyPermissions(
            PortletDefinitionForm form, MultiValueMap<String, String> request, IPerson person) {
        final List<String> shown = request.getOrDefault("shownPrincipal", List.of());
        final Set<String> permissions = new HashSet<>(form.getPermissions());
        final boolean configurable = helper.supportsConfigMode(form);
        for (final JsonEntityBean principal : getVisible(form.getPrincipals(), person)) {
            final String key = principal.getTypeAndIdHash();
            if (shown.contains(key)) {
                for (final String activity : ACTIVITIES) {
                    if (activity.equals(IPermission.PORTLET_MODE_CONFIG) && !configurable) {
                        continue;
                    }
                    final String permission = key + "_" + activity;
                    if (request.containsKey(permission)) {
                        permissions.add(permission);
                    } else {
                        permissions.remove(permission);
                    }
                }
            }
        }
        form.setPermissions(permissions);
    }

    private String showForm(String draft, PortletDraft portlet, AdminPageFrame page, Model model) {
        final IPerson person = page.getPerson();
        final PortletDefinitionForm form = portlet.getForm();
        final PortletSettings settings = getSettings(form);
        final List<JsonEntityBean> principals = getVisible(form.getPrincipals(), person);
        final List<JsonEntityBean> categories = getVisible(form.getCategories(), person);
        final PortletDefinition descriptor = helper.getPortletDescriptor(form);
        final String portletId = portlet.getId();
        model.addAttribute("draft", draft);
        model.addAttribute("isNew", portletId == null);
        model.addAttribute("sections", settings.getSections());
        model.addAttribute("preferences", settings.getPreferences());
        model.addAttribute(
                "defaults",
                descriptor != null && descriptor.getPortletPreferences() != null
                        ? descriptor.getPortletPreferences().getPortletPreferences()
                        : List.of());
        model.addAttribute("principals", principals);
        model.addAttribute("hiddenPrincipals", form.getPrincipals().size() - principals.size());
        model.addAttribute("permissions", form.getPermissions());
        model.addAttribute("supportsConfig", helper.supportsConfigMode(form));
        // The permissions on a new portlet are known only after it was saved
        model.addAttribute(
                "configurable", portletId == null || canOpenConfiguration(person, portletId));
        model.addAttribute("categories", categories);
        model.addAttribute("hiddenCategories", form.getCategories().size() - categories.size());
        model.addAttribute("states", getStates(portlet, person));
        model.addAttribute("zone", ZoneId.systemDefault().getId());
        model.addAttribute(
                "planned", portlet.getStored().isMaintenancePlanned() ? portlet.getStored() : null);
        model.addAttribute(
                "locked",
                portletId != null
                        && !access.canChange(person, access.getEditable(person, portletId)));
        return "portlet-administration/form";
    }

    /** The states that the user may give the portlet. */
    private Set<PortletLifecycleState> getStates(PortletDraft portlet, IPerson person) {
        final String portletId = portlet.getId();
        return portletId != null && !access.canChange(person, access.getEditable(person, portletId))
                ? Collections.emptySet()
                : helper.getAllowedLifecycleStates(
                        person, new TreeSet<>(portlet.getForm().getCategories()));
    }

    private List<JsonEntityBean> getVisible(Set<JsonEntityBean> entities, IPerson person) {
        final List<JsonEntityBean> result = new ArrayList<>(entities);
        result.removeIf(entity -> !entitySelector.canView(person, entity));
        return result;
    }

    private PortletSettings getSettings(PortletDefinitionForm form) {
        final PortletPublishingDefinition type =
                types.getChannelPublishingDefinition(form.getTypeId());
        return new PortletSettings(form, type);
    }

    /** The draft of a new portlet. The type of a published one can't be changed. */
    private PortletDraft getNew(HttpSession session, String draft, AdminPageFrame page) {
        final PortletDraft portlet = drafts.get(session, draft, page.getPerson());
        if (portlet.getId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return portlet;
    }

    /** Shows the form again with the keyboard focus on what the user was at. */
    private static String redirectToField(
            AdminPageFrame page,
            String draft,
            String field,
            RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("focused", field);
        return redirect(page, draft, "");
    }

    static String redirect(AdminPageFrame page, String draft, String step) {
        return "redirect:" + page.getPath() + "/draft/" + draft + step;
    }

    /** PortletAdministrationHelper checks the permissions too. */
    @ExceptionHandler(SecurityException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public void forbid() {
        // The status is the answer
    }
}
