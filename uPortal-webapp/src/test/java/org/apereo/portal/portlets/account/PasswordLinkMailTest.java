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
package org.apereo.portal.portlets.account;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.InputStream;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.apereo.portal.IUserPreferencesManager;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.node.IUserLayoutChannelDescription;
import org.apereo.portal.mock.portlet.om.MockPortletWindowId;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.tenants.ITenant;
import org.apereo.portal.tenants.ResetPasswordTenantOperationsListener;
import org.apereo.portal.tenants.TenantOperationResponse;
import org.apereo.portal.url.IPortalRequestInfo;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.url.IPortletRequestInfo;
import org.apereo.portal.url.IUrlNodeSyntaxHelper;
import org.apereo.portal.url.IUrlNodeSyntaxHelperRegistry;
import org.apereo.portal.url.PortalUrlProviderImpl;
import org.apereo.portal.url.UrlSyntaxProviderImpl;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Sends the mails with a link to set a password to a mail server, as the portal is set up to, and
 * reads them there: Forgot Password's, and the one to the contact of a new tenant. The accounts and
 * the layout are stand-ins. The mail sender, the texts and the link are the portal's own.
 */
public class PasswordLinkMailTest {
    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
    private static final String FOLDER = "u1l1n1";
    private static final String PORTLET = "u1l1n2";
    private static final MockPortletWindowId LOGIN_WINDOW = new MockPortletWindowId("login.w1");

    private final GreenMail mailServer =
            new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

    /** The attributes of each account, as saved */
    private final Map<String, Map<String, String>> accounts = new HashMap<>();

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final UserAccountHelper helper = new UserAccountHelper();
    private final UrlSyntaxProviderImpl urlSyntax = new UrlSyntaxProviderImpl();
    private final IPortalRequestUtils requestUtils = mock(IPortalRequestUtils.class);
    private final ILocalAccountDao accountDao = mock(ILocalAccountDao.class);
    private final ReloadableResourceBundleMessageSource messages =
            new ReloadableResourceBundleMessageSource();
    private Properties settings;
    private DefaultListableBeanFactory beans;
    private Locale locale = Locale.US;

    @BeforeEach
    public void setUp() throws Exception {
        mailServer.start();
        settings = new Properties();
        try (InputStream in =
                new ClassPathResource("properties/portal.properties").getInputStream()) {
            settings.load(in);
        }
        settings.setProperty("org.apereo.portal.email.host", "127.0.0.1");
        settings.setProperty(
                "org.apereo.portal.email.port", String.valueOf(mailServer.getSmtp().getPort()));
        beans = userContext();
        // As in mvcContext.xml
        messages.setBasename("classpath:/properties/i18n/Messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setAlwaysUseMessageFormat(true);
        messages.setFallbackToSystemLocale(false);

        request.setScheme("https");
        request.setServerName("portal.example.org");
        request.setServerPort(8443);
        request.setContextPath("/uPortal");
        setUpAccounts();
        setUpHelper();
    }

    @AfterEach
    public void tearDown() {
        mailServer.stop();
    }

    @Test
    public void forgotPasswordMailsALinkThatWorks() throws Exception {
        accounts.put("rhea", Map.of("mail", "rhea@example.org", "displayName", "Rhéa 日本"));

        helper.requestPasswordReset(request, "rhea");

        final MimeMessage mail = onlyMail();
        assertAddresses(mail, "rhea@example.org");
        assertEquals("Reset your password", mail.getSubject());
        final Document text = Jsoup.parse(html(mail));
        assertTrue(text.text().startsWith("Dear Rhéa 日本, We have received"), text.text());
        assertLinkWorks(text, "rhea");
    }

    @Test
    public void theMailIsInTheLanguageOfTheRequest() throws Exception {
        locale = Locale.FRENCH;
        accounts.put("rhea", Map.of("mail", "rhea@example.org"));

        helper.requestPasswordReset(request, "rhea");

        assertEquals("Réinitialisez votre mot de passe", onlyMail().getSubject());
    }

    @Test
    public void anUnknownUserNameGetsNoMail() {
        helper.requestPasswordReset(request, "nobody@example.org");

        assertEquals(0, mailServer.getReceivedMessages().length);
    }

    @Test
    public void theContactOfANewTenantGetsALinkThatWorks() throws Exception {
        accounts.put("tina", Map.of("mail", "tina@example.org", "displayName", "tina"));

        final TenantOperationResponse response = tenantListener().onCreate(tenant());

        assertEquals(TenantOperationResponse.Result.SUCCESS, response.getResult());
        final MimeMessage mail = onlyMail();
        assertAddresses(mail, "tina@example.org");
        assertEquals("New tenant account", mail.getSubject());
        final Document text = Jsoup.parse(html(mail));
        assertTrue(text.text().startsWith("Dear tina, A new tenant account"), text.text());
        assertLinkWorks(text, "tina");
    }

    /** The contact can open the link as soon as the mail is there */
    @Test
    public void theLinkIsSavedBeforeTheMailIsSent() {
        accounts.put("tina", Map.of("mail", "tina@example.org"));
        final Map<String, String> savedAtSend = new HashMap<>();
        final ResetPasswordTenantOperationsListener listener = tenantListener();
        listener.setPasswordResetNotification(
                (url, account, language) -> savedAtSend.putAll(accounts.get("tina")));

        listener.onCreate(tenant());

        assertEquals(Set.of("mail", "loginToken", "loginTokenIssued"), savedAtSend.keySet());
    }

    @Test
    public void theReportSaysWhenTheMailCouldNotBeSent() {
        accounts.put("tina", Map.of("mail", "tina@example.org"));
        mailServer.stop();

        assertReportsAFailedMail();
    }

    @Test
    public void theReportSaysWhenThereIsNoLinkToSend() {
        accounts.put("tina", Map.of("mail", "tina@example.org"));
        request.setScheme("nosuch");

        assertReportsAFailedMail();
        assertEquals(0, mailServer.getReceivedMessages().length);
    }

    private void assertReportsAFailedMail() {
        final TenantOperationResponse[] response = new TenantOperationResponse[1];
        final String error =
                loggedError(
                        ResetPasswordTenantOperationsListener.class,
                        () -> response[0] = tenantListener().onCreate(tenant()));

        assertEquals(TenantOperationResponse.Result.FAIL, response[0].getResult());
        assertEquals(
                List.of("Unable to send tenant admin email to address tina@example.org"),
                response[0].getMessages());
        assertTrue(error.contains("physics_dept"), error);
        assertNamesNoAddressAndNoToken(error, "tina");
    }

    /** The only error that the class logs meanwhile, with its stack trace */
    private static String loggedError(Class<?> source, Runnable action) {
        final Logger logger = (Logger) LoggerFactory.getLogger(source);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.detachAppender(appender);
        }
        final List<ILoggingEvent> errors =
                appender.list.stream().filter(event -> event.getLevel() == Level.ERROR).toList();
        assertEquals(1, errors.size());
        return errors.get(0).getFormattedMessage()
                + "\n"
                + ThrowableProxyUtil.asString(errors.get(0).getThrowableProxy());
    }

    private void assertNamesNoAddressAndNoToken(String error, String username) {
        assertFalse(error.contains("@example.org"), error);
        assertFalse(error.contains(accounts.get(username).get("loginToken")), error);
    }

    /** Forgot Password's page must not show that the account exists */
    @Test
    public void forgotPasswordHidesThatTheMailCouldNotBeSent() {
        accounts.put("rhea", Map.of("mail", "rhea@example.org"));
        mailServer.stop();

        final String error =
                loggedError(
                        UserAccountHelper.class,
                        () -> helper.requestPasswordReset(request, "rhea"));

        assertTrue(error.contains("rhea"), error);
        assertNamesNoAddressAndNoToken(error, "rhea");
    }

    private static ITenant tenant() {
        final ITenant tenant = mock(ITenant.class);
        when(tenant.getFname()).thenReturn("physics_dept");
        when(tenant.getAttribute(ResetPasswordTenantOperationsListener.ADMIN_CONTACT_USERNAME))
                .thenReturn("tina");
        when(tenant.getAttribute(ResetPasswordTenantOperationsListener.ADMIN_CONTACT_EMAIL))
                .thenReturn("tina@example.org");
        return tenant;
    }

    private MimeMessage onlyMail() {
        final MimeMessage[] mails = mailServer.getReceivedMessages();
        assertEquals(1, mails.length);
        return mails[0];
    }

    private void assertAddresses(MimeMessage mail, String recipient) throws Exception {
        assertEquals(1, mail.getAllRecipients().length);
        assertEquals(
                recipient,
                ((InternetAddress) mail.getRecipients(RecipientType.TO)[0]).getAddress());
        final InternetAddress from = (InternetAddress) mail.getFrom()[0];
        assertEquals(
                settings.getProperty("org.apereo.portal.email.fromAddress"), from.getAddress());
        assertEquals("uPortal", from.getPersonal());
    }

    /** The text of the mail: the first part that isn't made of parts itself */
    private static String html(Part part) throws Exception {
        if (part.getContent() instanceof Multipart) {
            return html(((Multipart) part.getContent()).getBodyPart(0));
        }
        assertTrue(part.isMimeType("text/html"), part.getContentType());
        return (String) part.getContent();
    }

    /** The link leads to the login portlet, and sets a password for the account */
    private void assertLinkWorks(Document text, String username) throws Exception {
        final String link = text.select("a").attr("href");
        assertTrue(text.text().contains("into your browser: " + link), text.text());
        final URI uri = new URI(link);
        assertEquals(
                "https://portal.example.org:8443", link.substring(0, link.indexOf("/uPortal")));

        final MockHttpServletRequest opened =
                new MockHttpServletRequest(
                        "GET", uri.getPath().substring(request.getContextPath().length()));
        opened.setContextPath(request.getContextPath());
        opened.setQueryString(uri.getRawQuery());
        UriComponentsBuilder.fromUri(uri)
                .build()
                .getQueryParams()
                .forEach((name, values) -> opened.addParameter(name, values.get(0)));
        final IPortalRequestInfo portal = urlSyntax.getPortalRequestInfo(opened);
        assertEquals(LOGIN_WINDOW, portal.getTargetedPortletWindowId());
        final IPortletRequestInfo portlet = portal.getPortletRequestInfo(LOGIN_WINDOW);
        final Map<String, List<String>> parameters = portlet.getPortletParameters();
        assertEquals(Set.of("username", "loginToken"), parameters.keySet());
        assertEquals(List.of(username), parameters.get("username"));
        final String token = parameters.get("loginToken").get(0);

        assertTrue(helper.validateLoginToken(username, token));
        helper.setClock(at(Duration.ofMinutes(61)));
        assertFalse(helper.validateLoginToken(username, token));
    }

    private static Clock at(Duration later) {
        return Clock.fixed(NOW.plus(later), ZoneOffset.UTC);
    }

    /** userContext.xml with the settings. Only the beans that a test asks for are made. */
    private DefaultListableBeanFactory userContext() {
        final DefaultListableBeanFactory context = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(context)
                .loadBeanDefinitions(new ClassPathResource("properties/contexts/userContext.xml"));
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        placeholders.setIgnoreUnresolvablePlaceholders(true);
        placeholders.postProcessBeanFactory(context);
        return context;
    }

    private EmailPasswordResetNotificationImpl notification() {
        final EmailPasswordResetNotificationImpl notification =
                new EmailPasswordResetNotificationImpl();
        notification.setMailSender(
                beans.getBean("passwordResetMailSender", JavaMailSenderImpl.class));
        notification.setPortalEmailAddress(beans.getBean("portalEmailAddress", String.class));
        notification.setMessageSource(messages);
        return notification;
    }

    /** As in servicesContext.xml */
    private ResetPasswordTenantOperationsListener tenantListener() {
        final EmailPasswordResetNotificationImpl notification = notification();
        notification.setSubjectMessageKey("tenant.new.account");
        notification.setTemplateDir(settings.getProperty("org.apereo.portal.tenant.template-dir"));
        notification.setTemplateName(
                settings.getProperty("org.apereo.portal.tenant.template-name"));
        final ResetPasswordTenantOperationsListener listener =
                new ResetPasswordTenantOperationsListener();
        listener.setPasswordResetNotification(notification);
        ReflectionTestUtils.setField(listener, "localAccountDao", accountDao);
        ReflectionTestUtils.setField(listener, "userAccountHelper", helper);
        ReflectionTestUtils.setField(listener, "portalRequestUtils", requestUtils);
        // The report's own text
        for (String field :
                List.of("personManager", "localeStore", "localeManagerFactory", "messageSource")) {
            ReflectionTestUtils.setField(
                    listener, field, ReflectionTestUtils.getField(helper, field));
        }
        // The base class has a field of this name too
        ReflectionTestUtils.setField(
                listener,
                ResetPasswordTenantOperationsListener.class.getSuperclass(),
                "portalRequestUtils",
                requestUtils,
                IPortalRequestUtils.class);
        return listener;
    }

    private void setUpHelper() {
        final IPersonManager personManager = mock(IPersonManager.class);
        final IPerson guest = mock(IPerson.class);
        when(personManager.getPerson(any())).thenReturn(guest);
        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(guest)).thenReturn(new Locale[0]);
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenAnswer(call -> List.of(locale));
        final LocaleManagerFactory localeManagerFactory = mock(LocaleManagerFactory.class);
        when(localeManagerFactory.createLocaleManager(any(), any())).thenReturn(localeManager);

        helper.setPersonManager(personManager);
        helper.setLocaleStore(localeStore);
        helper.setLocaleManagerFactory(localeManagerFactory);
        helper.setMessageSource(messages);
        helper.setLocalAccountDao(accountDao);
        helper.setClock(at(Duration.ZERO));
        helper.setPasswordResetNotification(notification());
        helper.setPortalUrlProvider(urlProvider());
    }

    /** The accounts change only when they are saved */
    private void setUpAccounts() {
        when(accountDao.getPerson(anyString()))
                .thenAnswer(
                        call -> {
                            final Map<String, String> saved = accounts.get(call.getArgument(0));
                            return saved == null ? null : account(call.getArgument(0), saved);
                        });
        when(accountDao.updateAccount(any()))
                .thenAnswer(
                        call -> {
                            final ILocalAccountPerson account = call.getArgument(0);
                            final Map<String, String> saved = new HashMap<>();
                            account.getAttributes()
                                    .forEach((name, values) -> saved.put(name, "" + values.get(0)));
                            accounts.put(account.getName(), saved);
                            return account;
                        });
    }

    private static ILocalAccountPerson account(String name, Map<String, String> saved) {
        final Map<String, List<Object>> attributes = new HashMap<>();
        saved.forEach((attribute, value) -> attributes.put(attribute, List.of(value)));
        return mock(
                ILocalAccountPerson.class,
                call -> {
                    switch (call.getMethod().getName()) {
                        case "getName":
                            return name;
                        case "getAttributes":
                            return attributes;
                        case "getAttributeValue":
                            final List<Object> values = attributes.get(call.<String>getArgument(0));
                            return values == null ? null : values.get(0);
                        case "getAttributeValues":
                            return attributes.get(call.<String>getArgument(0));
                        case "setAttribute":
                            attributes.put(
                                    call.getArgument(0), List.of(call.<String>getArgument(1)));
                            return null;
                        default:
                            throw new UnsupportedOperationException(call.getMethod().toString());
                    }
                });
    }

    /** The portal's own URLs, in a layout that has the login portlet in the folder "welcome" */
    private PortalUrlProviderImpl urlProvider() {
        when(requestUtils.getOriginalPortalRequest(
                        any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        when(requestUtils.getCurrentPortalRequest()).thenReturn(request);

        final IPortletEntity entity = mock(IPortletEntity.class);
        when(entity.getLayoutNodeId()).thenReturn(PORTLET);
        final IPortletWindow window = mock(IPortletWindow.class);
        when(window.getPortletWindowId()).thenReturn(LOGIN_WINDOW);
        when(window.getPortletEntity()).thenReturn(entity);
        final IPortletWindowRegistry windows = mock(IPortletWindowRegistry.class);
        when(windows.getOrCreateDefaultPortletWindowByFname(any(), anyString()))
                .thenAnswer(call -> "login".equals(call.getArgument(1)) ? window : null);
        when(windows.getPortletWindow(any(), any(MockPortletWindowId.class))).thenReturn(window);

        final IUserLayoutChannelDescription node = mock(IUserLayoutChannelDescription.class);
        when(node.getId()).thenReturn(PORTLET);
        final IUserLayoutManager layout = mock(IUserLayoutManager.class);
        when(layout.getNode(PORTLET)).thenReturn(node);
        final IUserPreferencesManager preferences = mock(IUserPreferencesManager.class);
        when(preferences.getUserLayoutManager()).thenReturn(layout);
        final IUserInstance user = mock(IUserInstance.class);
        when(user.getPreferencesManager()).thenReturn(preferences);
        final IUserInstanceManager users = mock(IUserInstanceManager.class);
        when(users.getUserInstance(any())).thenReturn(user);

        final IUrlNodeSyntaxHelper nodes = mock(IUrlNodeSyntaxHelper.class);
        when(nodes.getFolderNamesForLayoutNode(any(), any())).thenReturn(List.of("welcome"));
        when(nodes.getFolderNameForPortlet(any(), any())).thenReturn("login." + PORTLET);
        when(nodes.getLayoutNodeForFolderNames(any(), any())).thenReturn(FOLDER);
        when(nodes.getPortletForFolderName(any(), any(), anyString())).thenReturn(LOGIN_WINDOW);
        final IUrlNodeSyntaxHelperRegistry registry = mock(IUrlNodeSyntaxHelperRegistry.class);
        when(registry.getCurrentUrlNodeSyntaxHelper(any())).thenReturn(nodes);

        final PortalUrlProviderImpl urls = new PortalUrlProviderImpl();
        urlSyntax.setPortalRequestUtils(requestUtils);
        urlSyntax.setUrlNodeSyntaxHelperRegistry(registry);
        urlSyntax.setPortletWindowRegistry(windows);
        urlSyntax.setPortalUrlProvider(urls);
        urlSyntax.setUserInstanceManager(users);
        urls.setUrlSyntaxProvider(urlSyntax);
        urls.setUrlNodeSyntaxHelperRegistry(registry);
        urls.setPortletWindowRegistry(windows);
        urls.setUserInstanceManager(users);
        return urls;
    }
}
