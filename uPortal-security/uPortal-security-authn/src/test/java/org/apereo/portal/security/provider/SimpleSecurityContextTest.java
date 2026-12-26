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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.security.IPortalPasswordService;
import org.apereo.portal.security.PortalPasswordServiceImpl;
import org.apereo.portal.spring.locator.LocalAccountDaoLocator;
import org.apereo.portal.spring.locator.PortalPasswordServiceLocator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

/**
 * A local account whose password has accented letters, a non-Latin script and a character outside
 * the Basic Multilingual Plane signs in (MOD-D49). The password is hashed as UTF-8 and has to reach
 * the check as the same text, whatever the JVM's default charset.
 */
public class SimpleSecurityContextTest {
    private static final String PASSWORD = "Zoë Ñandú 李小龍 😀";

    /** "admin", as uPortal 5 stored it. */
    private static final String OLD_HASH = "(MD5)PfgN2CNzDOPAociIqa31KrWXuxHTgLMp";

    private final IPortalPasswordService passwordService = spy(new PortalPasswordServiceImpl());
    private final ILocalAccountDao dao = mock(ILocalAccountDao.class);
    private LocalAccountDaoLocator accounts;
    private PortalPasswordServiceLocator passwords;

    @Before
    public void setUp() throws Exception {
        account("zoe", new PortalPasswordServiceImpl().encryptPassword(PASSWORD));
        accounts = new LocalAccountDaoLocator(dao);
        accounts.afterPropertiesSet();
        passwords = new PortalPasswordServiceLocator(passwordService);
        passwords.afterPropertiesSet();
    }

    @After
    public void tearDown() throws Exception {
        accounts.destroy();
        passwords.destroy();
    }

    private ILocalAccountPerson account(String name, String hash) {
        final ILocalAccountPerson account = mock(ILocalAccountPerson.class);
        when(account.getName()).thenReturn(name);
        when(account.getPassword()).thenReturn(hash);
        when(dao.getPerson(name)).thenReturn(account);
        return account;
    }

    private static boolean signIn(String password) throws Exception {
        return signIn("zoe", password);
    }

    private static boolean signIn(String name, String password) throws Exception {
        final SimpleSecurityContext context = new SimpleSecurityContext();
        context.getPrincipalInstance().setUID(name);
        context.getOpaqueCredentialsInstance().setCredentials(password);
        context.authenticate();
        return context.isAuthenticated();
    }

    @Test
    public void aUserWithANonAsciiPasswordSignsIn() throws Exception {
        assertTrue(signIn(PASSWORD));
    }

    @Test
    public void anotherPasswordDoesNotSignIn() throws Exception {
        assertFalse(signIn("Zoe Nandu"));
    }

    /**
     * MariaDB, MySQL and SQL Server find the account "zoe" for "Zoe". Its rights go by its name.
     */
    @Test
    public void theSessionHasTheNameOfTheAccount() throws Exception {
        final ILocalAccountPerson zoe = dao.getPerson("zoe");
        when(dao.getPerson("Zoe")).thenReturn(zoe);
        final SimpleSecurityContext context = new SimpleSecurityContext();
        context.getPrincipalInstance().setUID("Zoe");
        context.getOpaqueCredentialsInstance().setCredentials(PASSWORD);

        context.authenticate();

        assertEquals("zoe", context.getPrincipal().getUID());
    }

    @Test
    public void aSignInReplacesAnOldHash() throws Exception {
        final ILocalAccountPerson admin = account("admin", OLD_HASH);
        when(dao.upgradePasswordHash(any(), anyString())).thenReturn(true);

        assertTrue(signIn("admin", "admin"));

        final ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(dao).upgradePasswordHash(same(admin), hash.capture());
        assertTrue(passwordService.validatePassword("admin", hash.getValue()));
        assertFalse(passwordService.isUpgradeNeeded(hash.getValue()));
    }

    @Test
    public void aFailedSignInKeepsAnOldHash() throws Exception {
        account("admin", OLD_HASH);

        assertFalse(signIn("admin", "wrong"));

        verify(dao, never()).upgradePasswordHash(any(), anyString());
    }

    @Test
    public void aNewHashStays() throws Exception {
        assertTrue(signIn(PASSWORD));

        verify(dao, never()).upgradePasswordHash(any(), anyString());
    }

    @Test
    public void aSignInSucceedsWhenTheNewHashCannotBeStored() throws Exception {
        account("admin", OLD_HASH);
        when(dao.upgradePasswordHash(any(), anyString()))
                .thenThrow(new IllegalStateException("read-only database"));

        assertTrue(signIn("admin", "admin"));
    }

    /** The password service takes the same time for each wrong password, if it is asked. */
    @Test
    public void everySignInAsksThePasswordServiceOnce() throws Exception {
        account("admin", OLD_HASH);
        account("disabled", null);

        assertFalse(signIn("admin", "wrong"));
        verify(passwordService, times(1)).validatePassword("wrong", OLD_HASH);
        assertFalse(signIn("disabled", "wrong"));
        verify(passwordService, times(1)).validatePassword("wrong", null);
        assertFalse(signIn("nobody", "wrong"));
        verify(passwordService, times(2)).validatePassword("wrong", null);
        verify(passwordService, never()).encryptPassword(anyString());
    }

    @Test
    public void anEmptyPasswordIsRefusedWithoutAHashForEveryName() throws Exception {
        account("empty", new PortalPasswordServiceImpl().encryptPassword(""));
        account("admin", OLD_HASH);

        for (String name : new String[] {"empty", "admin", "zoe", "nobody"}) {
            assertFalse(name, signIn(name, ""));
        }

        verify(passwordService, never()).encryptPassword(anyString());
    }
}
