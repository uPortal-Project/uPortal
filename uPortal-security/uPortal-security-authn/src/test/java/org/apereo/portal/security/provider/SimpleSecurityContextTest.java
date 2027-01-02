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
package org.apereo.portal.security.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.security.IPortalPasswordService;
import org.apereo.portal.spring.locator.LocalAccountDaoLocator;
import org.apereo.portal.spring.locator.PortalPasswordServiceLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** MariaDB, MySQL and SQL Server find the account "zoe" for "Zoe". */
public class SimpleSecurityContextTest {

    private final SimpleSecurityContext context = new SimpleSecurityContext();
    private LocalAccountDaoLocator accounts;
    private PortalPasswordServiceLocator passwords;

    @Before
    public void setUp() throws Exception {
        final ILocalAccountPerson zoe = mock(ILocalAccountPerson.class);
        when(zoe.getName()).thenReturn("zoe");
        when(zoe.getPassword()).thenReturn("hash");
        final ILocalAccountDao dao = mock(ILocalAccountDao.class);
        when(dao.getPerson("Zoe")).thenReturn(zoe);
        final IPortalPasswordService service = mock(IPortalPasswordService.class);
        when(service.validatePassword("right", "hash")).thenReturn(true);
        accounts = new LocalAccountDaoLocator(dao);
        accounts.afterPropertiesSet();
        passwords = new PortalPasswordServiceLocator(service);
        passwords.afterPropertiesSet();
    }

    @After
    public void tearDown() throws Exception {
        accounts.destroy();
        passwords.destroy();
    }

    private void signIn(String password) throws Exception {
        context.getPrincipalInstance().setUID("Zoe");
        context.getOpaqueCredentialsInstance().setCredentials(password);
        context.authenticate();
    }

    /** Groups and permissions go by the name. */
    @Test
    public void theSessionHasTheNameOfTheAccount() throws Exception {
        signIn("right");

        assertTrue(context.isAuthenticated());
        assertEquals("zoe", context.getPrincipal().getUID());
    }

    @Test
    public void anotherPasswordDoesNotSignIn() throws Exception {
        signIn("wrong");

        assertFalse(context.isAuthenticated());
    }
}
