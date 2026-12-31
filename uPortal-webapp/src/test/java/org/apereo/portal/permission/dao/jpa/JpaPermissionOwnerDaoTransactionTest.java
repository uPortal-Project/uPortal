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
package org.apereo.portal.permission.dao.jpa;

import static org.junit.jupiter.api.Assertions.*;

import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Each permission check asks for an activity by the names of its owner and its own. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class JpaPermissionOwnerDaoTransactionTest extends BasePortalJpaDaoTest {

    private static final String OWNER = "UP_CHECKED";

    @Autowired private IPermissionOwnerDao permissionOwnerDao;
    private Statistics statistics;

    @BeforeEach
    public void createAnActivity() throws Exception {
        executeInTransaction(
                () -> {
                    final IPermissionOwner owner =
                            permissionOwnerDao.getOrCreatePermissionOwner("Checked", OWNER);
                    permissionOwnerDao.getOrCreatePermissionActivity(
                            owner, "View", "VIEW_CHECKED", "checkedTargets");
                    return permissionOwnerDao.saveOwner(owner);
                });
        final SessionFactory sessionFactory =
                getEntityManager().getEntityManagerFactory().unwrap(SessionFactory.class);
        sessionFactory.getCache().evictAll();
        statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
    }

    @AfterEach
    public void deleteTheOwner() {
        statistics.setStatisticsEnabled(false);
        // The clean-up of all tests deletes the activities first, and the cached owner needs them
        executeInTransaction(
                () -> {
                    getEntityManager().remove(permissionOwnerDao.getPermissionOwner(OWNER));
                    return null;
                });
    }

    /** A commit takes longer the more the request has loaded, such as all portlets */
    @Test
    public void aCheckOpensNoTransaction() throws Exception {
        execute(
                () -> {
                    for (int check = 0; check < 100; check++) {
                        assertActivity(find("VIEW_CHECKED"));
                    }
                    return null;
                });

        assertEquals(0, statistics.getTransactionCount());
        assertEquals(1, statistics.getSessionOpenCount(), "sessions");
    }

    /** The caller reads the activity after its session is closed. */
    @Test
    public void aCheckOutsideOfARequestGetsAWholeActivity() {
        assertActivity(find("VIEW_CHECKED")); // From the database
        assertActivity(find("VIEW_CHECKED")); // From the second-level cache
        assertNull(find("NOT_THERE"));
        assertNull(permissionOwnerDao.getPermissionActivity("NO_OWNER", "VIEW_CHECKED"));

        assertEquals(0, statistics.getTransactionCount());
        assertEquals(statistics.getSessionOpenCount(), statistics.getSessionCloseCount());
    }

    @Test
    public void aCheckInATransactionSeesWhatItStored() throws Exception {
        executeInTransaction(
                () -> {
                    final IPermissionOwner owner = permissionOwnerDao.getPermissionOwner(OWNER);
                    permissionOwnerDao.getOrCreatePermissionActivity(
                            owner, "Edit", "EDIT_CHECKED", "checkedTargets");
                    final IPermissionActivity found = find("EDIT_CHECKED");
                    assertEquals("Edit", found.getName());
                    return null;
                });

        assertEquals(1, statistics.getTransactionCount());
        assertTrue(find("EDIT_CHECKED").getId() > 0);
    }

    private IPermissionActivity find(String fname) {
        return permissionOwnerDao.getPermissionActivity(OWNER, fname);
    }

    private static void assertActivity(IPermissionActivity activity) {
        assertEquals("View", activity.getName());
        assertEquals("VIEW_CHECKED", activity.getFname());
        assertEquals("checkedTargets", activity.getTargetProviderKey());
        assertNull(activity.getDescription());
    }
}
