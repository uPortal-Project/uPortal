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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.UserProfile;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.security.IPerson;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.w3c.dom.Document;

public class FragmentActivatorTest {

    /** The changes of a subscriber name the nodes of a fragment by the id of the owner's layout. */
    @Test
    public void aFragmentHasTheLayoutIdThatTheReadGaveTheProfile() throws Exception {
        final Document layout =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        layout.appendChild(layout.createElement("layout"));
        final UserProfile profile = new UserProfile(10, "default", "default", "", 0, 1, 2);
        final IPerson owner = mock(IPerson.class);
        final IUserLayoutStore store = mock(IUserLayoutStore.class);
        when(store.getUserProfileByFname(owner, "default")).thenReturn(profile);
        when(store.getFragmentLayout(owner, profile))
                .thenAnswer(
                        invocation -> {
                            profile.setLayoutId(1);
                            return layout;
                        });
        final FragmentActivator activator = new FragmentActivator();
        activator.setUserLayoutStore(store);
        activator.setLocaleManagerFactory(mock(LocaleManagerFactory.class));
        final UserView view = new UserView(28);

        ReflectionTestUtils.invokeMethod(
                activator,
                "loadLayout",
                view,
                mock(FragmentDefinition.class),
                owner,
                Locale.ENGLISH);

        assertEquals(1, view.getLayoutId());
        assertEquals("u28l1", view.getLayout().getDocumentElement().getAttribute("ID"));
    }
}
