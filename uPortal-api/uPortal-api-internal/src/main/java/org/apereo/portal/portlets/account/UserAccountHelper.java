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

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.net.MalformedURLException;
import java.net.URL;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.portlet.PortletMode;
import javax.portlet.WindowState;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IPortalPasswordService;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.url.IPortalUrlBuilder;
import org.apereo.portal.url.IPortalUrlProvider;
import org.apereo.portal.url.IPortletUrlBuilder;
import org.apereo.portal.url.UrlType;
import org.apereo.portal.utils.BlankText;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component("userAccountHelper")
public class UserAccountHelper {

    protected final Log log = LogFactory.getLog(getClass());
    private static final String PORTLET_FNAME_LOGIN = "login";

    /** The local account attribute that holds the password reset token. */
    static final String ATTR_LOGIN_TOKEN = "loginToken";

    /**
     * The local account attribute that holds when the reset token was issued (an ISO-8601 instant).
     */
    static final String ATTR_LOGIN_TOKEN_ISSUED = "loginTokenIssued";

    /** Attributes of a local account that pages neither show nor edit. */
    public static final Set<String> INTERNAL_ATTRIBUTES =
            Set.of("password", ATTR_LOGIN_TOKEN, ATTR_LOGIN_TOKEN_ISSUED);

    /** The column {@code UP_PERSON_DIR.USER_NAME}. */
    static final int MAX_USERNAME_LENGTH = 100;

    private static final String LOCAL_GROUP_SERVICE = "local";

    private ILocaleStore localeStore;
    private LocaleManagerFactory localeManagerFactory;
    private ILocalAccountDao accountDao;
    private IPortalPasswordService passwordService;
    private List<Preference> accountEditAttributes;
    private IPortalUrlProvider urlProvider;
    private MessageSource messageSource;
    private IPersonManager personManager;
    private IGroupListHelper groupListHelper;
    private IPasswordResetNotification passwordResetNotification;
    private IPersonAttributeDao personAttributeDao;
    private IUserIdentityStore userIdentityStore;
    private IPermissionStore permissionStore;
    private String loginPortletFolderName = "welcome";
    private Duration resetTokenLifetime = Duration.ofHours(1);
    private Clock clock = Clock.systemUTC();

    @Autowired
    public void setLocaleStore(ILocaleStore localeStore) {
        this.localeStore = localeStore;
    }

    @Autowired
    public void setLocaleManagerFactory(LocaleManagerFactory localeManagerFactory) {
        this.localeManagerFactory = localeManagerFactory;
    }

    @Autowired
    public void setLocalAccountDao(ILocalAccountDao accountDao) {
        this.accountDao = accountDao;
    }

    @Autowired
    public void setPortalPasswordService(IPortalPasswordService passwordService) {
        this.passwordService = passwordService;
    }

    @Resource(name = "accountEditAttributes")
    public void setAccountEditAttributes(List<Preference> accountEditAttributes) {
        this.accountEditAttributes = Collections.unmodifiableList(accountEditAttributes);
    }

    @Autowired
    public void setPortalUrlProvider(IPortalUrlProvider urlProvider) {
        this.urlProvider = urlProvider;
    }

    @Autowired
    public void setMessageSource(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    @Autowired
    public void setPersonManager(IPersonManager personManager) {
        this.personManager = personManager;
    }

    @Autowired
    public void setGroupListHelper(IGroupListHelper groupListHelper) {
        this.groupListHelper = groupListHelper;
    }

    @Autowired
    public void setPasswordResetNotification(IPasswordResetNotification passwordResetNotification) {
        this.passwordResetNotification = passwordResetNotification;
    }

    @Resource(name = "personAttributeDao")
    public void setPersonAttributeDao(IPersonAttributeDao personAttributeDao) {
        this.personAttributeDao = personAttributeDao;
    }

    @Autowired
    public void setUserIdentityStore(IUserIdentityStore userIdentityStore) {
        this.userIdentityStore = userIdentityStore;
    }

    @Autowired
    public void setPermissionStore(IPermissionStore permissionStore) {
        this.permissionStore = permissionStore;
    }

    @Value("${org.apereo.portal.folder.login-layout:welcome}")
    public void setLoginPortletFolderName(String loginPortletFolderName) {
        this.loginPortletFolderName = loginPortletFolderName;
    }

    /**
     * How long a password reset token works after it is issued, as an ISO-8601 duration such as
     * PT1H.
     */
    @Value("${org.apereo.portal.portlets.account.resetTokenLifetime:PT1H}")
    public void setResetTokenLifetime(String resetTokenLifetime) {
        final Duration lifetime = Duration.parse(resetTokenLifetime);
        if (lifetime.isZero() || lifetime.isNegative()) {
            throw new IllegalArgumentException(
                    "org.apereo.portal.portlets.account.resetTokenLifetime must be positive: "
                            + resetTokenLifetime);
        }
        this.resetTokenLifetime = lifetime;
    }

    /** The clock that dates reset tokens; tests set a fixed one. */
    void setClock(Clock clock) {
        this.clock = clock;
    }

    public PersonForm getNewAccountForm() {

        PersonForm form = new PersonForm(accountEditAttributes);

        Set<String> attributeNames = accountDao.getCurrentAttributeNames();
        for (String name : attributeNames) {
            form.getAttributes()
                    .put(name, new StringListAttribute(Collections.<String>emptyList()));
        }

        return form;
    }

    public PersonForm getForm(String username) {

        ILocalAccountPerson person = accountDao.getPerson(username);

        PersonForm form = new PersonForm(accountEditAttributes);
        form.setUsername(person.getName());
        form.setId(person.getId());

        Set<String> attributeNames = accountDao.getCurrentAttributeNames();
        for (String name : attributeNames) {
            List<String> values = new ArrayList<String>();
            List<Object> attrValues = person.getAttributeValues(name);
            if (attrValues != null) {
                for (Object value : person.getAttributeValues(name)) {
                    values.add((String) value);
                }
            }
            form.getAttributes().put(name, new StringListAttribute(values));
        }

        return form;
    }

    public boolean isLocalAccount(String username) {
        ILocalAccountPerson person = accountDao.getPerson(username);
        if (person != null) {
            return true;
        } else {
            return false;
        }
    }

    public List<JsonEntityBean> getParentGroups(String target) {
        IGroupMember member = GroupService.getEntity(target, IPerson.class);
        List<JsonEntityBean> parents = new ArrayList<>();
        for (IEntityGroup ancestor : member.getAncestorGroups()) {
            parents.add(groupListHelper.getEntity(ancestor));
        }
        Collections.sort(parents);
        return parents;
    }

    /** The number of the portal's own groups that have the person as a direct member. */
    public long countStoredMemberships(String target) {
        return GroupService.getEntity(target, IPerson.class).getParentGroups().stream()
                .filter(group -> LOCAL_GROUP_SERVICE.equals(group.getServiceName().toString()))
                .count();
    }

    public boolean canEditUser(IPerson currentUser, String target) {
        // Only a local account can be edited
        return isLocalAccount(target) && hasEditPermission(currentUser, target);
    }

    /**
     * Whether the user has the permission to edit the target, who may have no local account. Such a
     * person still has other data in the portal, such as a layout.
     */
    public boolean hasEditPermission(IPerson currentUser, String target) {
        final IAuthorizationPrincipal ap = getPrincipal(currentUser);
        // if the target represents the current user, determine if they can
        // edit their own account
        return (currentUser.getName().equals(target)
                        && ap.hasPermission("UP_USERS", "EDIT_USER", "SELF"))
                || ap.hasPermission("UP_USERS", "EDIT_USER", target);
    }

    /**
     * What keeps a new local account from getting this user name, as the key of a message, or null
     * when nothing does. The name has to be new to the portal and to the person directory.
     */
    public String getNewUsernameProblem(String username) {
        if (BlankText.looksBlank(username)) {
            return "please.enter.username";
        }
        if (BlankText.hasInvisible(username)) {
            return "username.invisible.character";
        }
        if (BlankText.hasBlankEnd(username)) {
            return "username.space.at.end";
        }
        if (username.length() > MAX_USERNAME_LENGTH) {
            return "username.too.long";
        }
        if (username.equalsIgnoreCase(PersonFactory.createSystemPerson().getUserName())
                || PersonFactory.getGuestUsernames().stream()
                        .anyMatch(guest -> guest.trim().equalsIgnoreCase(username))) {
            return "username.reserved";
        }
        if (isLocalAccount(username)) {
            return "username.in.use";
        }
        if (accountDao.existsIgnoringCase(username)) {
            return "username.differs.in.case.only";
        }
        if (isKnownPerson(username)) {
            return "username.known";
        }
        return hasStoredRights(username) ? "username.in.use" : null;
    }

    /** A name that still has permissions or group memberships counts as taken. */
    private boolean hasStoredRights(String username) {
        final String principal =
                getPrincipal(new EntityIdentifier(username, IPerson.class)).getPrincipalString();
        return permissionStore.select(null, principal, null, null, null).length > 0
                || countStoredMemberships(username) > 0;
    }

    private boolean isKnownPerson(String username) {
        if (userIdentityStore.getPortalUserId(username) != null) {
            return true;
        }
        if (personAttributeDao.getPerson(username, null) == null) {
            return false;
        }
        // An attribute source of a site can answer for every name, also for a random one. Then
        // only the portal's own users count.
        return personAttributeDao.getPerson(UUID.randomUUID().toString(), null) == null;
    }

    /** Whether the user may create a local account with this user name. */
    public boolean canCreateUser(IPerson currentUser, String username) {
        return getPrincipal(currentUser).hasPermission("UP_USERS", "EDIT_USER", username);
    }

    private static IAuthorizationPrincipal getPrincipal(IPerson person) {
        return getPrincipal(person.getEntityIdentifier());
    }

    private static IAuthorizationPrincipal getPrincipal(EntityIdentifier ei) {
        return AuthorizationServiceFacade.instance().newPrincipal(ei.getKey(), ei.getType());
    }

    /**
     * Returns the collection of attributes that the specified currentUser can edit.
     *
     * @param currentUser
     * @return
     */
    public List<Preference> getEditableUserAttributes(IPerson currentUser) {

        EntityIdentifier ei = currentUser.getEntityIdentifier();
        IAuthorizationPrincipal ap =
                AuthorizationServiceFacade.instance().newPrincipal(ei.getKey(), ei.getType());

        List<Preference> allowedAttributes = new ArrayList<Preference>();
        for (Preference attr : accountEditAttributes) {
            if (ap.hasPermission("UP_USERS", "EDIT_USER_ATTRIBUTE", attr.getName())) {
                allowedAttributes.add(attr);
            }
        }
        return allowedAttributes;
    }

    public List<GroupedPersonAttribute> groupPersonAttributes(
            final IPersonAttributes user, final HttpServletRequest request) {

        // get the locale for the current user
        final Locale locale = getCurrentUserLocale(request);

        // construct a list of grouped user attributes for the specified user
        final List<GroupedPersonAttribute> displayAttributes =
                new ArrayList<GroupedPersonAttribute>();
        for (Map.Entry<String, List<Object>> attr : user.getAttributes().entrySet()) {

            // get the display name for this user attribute
            final String displayName =
                    messageSource.getMessage(
                            "attribute.displayName.".concat(attr.getKey()),
                            new Object[] {},
                            attr.getKey(),
                            locale);
            boolean found = false;

            // if this display name and value is already in the list, add this
            // new attribute name to that group
            for (GroupedPersonAttribute displayAttribute : displayAttributes) {
                if (displayAttribute.getDisplayName().equals(displayName)
                        && attr.getValue().equals(displayAttribute.getValues())) {
                    displayAttribute.getAttributeNames().add(attr.getKey());
                    found = true;
                    break;
                }
            }

            // otherwise add a new group
            if (!found) {
                final GroupedPersonAttribute displayAttribute =
                        new GroupedPersonAttribute(displayName, attr.getValue(), attr.getKey());
                displayAttributes.add(displayAttribute);
            }
        }

        Collections.sort(displayAttributes, new GroupedPersonAttributeByNameComparator());
        return displayAttributes;
    }

    public boolean canDeleteUser(IPerson currentUser, String target) {

        // Only a local account can be deleted, and nobody deletes their own
        if (!isLocalAccount(target) || currentUser.getName().equalsIgnoreCase(target)) {
            return false;
        }

        EntityIdentifier ei = currentUser.getEntityIdentifier();
        IAuthorizationPrincipal ap =
                AuthorizationServiceFacade.instance().newPrincipal(ei.getKey(), ei.getType());
        // TODO create new user editing permission
        return (ap.hasPermission("UP_USERS", "DELETE_USER", target));
    }

    public void deleteAccount(IPerson currentUser, String target) {

        if (!canDeleteUser(currentUser, target)) {
            throw new RuntimeException(
                    "Current user "
                            + currentUser.getName()
                            + " does not have permissions to update person "
                            + target);
        }

        ILocalAccountPerson person = accountDao.getPerson(target);

        accountDao.deleteAccount(person);
        log.info("Account " + person.getName() + " successfully deleted");
    }

    /**
     * Creates a local account with the user name, the password and those attributes of the form
     * that the user may edit.
     *
     * @throws NewUsernameException if a new account can't have the name ({@link
     *     #getNewUsernameProblem}), also when another request has just created it
     * @throws RuntimeException if the user may not create the account
     */
    public void createAccount(IPerson currentUser, PersonForm form) {
        final String username = form.getUsername();
        if (!canCreateUser(currentUser, username)) {
            throw new RuntimeException(
                    "Current user "
                            + currentUser.getName()
                            + " does not have permissions to create person "
                            + username);
        }
        saveAccount(currentUser, createPerson(username), form);
    }

    /** One at a time, because no key of the database compares names without their case. */
    private synchronized ILocalAccountPerson createPerson(String username) {
        final String problem = getNewUsernameProblem(username);
        if (problem != null) {
            throw new NewUsernameException(username, problem, null);
        }
        try {
            return accountDao.createPerson(username);
        } catch (DataIntegrityViolationException e) {
            // Another server of the cluster was faster
            throw new NewUsernameException(username, "username.in.use", e);
        }
    }

    public void updateAccount(IPerson currentUser, PersonForm form) {

        final ILocalAccountPerson account = accountDao.getPerson(form.getId());

        /*
         * SANITY CHECK #1:  Is the user permitted to modify this account?
         * (Presumably this check was already made when the page was rendered,
         * but re-checking alleviates danger from cleverly-crafted HTTP
         * requests.)
         */
        if (!canEditUser(currentUser, account.getName())) {
            throw new RuntimeException(
                    "Current user "
                            + currentUser.getName()
                            + " does not have permissions to update person "
                            + account.getName());
        }

        saveAccount(currentUser, account, form);
    }

    private void saveAccount(IPerson currentUser, ILocalAccountPerson account, PersonForm form) {
        // Used w/ check #2
        IAuthorizationPrincipal ap = getPrincipal(currentUser);

        // update the account attributes to match those specified in the form
        List<Preference> editableAttributes = getEditableUserAttributes(currentUser);
        for (Preference editableAttribute : editableAttributes) {
            String attributeName = editableAttribute.getName();

            /*
             * SANITY CHECK #2:  Should never fail since getEditableUserAttributes should return only
             * editable attribute names, but do this anyway just in case.
             */
            if (!ap.hasPermission("UP_USERS", "EDIT_USER_ATTRIBUTE", attributeName)) {
                throw new RuntimeException(
                        "Current user "
                                + currentUser.getName()
                                + " does not have permissions to edit attribute "
                                + attributeName);
            }

            if (form.getAttributes().get(attributeName) == null
                    || form.getAttributes().get(attributeName).isBlank()) {
                account.removeAttribute(attributeName);
            } else {
                account.setAttribute(
                        attributeName, form.getAttributes().get(attributeName).getValue());
            }
        }

        // if a new password has been specified, update the account password
        if (StringUtils.isNotBlank(form.getPassword())) {
            account.setPassword(passwordService.encryptPassword(form.getPassword()));
            account.setLastPasswordChange(new Date());
            account.removeAttribute(ATTR_LOGIN_TOKEN);
            account.removeAttribute(ATTR_LOGIN_TOKEN_ISSUED);
        }

        accountDao.updateAccount(account);
        log.info("Account " + account.getName() + " successfully updated");
    }

    public String getRandomToken() {
        String token = RandomStringUtils.secure().nextAlphanumeric(20);
        return token;
    }

    /**
     * Give the account a new password reset token, dated now. The caller saves the account. A token
     * works for the reset token lifetime after this.
     */
    public void issueLoginToken(ILocalAccountPerson account) {
        account.setAttribute(ATTR_LOGIN_TOKEN, getRandomToken());
        account.setAttribute(ATTR_LOGIN_TOKEN_ISSUED, clock.instant().toString());
    }

    /**
     * Whether the token is the account's reset token but too old to use. A token without an issue
     * time, such as one issued before uPortal 6.0, counts as expired.
     */
    public boolean isLoginTokenExpired(String username, String token) {
        final ILocalAccountPerson person = accountDao.getPerson(username);
        return person != null
                && token != null
                && token.equals(person.getAttributeValue(ATTR_LOGIN_TOKEN))
                && !isLoginTokenCurrent(person);
    }

    private boolean isLoginTokenCurrent(ILocalAccountPerson person) {
        final Object issued = person.getAttributeValue(ATTR_LOGIN_TOKEN_ISSUED);
        if (issued == null) {
            return false;
        }
        try {
            return !clock.instant()
                    .isAfter(Instant.parse(issued.toString()).plus(resetTokenLifetime));
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public boolean validateLoginToken(String username, String token) {
        ILocalAccountPerson person = accountDao.getPerson(username);
        if (person != null) {
            Object recordedToken = person.getAttributeValue(ATTR_LOGIN_TOKEN);
            if (recordedToken != null && recordedToken.equals(token)) {
                if (!isLoginTokenCurrent(person)) {
                    if (log.isInfoEnabled()) {
                        log.info("Expired security token for user:  " + username);
                    }
                    return false;
                }
                if (log.isInfoEnabled()) {
                    log.info("Successfully validated security token for user:  " + username);
                }
                return true;
            } else {
                // Never log a token: the recorded one would let a log reader reset the account
                if (log.isInfoEnabled()) {
                    log.info("Unable to validate security token for user:  " + username);
                }
            }
        } else {
            if (log.isInfoEnabled()) {
                log.info("Unable to validate security token;  person not found:  " + username);
            }
        }
        return false;
    }

    /**
     * Forgot Password: give the user name's local account a new reset token and email it a link.
     * The caller shows the same page whatever happens here, so that the page does not tell anyone
     * which accounts exist. Nothing is sent to an unknown user name or an account without an email
     * address, and a failed send is logged at ERROR for administrators.
     */
    public void requestPasswordReset(HttpServletRequest request, String username) {
        final ILocalAccountPerson account =
                StringUtils.isBlank(username) ? null : accountDao.getPerson(username.trim());
        if (account == null) {
            // The user name is not logged: people sometimes type a password into that field
            log.debug("Forgot Password: no local account has the user name given");
            return;
        }
        final Object mail = account.getAttributeValue(ILocalAccountPerson.ATTR_MAIL);
        if (mail == null || StringUtils.isBlank(mail.toString())) {
            log.warn(
                    "Forgot Password: account "
                            + account.getName()
                            + " has no email address, so no reset email was sent");
            return;
        }
        issueLoginToken(account);
        accountDao.updateAccount(account);
        try {
            sendLoginToken(request, account);
        } catch (RuntimeException e) {
            // The page stays the same, so this is how administrators learn
            log.error(
                    "Unable to send the password reset email for account " + account.getName(), e);
        }
    }

    public void sendLoginToken(HttpServletRequest request, ILocalAccountPerson account) {
        sendLoginToken(request, account, passwordResetNotification);
    }

    /**
     * @throws RuntimeException if the notification can't be sent
     */
    public void sendLoginToken(
            HttpServletRequest request,
            ILocalAccountPerson account,
            IPasswordResetNotification notification) {

        Locale locale = getCurrentUserLocale(request);

        IPortalUrlBuilder builder =
                urlProvider.getPortalUrlBuilderByPortletFName(
                        request, PORTLET_FNAME_LOGIN, UrlType.RENDER);
        IPortletUrlBuilder portletUrlBuilder = builder.getTargetedPortletUrlBuilder();
        portletUrlBuilder.addParameter("username", account.getName());
        portletUrlBuilder.addParameter(
                "loginToken", (String) account.getAttributeValue(ATTR_LOGIN_TOKEN));
        portletUrlBuilder.setPortletMode(PortletMode.VIEW);
        portletUrlBuilder.setWindowState(WindowState.MAXIMIZED);

        try {
            String path = fixPortletPath(request, builder);

            URL url =
                    new URL(
                            request.getScheme(),
                            request.getServerName(),
                            request.getServerPort(),
                            path);

            notification.sendNotification(url, account, locale);
        } catch (MalformedURLException e) {
            throw new IllegalStateException("The request has no address for a link", e);
        }
    }

    /**
     * Similar to updateAccount, but narrowed to the password and re-tooled to work as the guest
     * user (which is what you are, when you have a valid security token).
     */
    public void createPassword(PersonForm form, String token) {

        final String username = form.getUsername();

        // Re-validate the token to prevent URL hacking
        if (!validateLoginToken(username, token)) {
            throw new RuntimeException(
                    "Attempt to set a password for user '"
                            + username
                            + "' without a valid security token");
        }

        final String password = form.getPassword();
        if (StringUtils.isNotBlank(password)) {
            if (!password.equals(form.getConfirmPassword())) {
                throw new RuntimeException("Passwords don't match");
            }

            ILocalAccountPerson account = accountDao.getPerson(username);
            account.setPassword(passwordService.encryptPassword(password));
            account.setLastPasswordChange(new Date());
            account.removeAttribute(ATTR_LOGIN_TOKEN);
            account.removeAttribute(ATTR_LOGIN_TOKEN_ISSUED);
            accountDao.updateAccount(account);
            if (log.isInfoEnabled()) {
                log.info("Password created for account:  " + account);
            }
        } else {
            throw new RuntimeException(
                    "Attempt to set a password for user '"
                            + form.getUsername()
                            + "' but the password was blank");
        }
    }

    protected Locale getCurrentUserLocale(final HttpServletRequest request) {
        final IPerson person = personManager.getPerson(request);
        final Locale[] userLocales = localeStore.getUserLocales(person);
        final LocaleManager localeManager =
                localeManagerFactory.createLocaleManager(person, Arrays.asList(userLocales));
        final Locale locale = localeManager.getLocales().get(0);
        return locale;
    }

    /**
     * This entire method is a hack! The login portlet URL only seems to load correctly if you pass
     * in the folder name for the guest layout. For the short term, allow configuration of the
     * folder name and manually re-write the URL to include the folder if it doesn't already.
     *
     * <p>This is terrible and needs to go away as soon as I can find a better approach.
     *
     * @param request
     * @param urlBuilder
     * @return
     */
    private String fixPortletPath(HttpServletRequest request, IPortalUrlBuilder urlBuilder) {
        String path = urlBuilder.getUrlString();
        String context = request.getContextPath();
        if (StringUtils.isBlank(context)) {
            context = "/";
        }

        if (!path.startsWith(context + "/f/")) {
            return path.replaceFirst(context, context + "/f/" + loginPortletFolderName);
        }

        return path;
    }
}
