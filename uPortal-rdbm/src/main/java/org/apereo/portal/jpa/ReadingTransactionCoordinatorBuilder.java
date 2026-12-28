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
package org.apereo.portal.jpa;

import org.hibernate.engine.jdbc.spi.JdbcCoordinator;
import org.hibernate.jpa.spi.JpaCompliance;
import org.hibernate.resource.jdbc.spi.PhysicalConnectionHandlingMode;
import org.hibernate.resource.transaction.backend.jdbc.internal.JdbcResourceLocalTransactionCoordinatorBuilderImpl;
import org.hibernate.resource.transaction.spi.IsolationDelegate;
import org.hibernate.resource.transaction.spi.SynchronizationRegistry;
import org.hibernate.resource.transaction.spi.TransactionCoordinator;
import org.hibernate.resource.transaction.spi.TransactionCoordinatorBuilder;
import org.hibernate.resource.transaction.spi.TransactionCoordinatorOwner;
import org.hibernate.resource.transaction.spi.TransactionObserver;

/**
 * Keeps the connection of a session while a query still reads its rows, when Hibernate gives
 * connections back outside of transactions.
 *
 * <p>Hibernate does that after each load, unless a transaction is in progress. A proxy that is
 * loaded for one of the rows would close the results of the query, and the query fails at its next
 * row. A collection, a find or another query between two rows does the same. Hibernate only
 * protects a collection that is loaded while it processes a row. So here a session with open
 * statements answers that a transaction is in progress. When the query is done, it closes its
 * statement, and Hibernate gives the connection back. After a stream it does that only at the next
 * load, or when the session closes.
 *
 * <p>No transaction is open, though. If JPQL or SQL runs meanwhile, Hibernate writes changed
 * entities first, and doesn't refuse an {@code executeUpdate} or a lock. With an auto-commit
 * connection each of those statements commits by itself and can't be rolled back. Finds and lazy
 * loads write nothing.
 */
public class ReadingTransactionCoordinatorBuilder implements TransactionCoordinatorBuilder {
    private static final long serialVersionUID = 1L;

    private static final TransactionCoordinatorBuilder JDBC =
            JdbcResourceLocalTransactionCoordinatorBuilderImpl.INSTANCE;

    @Override
    public TransactionCoordinator buildTransactionCoordinator(
            TransactionCoordinatorOwner owner, Options options) {
        if (!(owner instanceof JdbcCoordinator jdbcCoordinator)) {
            throw new IllegalArgumentException(
                    "Can't see the open statements of " + owner.getClass().getName());
        }
        return new ReadingTransactionCoordinator(
                JDBC.buildTransactionCoordinator(owner, options), jdbcCoordinator);
    }

    @Override
    public boolean isJta() {
        return false;
    }

    @Override
    public PhysicalConnectionHandlingMode getDefaultConnectionHandlingMode() {
        return JDBC.getDefaultConnectionHandlingMode();
    }

    private static final class ReadingTransactionCoordinator implements TransactionCoordinator {
        private final TransactionCoordinator coordinator;
        private final JdbcCoordinator jdbcCoordinator;

        private ReadingTransactionCoordinator(
                TransactionCoordinator coordinator, JdbcCoordinator jdbcCoordinator) {
            this.coordinator = coordinator;
            this.jdbcCoordinator = jdbcCoordinator;
        }

        @Override
        public boolean isTransactionActive() {
            return coordinator.isTransactionActive()
                    || jdbcCoordinator
                            .getLogicalConnection()
                            .getResourceRegistry()
                            .hasRegisteredResources();
        }

        @Override
        public TransactionCoordinatorBuilder getTransactionCoordinatorBuilder() {
            return coordinator.getTransactionCoordinatorBuilder();
        }

        @Override
        public TransactionDriver getTransactionDriverControl() {
            return coordinator.getTransactionDriverControl();
        }

        @Override
        public SynchronizationRegistry getLocalSynchronizations() {
            return coordinator.getLocalSynchronizations();
        }

        @Override
        public JpaCompliance getJpaCompliance() {
            return coordinator.getJpaCompliance();
        }

        @Override
        public void explicitJoin() {
            coordinator.explicitJoin();
        }

        @Override
        public boolean isJoined() {
            return coordinator.isJoined();
        }

        @Override
        public void pulse() {
            coordinator.pulse();
        }

        @Override
        public boolean isActive() {
            return coordinator.isActive();
        }

        @Override
        public IsolationDelegate createIsolationDelegate() {
            return coordinator.createIsolationDelegate();
        }

        @Override
        public void addObserver(TransactionObserver observer) {
            coordinator.addObserver(observer);
        }

        @Override
        public void removeObserver(TransactionObserver observer) {
            coordinator.removeObserver(observer);
        }

        @Override
        public void setTimeOut(int seconds) {
            coordinator.setTimeOut(seconds);
        }

        @Override
        public int getTimeOut() {
            return coordinator.getTimeOut();
        }

        @Override
        public void invalidate() {
            coordinator.invalidate();
        }
    }
}
