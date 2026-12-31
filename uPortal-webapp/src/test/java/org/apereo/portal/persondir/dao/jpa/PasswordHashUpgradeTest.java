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
package org.apereo.portal.persondir.dao.jpa;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Date;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** A sign-in stores a new hash of the password while others may change the account. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PasswordHashUpgradeTest extends BasePortalJpaDaoTest {

    private static final String USER = "upgrade-user";
    private static final Date CHANGED = new Date(1_500_000_000_000L);

    @Autowired private ILocalAccountDao localAccountDao;

    @BeforeEach
    public void createAccount() {
        executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.createPerson(USER);
                    account.setPassword("old hash");
                    account.setLastPasswordChange(CHANGED);
                    account.setAttribute("affiliation", "staff");
                    return localAccountDao.updateAccount(account);
                });
        load();
    }

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());
    }

    /** By name, as a sign-in does, in a session of its own. */
    private ILocalAccountPerson load() {
        return execute(() -> localAccountDao.getPerson(USER));
    }

    @Test
    public void theNewHashIsStoredAndNothingElseChanges() {
        final ILocalAccountPerson account = load();
        assertTrue(execute(() -> localAccountDao.upgradePasswordHash(account, "new hash")));

        for (int i = 0; i < 2; i++) { // from the database, then from the cache
            final ILocalAccountPerson after = load();
            assertEquals("new hash", after.getPassword());
            assertEquals(CHANGED, after.getLastPasswordChange());
            assertEquals("staff", after.getAttributeValue("affiliation"));
        }
        assertFalse(
                execute(() -> localAccountDao.upgradePasswordHash(account, "another new hash")),
                "a second sign-in at the same time");
        assertEquals("new hash", load().getPassword());
    }

    @Test
    public void aPasswordChangedMeanwhileStays() {
        final ILocalAccountPerson signingIn = load();
        executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.getPerson(USER);
                    account.setPassword("hash of the changed password");
                    return localAccountDao.updateAccount(account);
                });

        assertFalse(execute(() -> localAccountDao.upgradePasswordHash(signingIn, "new hash")));
        assertEquals("hash of the changed password", load().getPassword());
    }

    @Test
    public void anAccountDeletedOrDisabledMeanwhileStaysSo() {
        final ILocalAccountPerson signingIn = load();
        executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.getPerson(USER);
                    account.setPassword(null);
                    return localAccountDao.updateAccount(account);
                });
        assertFalse(execute(() -> localAccountDao.upgradePasswordHash(signingIn, "new hash")));
        assertEquals(null, load().getPassword());

        executeInTransaction(
                () -> {
                    localAccountDao.deleteAccount(localAccountDao.getPerson(USER));
                    return null;
                });
        assertFalse(execute(() -> localAccountDao.upgradePasswordHash(signingIn, "new hash")));
        assertEquals(null, load());
    }

    /** A form that an administrator opened before the sign-in can still be saved. */
    @Test
    public void aChangeOfTheAccountDuringTheUpgradeIsSaved() {
        executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.getPerson(USER);
                    account.setAttribute("affiliation", "faculty");
                    assertTrue(localAccountDao.upgradePasswordHash(account, "new hash"));
                    return localAccountDao.updateAccount(account);
                });
        final ILocalAccountPerson after = load();
        assertEquals("faculty", after.getAttributeValue("affiliation"));
        assertEquals("new hash", after.getPassword());
    }
}
