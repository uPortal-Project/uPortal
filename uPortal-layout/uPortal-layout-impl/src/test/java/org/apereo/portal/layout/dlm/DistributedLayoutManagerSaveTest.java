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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.PortalException;
import org.apereo.portal.layout.IUserLayoutStore;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.security.provider.PersonImpl;
import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Document;

/**
 * A save that fails. The store here reads the user's own layout (the PLF) from the person if it is
 * there, as RDBMDistributedLayoutStore does.
 */
public class DistributedLayoutManagerSaveTest {

    private final AtomicReference<DistributedUserLayout> cache = new AtomicReference<>();
    private final IPerson person = new PersonImpl();
    private DistributedLayoutManager manager;

    /** The user's own layout in the database. */
    private Document saved;

    private boolean databaseFails;

    @Before
    public void setUp() throws Exception {
        new PersonFactory().init();
        person.setAttribute(IPerson.USERNAME, "student");
        saved = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        saved.appendChild(saved.createElement("layout"));

        final IUserLayoutStore store = mock(IUserLayoutStore.class);
        when(store.getUserLayout(any(), any())).thenAnswer(call -> load());
        doAnswer(
                        call -> {
                            if (databaseFails) {
                                throw new IllegalStateException("no connection");
                            }
                            saved = copy(plf());
                            return null;
                        })
                .when(store)
                .setUserLayout(any(), any(), any(), anyBoolean());

        final ILayoutCachingService cachingService = mock(ILayoutCachingService.class);
        when(cachingService.getCachedLayout(any(), any())).thenAnswer(call -> cache.get());
        doAnswer(
                        call -> {
                            cache.set(call.getArgument(2));
                            return null;
                        })
                .when(cachingService)
                .cacheLayout(any(), any(), any());
        doAnswer(
                        call -> {
                            cache.set(null);
                            return null;
                        })
                .when(cachingService)
                .removeCachedLayout(any(), any());

        manager = new DistributedLayoutManager(person, mock(IUserProfile.class));
        manager.setLayoutCachingService(cachingService);
        manager.setDistributedLayoutStore(store);
        manager.setAuthorizationService(mock(IAuthorizationService.class));
    }

    @Test
    public void aChangeThatWasNotSavedIsGone() {
        addTab();
        databaseFails = true;
        assertThrows(PortalException.class, manager::saveUserLayout);
        databaseFails = false;

        assertEquals("on the next page", 0, tabs(manager.getUserLayoutDOM()));
        addTab();
        manager.saveUserLayout();
        assertEquals("after the next change", 1, tabs(saved));
    }

    /** The user's other browser loads a page before this one does. */
    @Test
    public void theNextChangeAfterAFailureCanBeSaved() {
        addTab();
        databaseFails = true;
        assertThrows(PortalException.class, manager::saveUserLayout);
        databaseFails = false;
        cache.set(new DistributedUserLayout(copy(saved), null, null));

        addTab();
        manager.saveUserLayout();
        assertEquals(1, tabs(saved));
    }

    /** In both of the layouts that a change edits: the one that the user sees, and the PLF. */
    private void addTab() {
        final Document layout = manager.getUserLayoutDOM();
        layout.getDocumentElement().appendChild(layout.createElement("folder"));
        plf().getDocumentElement().appendChild(plf().createElement("folder"));
    }

    private Document plf() {
        return (Document) person.getAttribute(Constants.PLF);
    }

    private DistributedUserLayout load() {
        if (plf() == null) {
            person.setAttribute(Constants.PLF, copy(saved));
        }
        return new DistributedUserLayout(copy(plf()), null, null);
    }

    private static Document copy(Document document) {
        return (Document) document.cloneNode(true);
    }

    private static int tabs(Document layout) {
        return layout.getElementsByTagName("folder").getLength();
    }
}
