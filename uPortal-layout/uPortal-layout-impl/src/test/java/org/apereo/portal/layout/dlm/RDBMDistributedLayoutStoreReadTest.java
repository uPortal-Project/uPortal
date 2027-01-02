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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.provider.PersonImpl;
import org.apereo.portal.spring.locator.AuthorizationServiceLocator;
import org.apereo.portal.utils.IFragmentDefinitionUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Reading a layout tidies the user's own part of it, here an empty folder of a gone fragment. */
public class RDBMDistributedLayoutStoreReadTest {

    private final RDBMDistributedLayoutStore store = new RDBMDistributedLayoutStore();
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final IUserProfile profile = mock(IUserProfile.class);
    private final IPerson person = new PersonImpl();

    private final AuthorizationServiceLocator authorization =
            new AuthorizationServiceLocator(mock(IAuthorizationService.class));

    @After
    public void tearDown() throws Exception {
        authorization.destroy();
    }

    @Before
    public void setUp() throws Exception {
        authorization.afterPropertiesSet();
        store.setFragmentDefinitionUtils(mock(IFragmentDefinitionUtils.class));
        store.setStylesheetDescriptorDao(mock(IStylesheetDescriptorDao.class));
        store.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        store.setPlatformTransactionManager(transactions);
        store.setDataSource(mock(javax.sql.DataSource.class));
        final LocaleManager locales = mock(LocaleManager.class);
        when(locales.getLocales()).thenReturn(Collections.singletonList(Locale.US));
        when(profile.getLocaleManager()).thenReturn(locales);

        final Document plf =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        final Element layout = plf.createElement("layout");
        plf.appendChild(layout);
        final Element root = plf.createElement("folder");
        root.setAttribute(Constants.ATT_ID, "s1");
        layout.appendChild(root);
        final Element gone = plf.createElement("folder");
        gone.setAttribute(Constants.ATT_ID, "u5l1s3");
        gone.setAttributeNS(Constants.NS_URI, Constants.ATT_PLF_ID, "s7");
        root.appendChild(gone);
        person.setAttribute(IPerson.USERNAME, "student");
        person.setAttribute(Constants.PLF, plf);
    }

    @Test
    public void aSignInSavesTheTidiedLayout() {
        when(transactions.getTransaction(any())).thenThrow(new IllegalStateException("a save"));
        try {
            store.getUserLayout(person, profile);
        } catch (IllegalStateException e) {
            // The test needs no database
        }
        verify(transactions).getTransaction(any());
    }

    /** Each request reads the layout. It could save an old one over a change of another request. */
    @Test
    public void aStoredSessionReadsTheLayoutWithoutSavingIt() {
        person.setAttribute(Constants.PLF_READ_ONLY, true);
        store.getUserLayout(person, profile);
        verifyNoInteractions(transactions);
    }
}
