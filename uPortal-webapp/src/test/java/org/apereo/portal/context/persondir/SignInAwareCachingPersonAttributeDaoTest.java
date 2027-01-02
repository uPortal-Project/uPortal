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
package org.apereo.portal.context.persondir;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.sf.ehcache.Cache;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.config.Configuration;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.ParentGroupsCacheGuard;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.cache.PersonDirectoryCacheKeyGenerator;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;
import org.springframework.test.util.ReflectionTestUtils;
import org.springmodules.cache.key.CacheKeyGenerator;

/** Which attributes are stored if a person signs in while a request reads them. */
public class SignInAwareCachingPersonAttributeDaoTest {

    @Rule public final Timeout perTest = Timeout.seconds(60);

    private final IPersonAttributeDao source = mock(IPersonAttributeDao.class);
    private final AtomicInteger questions = new AtomicInteger();
    private final CountDownLatch asked = new CountDownLatch(1);
    private final CountDownLatch answer = new CountDownLatch(1);
    private CacheManager caches;
    private Cache cache;
    private EntityTypesLocator typesLocator;
    private IPersonAttributeDao dao;

    @Before
    public void setUp() throws Exception {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        typesLocator = new EntityTypesLocator(types);
        typesLocator.afterPropertiesSet();
        caches = CacheManager.newInstance(new Configuration().name(getClass().getSimpleName()));
        cache = new Cache("attributes", 100, false, false, 300, 300);
        caches.addCache(cache);

        final PersonDirectoryConfiguration configuration =
                new PersonDirectoryConfiguration() {
                    @Override
                    public IPersonAttributeDao getMergingPersonAttributeDao() {
                        return source;
                    }

                    @Override
                    public CacheKeyGenerator getUserAttributeCacheKeyGenerator() {
                        final PersonDirectoryCacheKeyGenerator keys =
                                (PersonDirectoryCacheKeyGenerator)
                                        super.getUserAttributeCacheKeyGenerator();
                        keys.setUsernameAttributeProvider(getUsernameAttributeProvider());
                        return keys;
                    }
                };
        ReflectionTestUtils.setField(configuration, "userInfoCache", cache);
        dao = configuration.getCachingPersonAttributeDao();
    }

    @After
    public void tearDown() throws Exception {
        answer.countDown();
        caches.shutdown();
        typesLocator.destroy();
    }

    /** The first answer is "before", and waits. Those that follow are "after". */
    private void theSourceIsSlow() {
        when(source.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenAnswer(
                        invocation -> {
                            final boolean first = questions.incrementAndGet() == 1;
                            if (first) {
                                asked.countDown();
                                answer.await(30, TimeUnit.SECONDS);
                            }
                            return Collections.singleton(
                                    new NamedPersonImpl(
                                            "sam",
                                            Collections.singletonMap(
                                                    "department",
                                                    Collections.singletonList(
                                                            first ? "before" : "after"))));
                        });
    }

    private Object department() {
        return dao.getPerson("sam", null).getAttributeValue("department");
    }

    private FutureTask<Object> anOlderRequestAsks() throws InterruptedException {
        final FutureTask<Object> request = new FutureTask<>(this::department);
        final Thread thread = new Thread(request);
        thread.setDaemon(true);
        thread.start();
        assertTrue(asked.await(30, TimeUnit.SECONDS));
        return request;
    }

    private void signIn(String username) {
        ParentGroupsCacheGuard.forget(
                new EntityIdentifier(username, IPerson.class), cache::removeAll);
    }

    @Test
    public void aReadFromBeforeASignInIsNotStored() throws Exception {
        theSourceIsSlow();
        final FutureTask<Object> older = anOlderRequestAsks();
        signIn("sam");
        assertEquals("after", department());

        answer.countDown();

        assertEquals("before", older.get());
        assertEquals("after", department());
        assertEquals(2, questions.get());
    }

    @Test
    public void theSignInOfAnotherPersonDoesNotCount() throws Exception {
        theSourceIsSlow();
        final FutureTask<Object> older = anOlderRequestAsks();
        signIn("alex");

        answer.countDown();

        assertEquals("before", older.get());
        assertEquals("before", department());
        assertEquals(1, questions.get());
    }

    @Test
    public void thisIsAlsoSoIfTheSourceAsksForAnotherPerson() {
        when(source.getPeopleWithMultivaluedAttributes(any(), any()))
                .thenAnswer(
                        invocation -> {
                            final Map<String, List<Object>> seed = invocation.getArgument(0);
                            final Object name = seed.get("username").get(0);
                            if (name.equals("sam") && questions.incrementAndGet() == 1) {
                                dao.getPerson("alex", null);
                                signIn("sam");
                            }
                            return Collections.singleton(
                                    new NamedPersonImpl((String) name, Collections.emptyMap()));
                        });

        dao.getPerson("sam", null);
        dao.getPerson("sam", null);

        assertEquals(2, questions.get());
    }
}
