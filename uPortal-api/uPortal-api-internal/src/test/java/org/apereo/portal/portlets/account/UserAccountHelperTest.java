/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.portlets.account;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.naming.CompositeName;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.apereo.portal.portlets.StringListAttribute;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPortalPasswordService;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.GroupService;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The following methods are excluded from unit testing. It is difficult to mock objects that are
 * instantiated and referenced inside of these methods IAuthorizationPrincipal ap =
 * AuthorizationServiceFacade.instance().newPrincipal(ei.getKey(), ei.getType());
 *
 * <p>1. deleteAccount 2. updateAccount
 */
public class UserAccountHelperTest {

    private static Set<String> CURRENT_ATTRIBUTE_NAMES;

    private static List<Object> CURRENT_ATTRIBUTE_VALUES;

    private static final String TEST_ATTRIBUTE_NAME = "attr_name_0";

    private static final String TEST_USER_NAME = "Jane Doe";

    private static final String TEST_USER_PASSWORD = "Passwd";

    private static final String TEST_USER_ENCRYPTED_PASSWORD = "fSZw5aspk34SQkQuM";

    private static final String TEST_USER_LOGIN_TOKEN = "16526520982";

    private static final Instant NOW = Instant.parse("2026-10-11T12:00:00Z");

    /** When the test account's token was issued: within the default lifetime of one hour. */
    private static final String TOKEN_ISSUED = "2026-10-11T11:30:00Z";

    private UserAccountHelper userAccountHelper;

    @Mock private ILocalAccountDao accountDao;

    @Mock private ILocalAccountPerson accountPerson;

    @Mock private IPortalPasswordService passwordService;

    @Mock private IPerson person;

    private IPersonAttributeDao personAttributeDao;

    private IUserIdentityStore userIdentityStore;

    private IPermissionStore permissionStore;

    /** The groups that have each person as a direct member. */
    private final Set<IEntityGroup> parentGroups = new HashSet<>();

    static {
        CURRENT_ATTRIBUTE_NAMES =
                Collections.unmodifiableSet(
                        new HashSet<>(
                                Arrays.asList(
                                        new String[] {
                                            "attr_name_0",
                                            "attr_name_1",
                                            "attr_name_2",
                                            "attr_name_3"
                                        })));

        CURRENT_ATTRIBUTE_VALUES =
                Collections.unmodifiableList(
                        new ArrayList<>(Arrays.asList(new String[] {"attr_value_0"})));
    }

    @BeforeEach
    public void setup() throws Exception {
        // First, so that it does not replace the mocks the helper is given below
        MockitoAnnotations.initMocks(this);
        userAccountHelper = new UserAccountHelper();
        userAccountHelper.setAccountEditAttributes(generateAccountEditPreferences());
        accountDao = mock(ILocalAccountDao.class);
        accountPerson = mock(ILocalAccountPerson.class);
        passwordService = mock(IPortalPasswordService.class);
        person = mock(IPerson.class);

        when(accountPerson.getName()).thenReturn(TEST_USER_NAME);
        when(accountPerson.getPassword()).thenReturn(TEST_USER_PASSWORD);
        when(accountPerson.getId()).thenReturn(10000l);
        when(accountPerson.getAttributeValue("loginToken")).thenReturn(TEST_USER_LOGIN_TOKEN);
        when(accountPerson.getAttributeValue("loginTokenIssued")).thenReturn(TOKEN_ISSUED);
        when(accountDao.getCurrentAttributeNames()).thenReturn(CURRENT_ATTRIBUTE_NAMES);
        when(accountPerson.getAttributeValues(TEST_ATTRIBUTE_NAME))
                .thenReturn(CURRENT_ATTRIBUTE_VALUES);
        when(accountDao.getPerson(TEST_USER_NAME)).thenReturn(accountPerson);
        when(passwordService.encryptPassword(TEST_USER_PASSWORD))
                .thenReturn(TEST_USER_ENCRYPTED_PASSWORD);
        when(person.getUserName()).thenReturn(TEST_USER_NAME);

        final PersonFactory personFactory = new PersonFactory();
        personFactory.setGuestUsernamesProperty("guest, visitor");
        personFactory.init();
        personAttributeDao = mock(IPersonAttributeDao.class);
        userIdentityStore = mock(IUserIdentityStore.class);
        when(userIdentityStore.getPortalUserId(any())).thenReturn(null);
        userAccountHelper.setPersonAttributeDao(personAttributeDao);
        userAccountHelper.setUserIdentityStore(userIdentityStore);
        permissionStore = mock(IPermissionStore.class);
        when(permissionStore.select(any(), any(), any(), any(), any()))
                .thenReturn(new IPermission[0]);
        userAccountHelper.setPermissionStore(permissionStore);
        userAccountHelper.setLocalAccountDao(accountDao);
        userAccountHelper.setPortalPasswordService(passwordService);
        userAccountHelper.setClock(Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** Runs the test with a user who has these UP_USERS permissions, each "activity target". */
    private void withPermissions(Runnable test, String... permissions) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class);
        for (String permission : permissions) {
            final String[] parts = permission.split(" ", 2);
            when(principal.hasPermission("UP_USERS", parts[0], parts[1])).thenReturn(true);
        }
        when(person.getName()).thenReturn("editor");
        when(person.getEntityIdentifier())
                .thenReturn(new EntityIdentifier("editor", IPerson.class));
        final AuthorizationServiceFacade facade = mock(AuthorizationServiceFacade.class);
        when(facade.newPrincipal(any(), eq(IPerson.class)))
                .thenAnswer(
                        call -> {
                            final IAuthorizationPrincipal other =
                                    mock(IAuthorizationPrincipal.class);
                            when(other.getPrincipalString()).thenReturn("2." + call.getArgument(0));
                            return other;
                        });
        doReturn(principal).when(facade).newPrincipal("editor", IPerson.class);
        final IEntity member = mock(IEntity.class);
        when(member.getParentGroups()).thenReturn(parentGroups);
        try (MockedStatic<AuthorizationServiceFacade> instance =
                        mockStatic(AuthorizationServiceFacade.class);
                MockedStatic<GroupService> groups = mockStatic(GroupService.class)) {
            groups.when(() -> GroupService.getEntity(any(), eq(IPerson.class))).thenReturn(member);
            instance.when(AuthorizationServiceFacade::instance).thenReturn(facade);
            test.run();
        }
    }

    private PersonForm newAccount(String username) {
        final PersonForm form = userAccountHelper.getNewAccountForm();
        form.setUsername(username);
        form.setPassword(TEST_USER_PASSWORD);
        form.getAttributes().put("pref_name_1", new StringListAttribute(new String[] {"one"}));
        form.getAttributes().put("attr_name_1", new StringListAttribute(new String[] {"two"}));
        return form;
    }

    @Test
    public void createsAnAccountWithTheAttributesThatTheUserMayEdit() {
        final ILocalAccountPerson created = mock(ILocalAccountPerson.class);
        when(accountDao.createPerson("new")).thenReturn(created);

        withPermissions(
                () -> userAccountHelper.createAccount(person, newAccount("new")),
                "EDIT_USER new",
                "EDIT_USER_ATTRIBUTE pref_name_1");

        verify(created).setAttribute("pref_name_1", Collections.singletonList("one"));
        verify(created, never()).setAttribute(eq("attr_name_1"), anyList());
        verify(created).setPassword(TEST_USER_ENCRYPTED_PASSWORD);
        verify(accountDao).updateAccount(created);
    }

    @Test
    public void createsNothingWithoutThePermissionForTheName() {
        withPermissions(
                () -> {
                    assertFalse(userAccountHelper.canCreateUser(person, "new"));
                    assertThrows(
                            RuntimeException.class,
                            () -> userAccountHelper.createAccount(person, newAccount("new")));
                    // The permission for oneself is for an account that exists
                    assertThrows(
                            RuntimeException.class,
                            () -> userAccountHelper.createAccount(person, newAccount("editor")));
                },
                "EDIT_USER other",
                "EDIT_USER SELF");

        verify(accountDao, never()).createPerson(any());
    }

    @Test
    public void createsNothingWhenTheNameIsTaken() {
        withPermissions(
                () ->
                        assertThrows(
                                RuntimeException.class,
                                () ->
                                        userAccountHelper.createAccount(
                                                person, newAccount(TEST_USER_NAME))),
                "EDIT_USER " + TEST_USER_NAME);

        verify(accountDao, never()).createPerson(any());
        verify(accountDao, never()).updateAccount(any());
    }

    private void assertProblem(String problem, String... usernames) {
        for (String username : usernames) {
            withPermissions(
                    () ->
                            assertEquals(
                                    problem,
                                    userAccountHelper.getNewUsernameProblem(username),
                                    username));
        }
    }

    @Test
    public void createsAccountsOnlyForAcceptableNames() {
        assertProblem(null, "new", "New User", "zo\u00eb \u674e");
        assertProblem("please.enter.username", null, "", " ", "\u00a0", "\u200b");
        assertProblem("username.space.at.end", " new", "new ", "new\u00a0", "\u3000new");
        assertProblem("username.too.long", String.join("", Collections.nCopies(101, "x")));
        assertProblem("username.reserved", "guest", "GUEST", "visitor", "system", "System");
        assertProblem("username.invisible.character", "guest\u200b", "\u200bnew", "ne\u00adw");
        assertProblem("username.in.use", TEST_USER_NAME);
        when(accountDao.existsIgnoringCase("jane doe")).thenReturn(true);
        assertProblem("username.differs.in.case.only", "jane doe");

        withPermissions(
                () ->
                        assertThrows(
                                RuntimeException.class,
                                () -> userAccountHelper.createAccount(person, newAccount("guest"))),
                "EDIT_USER guest");
        verify(accountDao, never()).createPerson(any());
    }

    @Test
    public void createsNoAccountForAPersonWhomThePortalKnows() {
        when(userIdentityStore.getPortalUserId("signed-in")).thenReturn(12);
        when(personAttributeDao.getPerson("ldap-user", null))
                .thenReturn(mock(IPersonAttributes.class));

        assertProblem("username.known", "signed-in", "ldap-user");
    }

    @Test
    public void countsANameWithPermissionsAsTaken() {
        when(permissionStore.select(null, "2.kept", null, null, null))
                .thenReturn(new IPermission[] {mock(IPermission.class)});

        assertProblem("username.in.use", "kept");
        assertProblem(null, "new");
    }

    @Test
    public void countsANameWithGroupMembershipsAsTaken() throws Exception {
        final IEntityGroup group = mock(IEntityGroup.class);
        parentGroups.add(group);

        when(group.getServiceName()).thenReturn(new CompositeName("local"));
        assertProblem("username.in.use", "kept");

        // Computed from the person's attributes
        when(group.getServiceName()).thenReturn(new CompositeName("pags"));
        assertProblem(null, "new");
    }

    @Test
    public void saysThatANameIsTakenWhenAnotherRequestWasFaster() {
        when(accountDao.createPerson("new")).thenThrow(new DataIntegrityViolationException("key"));

        withPermissions(
                () ->
                        assertEquals(
                                "username.in.use",
                                assertThrows(
                                                NewUsernameException.class,
                                                () ->
                                                        userAccountHelper.createAccount(
                                                                person, newAccount("new")))
                                        .getProblem()),
                "EDIT_USER new");
        verify(accountDao, never()).updateAccount(any());
    }

    @Test
    public void createsAccountsWhenTheDirectoryAnswersForEveryName() {
        when(userIdentityStore.getPortalUserId("signed-in")).thenReturn(12);
        when(personAttributeDao.getPerson(any(), any())).thenReturn(mock(IPersonAttributes.class));

        assertProblem(null, "new");
        assertProblem("username.known", "signed-in");
    }

    @Test
    public void deletesTheAccountsOfOthersOnly() {
        when(accountDao.getPerson("editor")).thenReturn(accountPerson);
        when(accountDao.getPerson("ldap-user")).thenReturn(null);
        withPermissions(
                () -> {
                    assertTrue(userAccountHelper.canDeleteUser(person, TEST_USER_NAME));
                    assertFalse(userAccountHelper.canDeleteUser(person, "editor"));
                    assertFalse(userAccountHelper.canDeleteUser(person, "ldap-user"));
                    assertThrows(
                            RuntimeException.class,
                            () -> userAccountHelper.deleteAccount(person, "editor"));
                },
                "DELETE_USER " + TEST_USER_NAME,
                "DELETE_USER editor",
                "DELETE_USER ldap-user");
        verify(accountDao, never()).deleteAccount(any());
    }

    @Test
    public void countsTheGroupsThatThePortalStores() throws Exception {
        final Set<IEntityGroup> groups = new HashSet<>();
        for (String service : new String[] {"local", "pags", "local"}) {
            final IEntityGroup group = mock(IEntityGroup.class);
            when(group.getServiceName()).thenReturn(new CompositeName(service));
            groups.add(group);
        }
        final IEntity member = mock(IEntity.class);
        when(member.getParentGroups()).thenReturn(groups);
        try (MockedStatic<GroupService> service = mockStatic(GroupService.class)) {
            service.when(() -> GroupService.getEntity("amy", IPerson.class)).thenReturn(member);
            assertEquals(2, userAccountHelper.countStoredMemberships("amy"));
        }
    }

    @Test
    public void needsALocalAccountToEditAUser() {
        when(accountDao.getPerson("editor")).thenReturn(accountPerson);
        withPermissions(
                () -> {
                    assertTrue(userAccountHelper.canEditUser(person, "editor"));
                    assertTrue(userAccountHelper.hasEditPermission(person, "ldap-user"));
                    assertFalse(userAccountHelper.canEditUser(person, "ldap-user"));
                    assertFalse(userAccountHelper.hasEditPermission(person, TEST_USER_NAME));
                    assertFalse(userAccountHelper.canEditUser(person, TEST_USER_NAME));
                },
                "EDIT_USER SELF",
                "EDIT_USER ldap-user");
    }

    @Test
    public void testGetNewAccountForm() {
        PersonForm personForm = userAccountHelper.getNewAccountForm();
        Map<String, StringListAttribute> personAttributeList = personForm.getAttributes();
        assertNotNull(personForm);
        assertEquals(4, personAttributeList.size());
    }

    @Test
    public void testGetForm() {
        PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        assertEquals(personForm.getId(), 10000l);
        assertEquals(personForm.getUsername(), TEST_USER_NAME);
        // validate person attributes
        Map<String, StringListAttribute> personAttributes = personForm.getAttributes();
        assertNotNull(personAttributes);
        StringListAttribute attributeValues = personAttributes.get(TEST_ATTRIBUTE_NAME);
        List<String> values = attributeValues.getValue();
        assertEquals(values.get(0), CURRENT_ATTRIBUTE_VALUES.get(0));
    }

    @Test
    public void testGetCustomAttributes() {
        PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        personForm.setAttributes(getPersonAttributes());
        assertEquals(3, personForm.getAttributes().size());

        // initialized expected custom attributes
        final Set<String> expectedAttributeKeys = new HashSet<>();
        expectedAttributeKeys.add("pref_name_2");
        expectedAttributeKeys.add("pref_name_3");

        // get collection of the user's attributes that are 'custom' or filtered
        Map<String, StringListAttribute> customAttributes = personForm.getCustomAttributes();

        // get custom attributes. should have filter out 'pref_name_1'
        assertEquals(2, customAttributes.size());
        Set<String> actualAttributeKeys = customAttributes.keySet();
        assertEquals(expectedAttributeKeys, actualAttributeKeys);
    }

    @Test
    public void testGetFormWithNullUserName() {
        assertThrows(NullPointerException.class, () -> userAccountHelper.getForm(null));
    }

    @Test
    public void testValidateLoginToken() {
        boolean isTokenValid =
                userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN);
        assertTrue(isTokenValid);

        // Check NULL as login user
        boolean isTokenValid1 = userAccountHelper.validateLoginToken(null, TEST_USER_LOGIN_TOKEN);
        assertFalse(isTokenValid1);

        // Check NULL as token
        boolean isTokenValid2 = userAccountHelper.validateLoginToken(TEST_USER_NAME, null);
        assertFalse(isTokenValid2);
    }

    @Test
    public void testCreatePasswordIncorrectMatch() {
        PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        personForm.setPassword(TEST_USER_PASSWORD);
        personForm.setConfirmPassword("REPEAT_PASSWORD_INCORRECT");
        assertThrows(
                RuntimeException.class,
                () -> userAccountHelper.createPassword(personForm, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testBlankPassword() {
        PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        personForm.setPassword("");
        assertThrows(
                RuntimeException.class,
                () -> userAccountHelper.createPassword(personForm, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testDeleteAccount() {
        boolean canDelete = userAccountHelper.canDeleteUser(person, "TEST");
        assertFalse(canDelete);
    }

    /**
     * @return
     */
    private List<Preference> generateAccountEditPreferences() {
        List<Preference> accountEditPreferences = new ArrayList<>();
        Preference preference = new Preference();
        preference.setName("pref_name_0");
        preference.setDescription("pref_description_0");
        accountEditPreferences.add(preference);
        preference = new Preference();
        preference.setName("pref_name_1");
        preference.setDescription("pref_description_1");
        accountEditPreferences.add(preference);
        return accountEditPreferences;
    }

    /**
     * @return
     */
    private Map<String, StringListAttribute> getPersonAttributes() {
        Map<String, StringListAttribute> personAttributes = new HashMap<>();
        personAttributes.put("pref_name_1", new StringListAttribute());
        personAttributes.put("pref_name_2", new StringListAttribute());
        personAttributes.put("pref_name_3", new StringListAttribute());
        return personAttributes;
    }

    /** The token check logs who and whether, never a token (MOD-D19 password flows). */
    @Test
    public void testValidateLoginTokenLogsNoToken() {
        final Logger logger = (Logger) LoggerFactory.getLogger(UserAccountHelper.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        final Level level = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        final String submitted = "submitted-token-77";
        try {
            assertFalse(userAccountHelper.validateLoginToken(TEST_USER_NAME, submitted));
            assertTrue(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(level);
        }

        assertEquals(2, appender.list.size());
        for (ILoggingEvent event : appender.list) {
            final String message = event.getFormattedMessage();
            assertTrue(message.contains(TEST_USER_NAME), message);
            assertFalse(message.contains(TEST_USER_LOGIN_TOKEN), message);
            assertFalse(message.contains(submitted), message);
        }
    }

    @Test
    public void testIssueLoginTokenDatesTheToken() {
        userAccountHelper.issueLoginToken(accountPerson);
        verify(accountPerson)
                .setAttribute(
                        org.mockito.ArgumentMatchers.eq("loginToken"),
                        org.mockito.ArgumentMatchers.<String>argThat(
                                token -> token.length() == 20));
        verify(accountPerson).setAttribute("loginTokenIssued", NOW.toString());
    }

    @Test
    public void testLoginTokenWorksUntilItsLifetimeEnds() {
        when(accountPerson.getAttributeValue("loginTokenIssued"))
                .thenReturn("2026-10-11T11:00:00Z");
        assertTrue(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
        assertFalse(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));

        when(accountPerson.getAttributeValue("loginTokenIssued"))
                .thenReturn("2026-10-11T10:59:59Z");
        assertFalse(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
        assertTrue(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testResetTokenLifetimeIsConfigurable() {
        userAccountHelper.setResetTokenLifetime("PT10M");
        assertFalse(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
        userAccountHelper.setResetTokenLifetime("PT30M");
        assertTrue(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testResetTokenLifetimeMustBePositive() {
        assertThrows(
                IllegalArgumentException.class,
                () -> userAccountHelper.setResetTokenLifetime("PT0S"));
    }

    @Test
    public void testLoginTokenWithoutAnIssueTimeIsExpired() {
        when(accountPerson.getAttributeValue("loginTokenIssued")).thenReturn(null);
        assertFalse(userAccountHelper.validateLoginToken(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
        assertTrue(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));

        when(accountPerson.getAttributeValue("loginTokenIssued")).thenReturn("yesterday");
        assertTrue(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testOnlyTheRightTokenIsReportedExpired() {
        when(accountPerson.getAttributeValue("loginTokenIssued"))
                .thenReturn("2026-10-11T09:00:00Z");
        assertFalse(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, "wrong-token"));
        assertFalse(userAccountHelper.isLoginTokenExpired(TEST_USER_NAME, null));
        assertFalse(userAccountHelper.isLoginTokenExpired("nobody", TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testCreatePasswordRefusesAnExpiredToken() {
        when(accountPerson.getAttributeValue("loginTokenIssued"))
                .thenReturn("2026-10-11T09:00:00Z");
        final PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        personForm.setPassword(TEST_USER_PASSWORD);
        personForm.setConfirmPassword(TEST_USER_PASSWORD);
        assertThrows(
                RuntimeException.class,
                () -> userAccountHelper.createPassword(personForm, TEST_USER_LOGIN_TOKEN));
    }

    @Test
    public void testCreatePasswordRemovesTheTokenAndItsIssueTime() {
        final PersonForm personForm = userAccountHelper.getForm(TEST_USER_NAME);
        personForm.setPassword(TEST_USER_PASSWORD);
        personForm.setConfirmPassword(TEST_USER_PASSWORD);
        userAccountHelper.createPassword(personForm, TEST_USER_LOGIN_TOKEN);
        verify(accountPerson).setPassword(TEST_USER_ENCRYPTED_PASSWORD);
        verify(accountPerson).removeAttribute("loginToken");
        verify(accountPerson).removeAttribute("loginTokenIssued");
    }

    /** The helper with sendLoginToken, which builds the portal URL, replaced by a no-op. */
    private UserAccountHelper helperThatSendsNothing() {
        final UserAccountHelper helper = spy(userAccountHelper);
        doNothing().when(helper).sendLoginToken(any(), any(ILocalAccountPerson.class));
        return helper;
    }

    @Test
    public void testRequestPasswordResetSendsANewTokenToTheAccount() {
        when(accountPerson.getAttributeValue(ILocalAccountPerson.ATTR_MAIL))
                .thenReturn("jane@example.org");
        final UserAccountHelper helper = helperThatSendsNothing();
        final HttpServletRequest request = mock(HttpServletRequest.class);

        helper.requestPasswordReset(request, TEST_USER_NAME);

        verify(accountPerson).setAttribute("loginTokenIssued", NOW.toString());
        verify(accountDao).updateAccount(accountPerson);
        verify(helper).sendLoginToken(request, accountPerson);
    }

    @Test
    public void testRequestPasswordResetSendsNothingToAnUnknownName() {
        final UserAccountHelper helper = helperThatSendsNothing();
        helper.requestPasswordReset(mock(HttpServletRequest.class), "nobody");
        helper.requestPasswordReset(mock(HttpServletRequest.class), " ");
        helper.requestPasswordReset(mock(HttpServletRequest.class), null);
        verify(accountDao, never()).updateAccount(any());
        verify(helper, never()).sendLoginToken(any(), any(ILocalAccountPerson.class));
    }

    @Test
    public void testRequestPasswordResetSendsNothingWithoutAnEmailAddress() {
        final UserAccountHelper helper = helperThatSendsNothing();
        helper.requestPasswordReset(mock(HttpServletRequest.class), TEST_USER_NAME);
        verify(accountPerson, never()).setAttribute(any(String.class), any(String[].class));
        verify(accountDao, never()).updateAccount(any());
        verify(helper, never()).sendLoginToken(any(), any(ILocalAccountPerson.class));
    }

    /** A failed send must not change the page, which would show that the account exists. */
    @Test
    public void testRequestPasswordResetLogsAFailedSendAtError() {
        when(accountPerson.getAttributeValue(ILocalAccountPerson.ATTR_MAIL))
                .thenReturn("jane@example.org");
        final UserAccountHelper helper = spy(userAccountHelper);
        doThrow(new IllegalStateException("no portal URL"))
                .when(helper)
                .sendLoginToken(any(), any(ILocalAccountPerson.class));
        final Logger logger = (Logger) LoggerFactory.getLogger(UserAccountHelper.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            helper.requestPasswordReset(mock(HttpServletRequest.class), TEST_USER_NAME);
        } finally {
            logger.detachAppender(appender);
        }
        final ILoggingEvent error = appender.list.get(appender.list.size() - 1);
        assertEquals(Level.ERROR, error.getLevel());
        assertTrue(error.getFormattedMessage().contains(TEST_USER_NAME));
    }
}
