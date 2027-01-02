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

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.servlet.http.HttpServletRequest;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.commons.lang3.SerializationUtils;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.layout.UserLayoutManagerFactory;
import org.apereo.portal.layout.dlm.Constants;
import org.apereo.portal.layout.dlm.DistributedLayoutManager;
import org.apereo.portal.layout.dlm.DistributedUserLayout;
import org.apereo.portal.layout.dlm.ILayoutCachingService;
import org.apereo.portal.layout.profile.IProfileMapper;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.url.IPortalRequestUtils;
import org.apereo.portal.xml.xpath.XPathPoolImpl;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Layout changes in a session that is stored outside of Tomcat, such as in Redis. Each request gets
 * its own copy of the session, without the user instance. The store here reads the user's own
 * layout (the PLF) from the person if it is there, as RDBMDistributedLayoutStore does.
 */
public class StoredSessionLayoutTest {

    private final UserInstanceManagerImpl manager = new UserInstanceManagerImpl();
    private final IUserLayoutStore store = mock(IUserLayoutStore.class);

    /** The user's own layout in the database. */
    private Document saved;

    @Before
    public void setUp() throws Exception {
        new PersonFactory().init();
        saved = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        final Element root = saved.createElement("layout");
        saved.appendChild(root);
        final Element rootFolder = saved.createElement("folder");
        rootFolder.setAttribute("type", "root");
        rootFolder.setAttribute(Constants.ATT_ID, "s1");
        root.appendChild(rootFolder);

        when(store.getUserLayout(any(), any())).thenAnswer(call -> load(call.getArgument(0)));
        doAnswer(
                        call -> {
                            final IPerson person = call.getArgument(0);
                            saved = copy((Document) person.getAttribute(Constants.PLF));
                            return null;
                        })
                .when(store)
                .setUserLayout(any(), any(), any(), anyBoolean());
        final IUserProfile profile = mock(IUserProfile.class, withSettings().serializable());
        when(store.getUserProfileByFname(any(), any())).thenReturn(profile);

        final IPortalRequestUtils portalRequestUtils = mock(IPortalRequestUtils.class);
        when(portalRequestUtils.getOriginalPortalRequest(any(HttpServletRequest.class)))
                .thenAnswer(call -> call.getArgument(0));
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any()))
                .thenAnswer(
                        call ->
                                call.<HttpServletRequest>getArgument(0)
                                        .getSession()
                                        .getAttribute(IPersonManager.PERSON_SESSION_KEY));
        final ILocaleStore localeStore = mock(ILocaleStore.class);
        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);

        final ILayoutCachingService cache = new OneLayoutCache();
        final BeanFactory beans = mock(BeanFactory.class);
        when(beans.getBean(anyString(), any(Object[].class)))
                .thenAnswer(
                        call -> {
                            final DistributedLayoutManager layoutManager =
                                    new DistributedLayoutManager(
                                            call.getArgument(1), call.getArgument(2));
                            layoutManager.setLayoutCachingService(cache);
                            layoutManager.setDistributedLayoutStore(store);
                            layoutManager.setXpathOperations(new XPathPoolImpl());
                            layoutManager.setAuthorizationService(
                                    mock(IAuthorizationService.class));
                            layoutManager.afterPropertiesSet();
                            return layoutManager;
                        });
        final UserLayoutManagerFactory layoutManagers = new UserLayoutManagerFactory();
        layoutManagers.setBeanFactory(beans);

        manager.setPortalRequestUtils(portalRequestUtils);
        manager.setPersonManager(personManager);
        manager.setLocaleStore(localeStore);
        manager.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        manager.setProfileMapper(mock(IProfileMapper.class));
        manager.setUserLayoutStore(store);
        manager.setUserLayoutManagerFactory(layoutManagers);
    }

    /** The session keeps the person as it was after the sign-in, with the layout of that time. */
    @Test
    public void aChangeKeepsTheEarlierChangesOfTheSession() {
        final MockHttpSession session = signIn();
        for (String tab : Arrays.asList("First", "Second")) {
            final HttpServletRequest request = nextRequest(session);
            addTab(request, tab);
            layoutManager(request).saveUserLayout();
        }
        assertEquals(Arrays.asList("First", "Second"), tabs(saved));
    }

    /** Every request makes a layout manager, and each new one empties the cache. */
    @Test
    public void aChangeKeepsItsLayoutWhileAPageLoads() {
        final MockHttpSession session = signIn();
        final HttpServletRequest change = nextRequest(session);
        addTab(change, "New");
        final HttpServletRequest page = nextRequest(session);
        assertEquals(Collections.emptyList(), tabs(layoutManager(page).getUserLayoutDOM()));

        assertEquals(
                Collections.singletonList("New"), tabs(layoutManager(change).getUserLayoutDOM()));
        layoutManager(change).saveUserLayout();
        assertEquals(Collections.singletonList("New"), tabs(saved));
    }

    /** With sessions in Tomcat, a change in one browser shows in the user's other one. */
    @Test
    public void sessionsInTomcatShareTheLayout() {
        final MockHttpServletRequest browser = new MockHttpServletRequest();
        browser.setSession(signIn());
        final MockHttpServletRequest otherBrowser = new MockHttpServletRequest();
        otherBrowser.setSession(signIn());

        addTab(otherBrowser, "New");

        assertEquals(
                Collections.singletonList("New"), tabs(layoutManager(browser).getUserLayoutDOM()));
    }

    private MockHttpSession signIn() {
        final IPerson person = new PersonImpl();
        person.setAttribute(IPerson.USERNAME, "student");
        person.setID(5);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(IPersonManager.PERSON_SESSION_KEY, person);
        manager.getUserInstance(request);
        return (MockHttpSession) request.getSession();
    }

    /** A request with its own copy of the session, as the store gives it. */
    private static HttpServletRequest nextRequest(MockHttpSession session) {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        for (String name : Collections.list(session.getAttributeNames())) {
            request.getSession()
                    .setAttribute(
                            name,
                            SerializationUtils.clone((Serializable) session.getAttribute(name)));
        }
        return request;
    }

    private IUserLayoutManager layoutManager(HttpServletRequest request) {
        return manager.getUserInstance(request).getPreferencesManager().getUserLayoutManager();
    }

    /** In both of the layouts that a change edits: the one that the user sees, and the PLF. */
    private void addTab(HttpServletRequest request, String name) {
        final IPerson person = manager.getUserInstance(request).getPerson();
        for (Document layout :
                Arrays.asList(
                        layoutManager(request).getUserLayoutDOM(),
                        (Document) person.getAttribute(Constants.PLF))) {
            final Element tab = layout.createElement("folder");
            tab.setAttribute("name", name);
            layout.getDocumentElement().getFirstChild().appendChild(tab);
        }
    }

    private DistributedUserLayout load(IPerson person) {
        if (person.getAttribute(Constants.PLF) == null) {
            person.setAttribute(Constants.PLF, copy(saved));
        }
        return new DistributedUserLayout(
                copy((Document) person.getAttribute(Constants.PLF)), null, null);
    }

    private static Document copy(Document document) {
        final Document copy = (Document) document.cloneNode(true);
        ((Element) copy.getDocumentElement().getFirstChild())
                .setIdAttribute(Constants.ATT_ID, true);
        return copy;
    }

    private static List<String> tabs(Document layout) {
        final NodeList folders = layout.getElementsByTagName("folder");
        final List<String> names = new ArrayList<>();
        for (int i = 1; i < folders.getLength(); i++) {
            names.add(((Element) folders.item(i)).getAttribute("name"));
        }
        return names;
    }

    /** All of the user's sessions share the cached layout. */
    private static class OneLayoutCache implements ILayoutCachingService {
        private DistributedUserLayout layout;

        @Override
        public void cacheLayout(IPerson owner, IUserProfile profile, DistributedUserLayout value) {
            layout = value;
        }

        @Override
        public DistributedUserLayout getCachedLayout(IPerson owner, IUserProfile profile) {
            return layout;
        }

        @Override
        public void removeCachedLayout(IPerson owner, IUserProfile profile) {
            layout = null;
        }
    }
}
