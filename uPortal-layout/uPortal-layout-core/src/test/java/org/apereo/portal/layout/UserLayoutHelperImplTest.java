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
package org.apereo.portal.layout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Hashtable;
import java.util.List;
import org.apereo.portal.IUserIdentityStore;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A reset purges the user's cached layout, so the user's other sessions reload it from the database
 * instead of saving their old copy back (MOD-I363). The purge waits for the commit.
 */
public class UserLayoutHelperImplTest {
    private UserLayoutHelperImpl helper;
    private IUserLayoutStore userLayoutStore;
    private UsernameTaggedCacheEntryPurger purger;
    private IPersonAttributes student;

    @BeforeEach
    public void setUp() {
        final IUserIdentityStore userIdentityStore = mock(IUserIdentityStore.class);
        when(userIdentityStore.getPortalUID(any(IPerson.class), anyBoolean())).thenReturn(20);
        userLayoutStore = mock(IUserLayoutStore.class);
        when(userLayoutStore.getUserProfileByFname(any(IPerson.class), anyString()))
                .thenReturn(mock(IUserProfile.class));
        purger = mock(UsernameTaggedCacheEntryPurger.class);

        when(userLayoutStore.getUserProfileList(any(IPerson.class))).thenReturn(new Hashtable<>());

        helper = new UserLayoutHelperImpl();
        helper.setJdbcOperations(mock(JdbcTemplate.class));
        helper.setUserIdentityStore(userIdentityStore);
        helper.setUserLayoutStore(userLayoutStore);
        helper.setStylesheetDescriptorDao(mock(IStylesheetDescriptorDao.class));
        helper.setStylesheetUserPreferencesDao(mock(IStylesheetUserPreferencesDao.class));
        helper.setUsernameTaggedCacheEntryPurger(purger);

        student = mock(IPersonAttributes.class);
        when(student.getName()).thenReturn("student");
        when(student.getAttributes())
                .thenReturn(Collections.singletonMap("username", List.<Object>of("student")));
    }

    @AfterEach
    public void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    public void testResetPurgesTheCachedLayoutAfterTheCommit() {
        TransactionSynchronizationManager.initSynchronization();

        helper.resetUserLayout(student);

        verify(purger, never()).purgeTaggedCacheEntries(anyString());
        for (TransactionSynchronization synchronization :
                TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
        }
        verify(purger).purgeTaggedCacheEntries("student");
    }

    @Test
    public void testResetWithoutATransactionPurgesAtOnce() {
        helper.resetUserLayout(student);

        verify(purger).purgeTaggedCacheEntries("student");
    }

    /**
     * A layout save locks the user's profile rows in one statement (MOD-I399). A reset changes them
     * in one too, so the two take the rows in the same order and can't deadlock. It leaves the
     * other columns alone.
     */
    @Test
    public void testResetOfAllProfilesIsOneStatement() {
        final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        helper.setJdbcOperations(jdbcTemplate);

        helper.resetUserLayoutAllProfiles(student);

        verify(jdbcTemplate).update("UPDATE UP_USER_PROFILE SET LAYOUT_ID=0 WHERE USER_ID=?", 20);
        verify(userLayoutStore, never())
                .updateUserProfile(any(IPerson.class), any(IUserProfile.class));
    }
}
