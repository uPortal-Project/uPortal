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

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import javax.sql.DataSource;
import org.apache.tomcat.jdbc.pool.PoolExhaustedException;
import org.jasig.portlet.utils.jdbc.TomcatDataSourceFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * The portal's database answers.
 *
 * <p>A result is used for {@link #MAX_AGE_MILLIS}, however many load balancers ask. One thread of
 * its own asks the database, and a request waits for it for a second at most.
 *
 * <p>A pool without a free connection isn't a reason to take the server out: the database works,
 * and the other servers would get this one's load on top of theirs. The same goes for an answer
 * that takes longer than a second. In both cases the last result counts.
 */
@Component
public class DatabaseReadinessCheck implements IReadinessCheck, DisposableBean {

    static final long MAX_AGE_MILLIS = 5_000;
    static final long MAX_WAIT_MILLIS = 1_000;
    private static final int ANSWER_TIMEOUT_SECONDS = 5;

    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final DataSource dataSource;
    private final LongSupplier millis;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    runnable -> {
                        final Thread thread = new Thread(runnable, "uP-DatabaseReadinessCheck");
                        thread.setDaemon(true);
                        return thread;
                    });

    // Guarded by this
    private Future<?> running;
    private boolean checked;
    private long checkedAt;

    private volatile boolean ready;

    @Autowired
    public DatabaseReadinessCheck(@Qualifier("PortalDb") TomcatDataSourceFactory factory)
            throws Exception {
        this(factory.getObject(), () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    DatabaseReadinessCheck(DataSource dataSource, LongSupplier millis) {
        this.dataSource = dataSource;
        this.millis = millis;
    }

    @Override
    public String getName() {
        return "database";
    }

    @Override
    public boolean isReady() {
        final Future<?> check;
        synchronized (this) {
            if (running == null || running.isDone()) {
                if (checked && millis.getAsLong() - checkedAt < MAX_AGE_MILLIS) {
                    return ready;
                }
                checked = true;
                checkedAt = millis.getAsLong();
                running = executor.submit(this::check);
            }
            check = running;
        }
        try {
            check.get(MAX_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            logger.debug("The database check is still running");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            logger.warn("The database check failed", e);
        }
        return ready;
    }

    private void check() {
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(ANSWER_TIMEOUT_SECONDS)) {
                throw new SQLException("The connection isn't valid");
            }
            if (!ready) {
                logger.info("The portal's database answers");
            }
            ready = true;
        } catch (PoolExhaustedException e) {
            logger.debug("No free connection for the database check", e);
        } catch (SQLException e) {
            // The first failure only: a load balancer asks every few seconds
            if (ready) {
                logger.error("The portal's database doesn't answer. This server isn't ready", e);
            } else {
                logger.debug("The portal's database doesn't answer", e);
            }
            ready = false;
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
