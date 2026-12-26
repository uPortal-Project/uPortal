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
package org.apereo.portal.health;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.apache.tomcat.jdbc.pool.PoolExhaustedException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class DatabaseReadinessCheckTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final AtomicInteger queries = new AtomicInteger();
    private volatile Callable<Connection> pool = this::connection;
    private DatabaseReadinessCheck check;

    @Before
    public void setUp() throws Exception {
        final DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenAnswer(invocation -> pool.call());
        check = new DatabaseReadinessCheck(dataSource, now::get);
    }

    @After
    public void tearDown() {
        check.destroy();
    }

    @Test
    public void asksTheDatabaseOnceInFiveSeconds() {
        for (int i = 0; i < 20; i++) {
            assertTrue(check.isReady());
        }
        assertEquals(1, queries.get());
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertTrue(check.isReady());
        assertEquals(2, queries.get());
    }

    @Test
    public void followsTheDatabase() {
        pool =
                () -> {
                    throw new SQLException("refused");
                };
        assertFalse(check.isReady());
        pool = this::connection;
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertTrue(check.isReady());
        pool =
                () -> {
                    throw new SQLException("refused");
                };
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertFalse(check.isReady());
    }

    @Test
    public void aBusyPoolKeepsTheLastResult() {
        assertTrue(check.isReady());
        pool =
                () -> {
                    throw new PoolExhaustedException("Pool empty");
                };
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertTrue(check.isReady());
    }

    @Test
    public void aSlowDatabaseHoldsOneThreadAndKeepsTheLastResult() {
        assertTrue(check.isReady());
        final CountDownLatch answers = new CountDownLatch(1);
        final AtomicInteger waiting = new AtomicInteger();
        pool =
                () -> {
                    waiting.incrementAndGet();
                    answers.await();
                    return connection();
                };
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertTrue(check.isReady());
        now.addAndGet(DatabaseReadinessCheck.MAX_AGE_MILLIS);
        assertTrue(check.isReady());
        assertEquals(1, waiting.get());
        answers.countDown();
    }

    private Connection connection() throws SQLException {
        final Connection connection = mock(Connection.class);
        when(connection.isValid(anyInt()))
                .thenAnswer(
                        invocation -> {
                            queries.incrementAndGet();
                            return true;
                        });
        return connection;
    }
}
