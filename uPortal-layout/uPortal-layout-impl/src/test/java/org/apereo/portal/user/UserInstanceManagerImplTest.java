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
package org.apereo.portal.user;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.apache.commons.lang3.SerializationUtils;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.i18n.SessionLocales;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.UserLayoutManagerFactory;
import org.apereo.portal.layout.profile.IProfileMapper;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

public class UserInstanceManagerImplTest {

    private final IPerson user = mock(IPerson.class);
    private final IPerson guest = mock(IPerson.class);
    private final IPersonManager personManager = mock(IPersonManager.class);
    private final UserInstanceManagerImpl manager = new UserInstanceManagerImpl();

    /** Set by a test to act as another request that logs out while the person is read. */
    private Runnable afterPersonRead = () -> {};

    @BeforeEach
    public void setUp() {
        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // As BasePersonManager: the person of the request's session, or else a guest
        when(personManager.getPerson(any(HttpServletRequest.class)))
                .thenAnswer(
                        invocation -> {
                            final HttpServletRequest request = invocation.getArgument(0);
                            final HttpSession session = request.getSession(false);
                            final Object person =
                                    session == null
                                            ? null
                                            : session.getAttribute(
                                                    IPersonManager.PERSON_SESSION_KEY);
                            afterPersonRead.run();
                            return person == null ? guest : person;
                        });

        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(any(IPerson.class))).thenReturn(new Locale[0]);

        final IProfileMapper profileMapper = mock(IProfileMapper.class);
        when(profileMapper.getProfileFname(any(IPerson.class), any(HttpServletRequest.class)))
                .thenReturn("default");

        final IUserLayoutStore userLayoutStore = mock(IUserLayoutStore.class);
        when(userLayoutStore.getUserProfileByFname(any(IPerson.class), any(String.class)))
                .thenReturn(mock(IUserProfile.class));

        final UserLayoutManagerFactory userLayoutManagerFactory =
                mock(UserLayoutManagerFactory.class);
        when(userLayoutManagerFactory.getUserLayoutManager(
                        any(IPerson.class), any(IUserProfile.class)))
                .thenReturn(mock(IUserLayoutManager.class));

        manager.setPortalRequestUtils(portalRequestUtils);
        manager.setPersonManager(personManager);
        manager.setLocaleStore(localeStore);
        manager.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        manager.setProfileMapper(profileMapper);
        manager.setUserLayoutStore(userLayoutStore);
        manager.setUserLayoutManagerFactory(userLayoutManagerFactory);
    }

    @Test
    public void userInstanceIsForThePersonOfTheSession() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(IPersonManager.PERSON_SESSION_KEY, user);

        assertSame(user, manager.getUserInstance(request).getPerson());
    }

    /** As with sessions in Redis: the session comes back without its user instance. */
    @Test
    public void aGuestsLanguageLastsInAStoredSession() {
        final LocaleManagerFactory factory = new LocaleManagerFactory();
        manager.setLocaleManagerFactory(factory);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        SessionLocales.choose(
                request,
                manager.getUserInstance(request).getLocaleManager(),
                List.of(Locale.FRENCH));

        final MockHttpServletRequest next = new MockHttpServletRequest();
        Collections.list(request.getSession().getAttributeNames())
                .forEach(
                        name ->
                                next.getSession()
                                        .setAttribute(name, stored(request.getSession(), name)));

        assertEquals(
                Locale.FRENCH,
                manager.getUserInstance(next).getLocaleManager().getLocales().get(0));
    }

    private static Object stored(HttpSession session, String name) {
        return SerializationUtils.clone((Serializable) session.getAttribute(name));
    }

    /**
     * A logout on another request ends the session after this request has read its person. The new
     * session must not get the logged-out user's instance: every later request with the new session
     * would render that user's layout.
     */
    @Test
    public void logoutDuringTheRequestLeavesNoUserInstanceInTheNewSession() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final HttpSession loggedIn = request.getSession();
        loggedIn.setAttribute(IPersonManager.PERSON_SESSION_KEY, user);
        afterPersonRead =
                () -> {
                    afterPersonRead = () -> {};
                    loggedIn.invalidate();
                };

        final IUserInstance duringLogout = manager.getUserInstance(request);

        assertNotSame(loggedIn, request.getSession(false));
        assertSame(guest, duringLogout.getPerson());

        // A later request with the new session
        final MockHttpServletRequest next = new MockHttpServletRequest();
        next.setSession(request.getSession(false));
        assertSame(guest, manager.getUserInstance(next).getPerson());
    }
}
