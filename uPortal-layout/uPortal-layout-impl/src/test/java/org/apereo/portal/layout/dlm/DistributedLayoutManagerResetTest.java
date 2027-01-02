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
package org.apereo.portal.layout.dlm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.PortalException;
import org.apereo.portal.UserProfile;
import org.apereo.portal.layout.IUserLayoutHelper;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.xml.xpath.XPathOperations;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** A layout without its root folder is reset at the sign-in, and nothing else of the user is. */
public class DistributedLayoutManagerResetTest {

    private IUserIdentityStore userIdentityStore;
    private IUserLayoutHelper userLayoutHelper;
    private IUserProfile profile;
    private DistributedLayoutManager manager;

    /** The type of the first folder in the database. */
    private String storedType;

    @Before
    public void setUp() throws Exception {
        new PersonFactory().init();
        userIdentityStore = mock(IUserIdentityStore.class);
        userLayoutHelper = mock(IUserLayoutHelper.class);
        final AtomicReference<DistributedUserLayout> cached = new AtomicReference<>();
        final ILayoutCachingService cache = mock(ILayoutCachingService.class);
        when(cache.getCachedLayout(any(), any())).thenAnswer(i -> cached.get());
        doAnswer(
                        i -> {
                            cached.set(i.getArgument(2));
                            return null;
                        })
                .when(cache)
                .cacheLayout(any(), any(), any());
        doAnswer(
                        i -> {
                            cached.set(null);
                            return null;
                        })
                .when(cache)
                .removeCachedLayout(any(), any());
        final IUserLayoutStore store = mock(IUserLayoutStore.class);
        when(store.getUserLayout(any(), any()))
                .thenAnswer(
                        i -> {
                            // Like the real one, it reads the database only without a PLF
                            final IPerson owner = i.getArgument(0);
                            if (owner.getAttribute(Constants.PLF) == null) {
                                owner.setAttribute(Constants.PLF, layout(storedType));
                            }
                            return new DistributedUserLayout(
                                    (Document) owner.getAttribute(Constants.PLF));
                        });
        final IAuthorizationService authorizationService = mock(IAuthorizationService.class);
        when(authorizationService.newPrincipal(anyString(), any()))
                .thenReturn(mock(IAuthorizationPrincipal.class));
        final XPathOperations xpath = mock(XPathOperations.class);
        when(xpath.evaluate(anyString(), any(), any()))
                .thenAnswer(
                        i ->
                                XPathFactory.newInstance()
                                        .newXPath()
                                        .evaluate(
                                                i.<String>getArgument(0),
                                                i.<Object>getArgument(1),
                                                i.getArgument(2)));

        final IPerson person = new PersonImpl();
        person.setID(20);
        person.setUserName("student");
        profile = new UserProfile();
        profile.setLayoutId(1);
        manager = new DistributedLayoutManager(person, profile);
        manager.setUserIdentityStore(userIdentityStore);
        manager.setUserLayoutHelper(userLayoutHelper);
        manager.setLayoutCachingService(cache);
        manager.setDistributedLayoutStore(store);
        manager.setAuthorizationService(authorizationService);
        manager.setXpathOperations(xpath);
        storedType = "regular";
    }

    /** The account, the permissions and the groups went with the user's portal ID. */
    @Test
    public void theSignInResetsABrokenLayoutAndNothingElse() throws Exception {
        doAnswer(
                        i -> {
                            storedType = "root";
                            return null;
                        })
                .when(userLayoutHelper)
                .resetUserLayoutAllProfiles(any());

        manager.afterPropertiesSet();

        assertEquals("n-root", manager.getRootFolderId());
        assertEquals("the id of the broken layout", 0, profile.getLayoutId());
        final ArgumentCaptor<IPersonAttributes> person =
                ArgumentCaptor.forClass(IPersonAttributes.class);
        verify(userLayoutHelper).resetUserLayoutAllProfiles(person.capture());
        assertEquals("student", person.getValue().getName());
        assertEquals(
                Collections.singletonList("student"),
                person.getValue().getAttributeValues(IPerson.USERNAME));
        assertNoUserIsRemoved();
    }

    @Test
    public void theSignInFailsIfTheLayoutIsStillBroken() throws Exception {
        assertThrows(PortalException.class, () -> manager.afterPropertiesSet());

        verify(userLayoutHelper).resetUserLayoutAllProfiles(any());
        assertNoUserIsRemoved();
    }

    @Test
    public void theSignInLeavesALayoutWithARootFolder() throws Exception {
        storedType = "root";

        manager.afterPropertiesSet();

        verify(userLayoutHelper, never()).resetUserLayoutAllProfiles(any());
        assertEquals(1, profile.getLayoutId());
    }

    private void assertNoUserIsRemoved() throws Exception {
        verify(userIdentityStore, never()).removePortalUID(anyInt());
        verify(userIdentityStore, never()).removePortalUID(anyString());
    }

    private static Document layout(String typeOfFirstFolder) throws Exception {
        final Document document =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        document.appendChild(document.createElement("layout"));
        final Element folder = document.createElement("folder");
        folder.setAttribute("ID", "n-" + typeOfFirstFolder);
        folder.setAttribute("type", typeOfFirstFolder);
        document.getDocumentElement().appendChild(folder);
        return document;
    }
}
