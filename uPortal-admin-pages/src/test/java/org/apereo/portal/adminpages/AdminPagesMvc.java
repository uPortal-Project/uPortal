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
package org.apereo.portal.adminpages;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.portlet.PortletPreferences;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.portlet.container.services.PortletPreferencesFactory;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageChannelRenderer;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.apereo.portal.portlet.rendering.webcomponent.WebComponentModuleResolver;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.csrf.PortalCsrfSecurityRequestMatcher;
import org.apereo.portal.url.LoginRefUrlEncoder;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.servlet.support.csrf.CsrfRequestDataValueProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

/**
 * The admin servlet for tests: the real {@link AdminPagesConfiguration} with every page's
 * controller, the portal's Messages bundles and Spring Security's CSRF filter. The portal's
 * services are mocks. The page under test is published as one portlet definition, whose fname is
 * the page's name, that {@link #ADMIN} may see and {@link #STUDENT} may not. {@link #publish} adds
 * others. The administrator has every other permission too.
 *
 * <p>{@link #withBean} adds the services that the page's controller needs. The controllers of the
 * other pages are created only when a request reaches them, so their services can be left out.
 */
public final class AdminPagesMvc {

    public static final String ADMIN = "admin";
    public static final String STUDENT = "student";
    public static final String GUEST = "guest";

    /** The only user name that no person has. */
    public static final String GHOST = "ghost";

    public static final String STYLESHEET = "/uPortal/webcomponents/assets/up-admin-pages-1.css";
    public static final String LOGIN_URL = "/uPortal/p/login?refUrl=";

    private static final String CONTEXT_PATH = "/uPortal";
    private static final String SERVLET_PATH = "/admin";

    private final String page;
    private final GenericWebApplicationContext root;
    private final IPersonManager personManager = mock(IPersonManager.class);
    private final IUserInstance userInstance = mock(IUserInstance.class);
    private final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
    private final AdminPageRegistry adminPageRegistry = mock(AdminPageRegistry.class);
    private final IPortletDefinitionRegistry definitionRegistry =
            mock(IPortletDefinitionRegistry.class);
    private final PortletPreferencesFactory preferencesFactory =
            mock(PortletPreferencesFactory.class);

    /** Each definition's ID, which is its fname here, and the users who may see it. */
    private final Map<String, Set<String>> usersByDefinition = new HashMap<>();

    private final Set<String> denied = new HashSet<>();

    /** Finer permissions, each as the user, the owner, the activity and the target. */
    private final Set<List<String>> permissions = new HashSet<>();

    /** Each user and the ID of a definition that they may configure. */
    private final Set<List<String>> configurable = new HashSet<>();

    /** What {@link #grant} adds to a user's principal. */
    private final Map<String, Consumer<IAuthorizationPrincipal>> grants = new HashMap<>();

    private final List<Class<?>> controllers = new ArrayList<>();
    private final MockServletContext servletContext = new MockServletContext();
    private final MockHttpSession session = new MockHttpSession();
    private final HttpSessionCsrfTokenRepository csrfTokens = new HttpSessionCsrfTokenRepository();
    private final CsrfToken csrfToken;
    private MockMvc mockMvc;

    /**
     * @param page the page's name in {@code portlet.xml}
     */
    public AdminPagesMvc(String page) throws IOException {
        this.page = page;
        root = new GenericWebApplicationContext(servletContext);
        withBean("personManager", IPersonManager.class, personManager);
        withBean("authorizationService", IAuthorizationService.class, authorizationService);
        withBean("adminPageRegistry", AdminPageRegistry.class, adminPageRegistry);
        withBean("definitionRegistry", IPortletDefinitionRegistry.class, definitionRegistry);
        withBean("preferencesFactory", PortletPreferencesFactory.class, preferencesFactory);
        final PersonAttributeSource personAttributeDao = mock(PersonAttributeSource.class);
        when(personAttributeDao.getPerson(anyString()))
                .thenAnswer(
                        call ->
                                GHOST.equals(call.getArgument(0))
                                        ? null
                                        : new SimplePersonAttributes(
                                                call.getArgument(0), Map.of()));
        withBean("personAttributeDao", PersonAttributeSource.class, personAttributeDao);
        // Nobody has the permission to do everything. A test can put its own store in its place
        final IPermissionStore permissionStore = mock(IPermissionStore.class);
        when(permissionStore.select(any(), any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        withBean(IPermissionStore.class, permissionStore);
        withBean("localeStore", ILocaleStore.class, mock(ILocaleStore.class));
        withBean("messageSource", MessageSource.class, portalMessages());
        withBean(
                "requestDataValueProcessor",
                CsrfRequestDataValueProcessor.class,
                new CsrfRequestDataValueProcessor());

        final IUserInstanceManager userInstanceManager = mock(IUserInstanceManager.class);
        when(userInstanceManager.getUserInstance(any())).thenReturn(userInstance);
        withBean("userInstanceManager", IUserInstanceManager.class, userInstanceManager);

        final LoginRefUrlEncoder loginRefUrlEncoder = mock(LoginRefUrlEncoder.class);
        when(loginRefUrlEncoder.encodeLoginAndRefUrl(any()))
                .thenAnswer(
                        call ->
                                LOGIN_URL
                                        + call.getArgument(0, HttpServletRequest.class)
                                                .getRequestURI());
        withBean("loginRefUrlEncoder", LoginRefUrlEncoder.class, loginRefUrlEncoder);

        final WebComponentModuleResolver moduleResolver = mock(WebComponentModuleResolver.class);
        when(moduleResolver.resolve(any(), eq(AdminPageFrame.STYLESHEET))).thenReturn(STYLESHEET);
        withBean("moduleResolver", WebComponentModuleResolver.class, moduleResolver);

        publish(page, page, mock(PortletPreferences.class), ADMIN);
        locale(Locale.ENGLISH);

        final MockHttpServletRequest pageRequest = new MockHttpServletRequest();
        pageRequest.setSession(session);
        csrfToken = csrfTokens.generateToken(pageRequest);
        csrfTokens.saveToken(csrfToken, pageRequest, new MockHttpServletResponse());
    }

    /** Adds a service, usually a mock, that the page's controller asks for. */
    public <T> AdminPagesMvc withBean(Class<T> type, T bean) {
        return withBean(type.getName(), type, bean);
    }

    /**
     * Adds a controller that no page of the portal has, to test a part that pages share. It has to
     * be outside the package {@code org.apereo.portal.adminpages}, whose controllers are pages.
     */
    public AdminPagesMvc withController(Class<?> controller) {
        controllers.add(controller);
        return this;
    }

    /** The mock that a page grants and removes permissions with. */
    public IAuthorizationService authorizationService() {
        return authorizationService;
    }

    /** Takes every permission for this target away from the administrator. */
    public AdminPagesMvc denying(String target) {
        denied.add(target);
        return this;
    }

    /** Gives a user a permission that the page checks itself. The administrator has them all. */
    public AdminPagesMvc permit(String user, String owner, String activity, String target) {
        permissions.add(List.of(user, owner, activity, target));
        return this;
    }

    /** Lets a user configure the published definition with this fname. */
    public AdminPagesMvc permitConfigure(String user, String fname) {
        configurable.add(List.of(user, fname));
        return this;
    }

    /** Adds a service that the page's controller asks for by name. */
    public <T> AdminPagesMvc withBean(String name, Class<T> type, T bean) {
        root.registerBean(name, type, () -> bean);
        return this;
    }

    /**
     * Publishes a portlet definition that only these users may see.
     *
     * @param page the page that the definition leads to, or {@code null} for another portlet
     * @param preferences what a controller gets as its {@link PortletPreferences}
     */
    public AdminPagesMvc publish(
            String fname, String page, PortletPreferences preferences, String... users) {
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn(fname);
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getFName()).thenReturn(fname);
        when(definition.getPortletDefinitionId()).thenReturn(id);
        when(adminPageRegistry.getPage(definition)).thenReturn(page);
        when(definitionRegistry.getPortletDefinitionByFname(fname)).thenReturn(definition);
        when(preferencesFactory.createDefinitionPreferences(id, true)).thenReturn(preferences);
        usersByDefinition.put(fname, Set.of(users));
        return this;
    }

    /** Gives the user permissions beyond the page itself, which the mock principal answers. */
    public AdminPagesMvc grant(String user, Consumer<IAuthorizationPrincipal> permissions) {
        grants.put(user, permissions);
        return this;
    }

    /** Renders the pages in this locale, as if the user had chosen it in the portal. */
    public AdminPagesMvc locale(Locale locale) {
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenReturn(List.of(locale));
        when(userInstance.getLocaleManager()).thenReturn(localeManager);
        return this;
    }

    /** Sends a request with the user's session. */
    public ResultActions perform(String user, MockHttpServletRequestBuilder request)
            throws Exception {
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn(user);
        when(person.isGuest()).thenReturn(GUEST.equals(user));
        when(person.getEntityIdentifier()).thenReturn(new EntityIdentifier(user, IPerson.class));
        when(personManager.getPerson(any())).thenReturn(person);
        when(userInstance.getPerson()).thenReturn(person);

        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        when(principal.getPrincipalString()).thenReturn("2." + user);
        when(principal.canRender(anyString()))
                .thenAnswer(
                        call ->
                                usersByDefinition
                                        .getOrDefault(call.getArgument(0), Set.of())
                                        .contains(user));
        when(principal.hasPermission(anyString(), anyString(), anyString()))
                .thenAnswer(
                        call ->
                                (ADMIN.equals(user) && !denied.contains(call.getArgument(2)))
                                        || permissions.contains(
                                                List.of(
                                                        user,
                                                        call.getArgument(0),
                                                        call.getArgument(1),
                                                        call.getArgument(2))));
        when(principal.canConfigure(anyString()))
                .thenAnswer(call -> configurable.contains(List.of(user, call.getArgument(0))));
        grants.getOrDefault(user, unused -> {}).accept(principal);
        when(authorizationService.newPrincipal(user, IPerson.class)).thenReturn(principal);

        return mockMvc()
                .perform(
                        request.contextPath(CONTEXT_PATH)
                                .servletPath(SERVLET_PATH)
                                .session(session));
    }

    /** Sends a form post with the CSRF token that the pages' forms carry. */
    public ResultActions performWithCsrf(String user, MockHttpServletRequestBuilder request)
            throws Exception {
        return perform(user, request.param(csrfToken.getParameterName(), csrfToken.getToken()));
    }

    /**
     * What the page put into its channel, inside its shadow root. jsoup keeps the content of a
     * {@code template} element in the tree, so selectors find it.
     */
    public Document content(MvcResult result) {
        return content(result, page);
    }

    /** What the page put into the channel of the definition with this fname. */
    public Document content(MvcResult result, String fname) {
        return Jsoup.parseBodyFragment(
                AdminPageChannelRenderer.getContent(result.getRequest(), fname),
                "http://localhost");
    }

    /** The value of the hidden field that a form of the page has to have. */
    public String csrfToken() {
        return csrfToken.getToken();
    }

    /** Where the servlet forwards to, to get the portal page around the content. */
    public String portalPage() {
        return "/p/" + page + "/max/render.uP";
    }

    private MockMvc mockMvc() {
        if (mockMvc == null) {
            root.refresh();
            final AnnotationConfigWebApplicationContext context =
                    new AnnotationConfigWebApplicationContext();
            context.setParent(root);
            context.setServletContext(servletContext);
            context.register(AdminPagesConfiguration.class);
            controllers.forEach(context::register);
            context.addBeanFactoryPostProcessor(
                    factory -> {
                        for (final String name : factory.getBeanNamesForType(Object.class)) {
                            if (factory.containsBeanDefinition(name)) {
                                factory.getBeanDefinition(name).setLazyInit(true);
                            }
                        }
                    });
            context.refresh();

            final PortalCsrfSecurityRequestMatcher matcher = new PortalCsrfSecurityRequestMatcher();
            matcher.init();
            final CsrfFilter csrfFilter = new CsrfFilter(csrfTokens);
            csrfFilter.setRequireCsrfProtectionMatcher(matcher);
            // The tests send the token as the session has it. Spring Security 6 masks it by
            // default.
            csrfFilter.setRequestHandler(new CsrfTokenRequestAttributeHandler());
            mockMvc = MockMvcBuilders.webAppContextSetup(context).addFilters(csrfFilter).build();
        }
        return mockMvc;
    }

    /** The bundles that the portal serves, read the way mvcContext.xml does. */
    static ReloadableResourceBundleMessageSource portalMessages() {
        final ReloadableResourceBundleMessageSource messages =
                new ReloadableResourceBundleMessageSource();
        messages.setBasename("file:../uPortal-webapp/src/main/resources/properties/i18n/Messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setAlwaysUseMessageFormat(true);
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
