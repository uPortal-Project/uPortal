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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.persondir.LocalAccountQuery;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * A cached query must keep every attribute of an account that its session already holds.
 *
 * <p>With the full query cache layout, Hibernate 6.6 stores the columns that it read. When the
 * session holds the account, it reads the attribute columns of the account's first row only. The
 * next sessions then built the account from that result, with one attribute.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class LocalAccountQueryCacheTest extends BasePortalJpaDaoTest {

    private static final String USER = "query-user";

    private final Map<String, List<Object>> attributes = new TreeMap<>();

    @Autowired private ILocalAccountDao localAccountDao;

    @BeforeEach
    public void createAccount() {
        attributes.put("department", Arrays.asList("Physics"));
        attributes.put("givenName", Arrays.asList("Query"));
        attributes.put("phone", Arrays.asList("1", "2"));
        executeInTransaction(
                () -> {
                    final ILocalAccountPerson account = localAccountDao.createPerson(USER);
                    account.setAttribute("phone", "1", "2");
                    account.setAttribute("givenName", "Query");
                    account.setAttribute("department", "Physics");
                    return localAccountDao.updateAccount(account);
                });
    }

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());
    }

    private Map<String, List<Object>> attributesByName() {
        return new TreeMap<>(localAccountDao.getPerson(USER).getAttributes());
    }

    /** The account page: it reads the account, checks a permission and reads the account again. */
    @Test
    public void anotherAccountChangesBetweenTwoReadsOfARequest() {
        execute(
                () -> {
                    assertEquals(attributes, attributesByName());
                    changeAnotherAccount();
                    // The permission check has a transaction. Hibernate takes what the session
                    // reads after its start for newer than the change.
                    executeInTransaction(() -> null);
                    assertEquals(attributes, attributesByName());
                    return null;
                });

        assertEquals(attributes, execute(this::attributesByName), "the next request");
    }

    /** The person directory finds the account with another query than the account page. */
    @Test
    public void aSearchFindsTheAccountBeforeItIsReadByName() {
        execute(
                () -> {
                    final LocalAccountQuery query = new LocalAccountQuery();
                    query.setAttribute("givenName", Arrays.asList("query"));
                    assertEquals(1, localAccountDao.getPeople(query).size());
                    return attributesByName();
                });

        assertEquals(attributes, execute(this::attributesByName), "the next request");
    }

    private void changeAnotherAccount() throws InterruptedException {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread otherRequest =
                new Thread(
                        () ->
                                executeInTransaction(
                                        () -> localAccountDao.createPerson("other-user")));
        otherRequest.setUncaughtExceptionHandler((thread, e) -> failure.set(e));
        otherRequest.start();
        otherRequest.join(TimeUnit.SECONDS.toMillis(30));
        assertEquals(null, failure.get(), "the other request");
    }
}
