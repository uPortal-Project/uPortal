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
package org.apereo.portal.dbmigrate.copy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.Driver;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apereo.portal.dbmigrate.ConnectionSpec;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.junit.jupiter.api.Test;

public class DataSourcesTest {

    private final AtomicInteger open = new AtomicInteger();
    private volatile boolean slow;
    private final CountDownLatch slowStarted = new CountDownLatch(1);
    private final CountDownLatch slowOpened = new CountDownLatch(1);

    /** A second thread asks for a connection, and gets the first one before its own is open. */
    @Test
    public void aClosedPoolLeavesNoConnectionThatItWasStillOpening() throws Exception {
        Driver driver = mock(Driver.class);
        when(driver.connect(anyString(), any())).thenAnswer(i -> connect());
        ConnectionSpec spec = mock(ConnectionSpec.class);
        when(spec.label()).thenReturn("target");
        when(spec.url()).thenReturn("jdbc:slow");
        when(spec.driver()).thenReturn(driver);

        HikariDataSource pool = DataSources.pool(spec, mock(Dialect.class), true, 2);
        Connection first = pool.getConnection();
        slow = true;
        CompletableFuture<Void> other =
                CompletableFuture.runAsync(
                        () -> {
                            try (Connection c = pool.getConnection()) {
                                c.isReadOnly();
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                        });
        assertTrue(slowStarted.await(10, TimeUnit.SECONDS));
        first.close();
        other.get(10, TimeUnit.SECONDS);
        DataSources.close(pool);

        assertTrue(slowOpened.await(10, TimeUnit.SECONDS));
        assertEquals(0, open.get(), "connections left open");
    }

    private Connection connect() throws Exception {
        boolean waits = slow;
        if (waits) {
            slowStarted.countDown();
            Thread.sleep(500);
        }
        Connection c = mock(Connection.class);
        when(c.isValid(anyInt())).thenReturn(true);
        doAnswer(i -> open.decrementAndGet()).when(c).close();
        open.incrementAndGet();
        if (waits) {
            slowOpened.countDown();
        }
        return c;
    }
}
