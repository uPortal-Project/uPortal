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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.persondir.LocalAccountQuery;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.golden.JvmTimeZone;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

/** */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class JpaLocalAccountDaoImplTest extends BasePortalJpaDaoTest {
    @Autowired private ILocalAccountDao localAccountDao;
    @Autowired private JdbcOperations jdbcOperations;

    /**
     * A password change at 01:30 EDT, in the hour that repeats when New York leaves daylight time,
     * is stored as UTC clock time and reads back as the same instant (MOD-I141). 5.17 stored the
     * JVM's local clock time.
     */
    @Test
    public void aPasswordChangeIsStoredInUtc() throws Exception {
        final Instant changed = Instant.parse("2026-11-01T05:30:00Z");
        try (JvmTimeZone zone = JvmTimeZone.set("America/New_York")) {
            this.execute(
                    () -> {
                        final ILocalAccountPerson person = localAccountDao.createPerson("zoned");
                        person.setLastPasswordChange(Date.from(changed));
                        return localAccountDao.updateAccount(person);
                    });
            getEntityManager().getEntityManagerFactory().getCache().evictAll();
            final String stored =
                    jdbcOperations.queryForObject(
                            "SELECT LST_PSWD_CGH_DT FROM UP_PERSON_DIR WHERE USER_NAME = 'zoned'",
                            (rs, row) -> rs.getString(1));
            assertEquals("2026-11-01 05:30:00", stored.substring(0, 19));
            final Date read =
                    this.execute(() -> localAccountDao.getPerson("zoned").getLastPasswordChange());
            assertEquals(changed, read.toInstant());
        }
    }

    @Test
    public void findsAUsernameInUpperAndLowerCase() throws Exception {
        this.execute(() -> localAccountDao.createPerson("Zo\u00eb.Lee"));

        for (String name : new String[] {"Zo\u00eb.Lee", "zo\u00eb.lee", "ZO\u00cb.LEE"}) {
            assertTrue(name, this.execute(() -> localAccountDao.existsIgnoringCase(name)));
        }
        // Not "zoe.lee", which is the same name to MariaDB and MySQL, in their unique keys too
        assertFalse(this.execute(() -> localAccountDao.existsIgnoringCase("zo.lee")));
    }

    /** Reading the values in the same query would add the attribute once for each value. */
    @Test
    public void anAttributeWithSeveralValuesCanBeRemoved() {
        this.execute(
                () -> {
                    final ILocalAccountPerson person = localAccountDao.createPerson("several");
                    person.setAttribute("phone", "1", "2", "3");
                    person.setAttribute("givenName", "Several");
                    return localAccountDao.updateAccount(person);
                });

        this.executeInTransaction(
                () -> {
                    final ILocalAccountPerson person = localAccountDao.getPerson("several");
                    assertEquals(Arrays.asList("1", "2", "3"), person.getAttributeValues("phone"));
                    person.removeAttribute("phone");
                    return localAccountDao.updateAccount(person);
                });

        assertEquals(
                Collections.singletonMap("givenName", Arrays.asList("Several")),
                this.execute(() -> localAccountDao.getPerson("several").getAttributes()));
    }

    @Test
    public void testAccountSearch() throws Exception {
        // Create users
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        final ILocalAccountPerson user1 = localAccountDao.createPerson("user1");
                        user1.setAttribute("attr1", "value1", "ValUe2", "blue");
                        user1.setAttribute("attr2", "foobar");
                        localAccountDao.updateAccount(user1);

                        final ILocalAccountPerson user2 = localAccountDao.createPerson("user2");
                        user2.setAttribute("attr1", "blue");
                        user2.setAttribute("attr2", "barrun");
                        localAccountDao.updateAccount(user2);

                        return null;
                    }
                });

        // Direct Access
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {

                        final ILocalAccountPerson user1 = localAccountDao.getPerson("user1");
                        assertNotNull(user1);
                        assertEquals("user1", user1.getName());

                        final Map<String, List<Object>> attributes = user1.getAttributes();
                        assertNotNull(attributes);
                        assertEquals(2, attributes.size());

                        return null;
                    }
                });

        // Query 0
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        final LocalAccountQuery query = new LocalAccountQuery();

                        query.setAttribute("attr1", Arrays.asList("black"));

                        final List<ILocalAccountPerson> people = localAccountDao.getPeople(query);
                        assertNotNull(people);
                        assertEquals(0, people.size());

                        return null;
                    }
                });

        // Query 1
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        final LocalAccountQuery query = new LocalAccountQuery();

                        query.setAttribute("attr1", Arrays.asList("value"));
                        query.setAttribute("attr2", Arrays.asList("bar"));

                        final List<ILocalAccountPerson> people = localAccountDao.getPeople(query);
                        assertNotNull(people);
                        assertEquals(2, people.size());

                        return null;
                    }
                });

        // Query 2
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        final LocalAccountQuery query = new LocalAccountQuery();

                        query.setAttribute("attr1", Arrays.asList("black"));
                        query.setAttribute("attr2", Arrays.asList("foo", "run"));

                        final List<ILocalAccountPerson> people = localAccountDao.getPeople(query);
                        assertNotNull(people);
                        assertEquals(2, people.size());

                        return null;
                    }
                });
    }
}
