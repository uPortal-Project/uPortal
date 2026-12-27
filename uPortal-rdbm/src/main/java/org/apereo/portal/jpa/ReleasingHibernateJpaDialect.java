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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.io.Serializable;
import java.sql.SQLException;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.resource.jdbc.spi.LogicalConnectionImplementor;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.DelegatingTransactionDefinition;
import org.springframework.transaction.support.ResourceTransactionDefinition;

/**
 * Lets a transaction choose its isolation level, and marks the connection of a read-only one, when
 * Hibernate gives the connection back after each transaction. Spring's dialect refuses the first
 * and leaves out the second, because it restores the connection at the end of the transaction, when
 * the connection is gone already. The connections have to do that themselves: see {@link
 * IsolationRestoringDataSource}.
 */
public class ReleasingHibernateJpaDialect extends HibernateJpaDialect {
    private static final long serialVersionUID = 1L;

    @Override
    public Object beginTransaction(EntityManager entityManager, TransactionDefinition definition)
            throws PersistenceException, SQLException, TransactionException {
        final SessionImplementor session = entityManager.unwrap(SessionImplementor.class);
        final LogicalConnectionImplementor logicalConnection =
                session.getJdbcCoordinator().getLogicalConnection();
        if (logicalConnection.getConnectionHandlingMode().getReleaseMode()
                == ConnectionReleaseMode.ON_CLOSE) {
            return super.beginTransaction(entityManager, definition);
        }

        boolean begun = false;
        try {
            if (definition.isReadOnly()
                    || definition.getIsolationLevel() != TransactionDefinition.ISOLATION_DEFAULT) {
                // The session keeps this connection until the end of the transaction
                DataSourceUtils.prepareConnectionForTransaction(
                        logicalConnection.getPhysicalConnection(), definition);
            }
            final Object data =
                    super.beginTransaction(entityManager, new PreparedDefinition(definition));
            begun = true;
            return new ReleasingTransactionData(session, data);
        } finally {
            if (!begun) {
                release(session);
            }
        }
    }

    /**
     * The session can have a connection again, or still: after a commit that failed, or if a
     * synchronization used the database after the commit.
     */
    @Override
    public void cleanupTransaction(Object transactionData) {
        if (transactionData instanceof ReleasingTransactionData releasing) {
            super.cleanupTransaction(releasing.data);
            release(releasing.session);
        } else {
            super.cleanupTransaction(transactionData);
        }
    }

    /**
     * Not {@code afterOperation}: that keeps the connection, with the isolation level of this
     * transaction, if a query from before it still reads its rows.
     */
    private static void release(SessionImplementor session) {
        if (!session.getTransactionCoordinator().isJoined()) {
            session.getJdbcCoordinator().afterTransaction();
        }
    }

    private static final class ReleasingTransactionData {
        private final SessionImplementor session;
        private final Object data;

        private ReleasingTransactionData(SessionImplementor session, Object data) {
            this.session = session;
            this.data = data;
        }
    }

    /** The same transaction, whose connection has its isolation level already */
    private static final class PreparedDefinition extends DelegatingTransactionDefinition
            implements ResourceTransactionDefinition, Serializable {
        private static final long serialVersionUID = 1L;

        private final boolean localResource;

        private PreparedDefinition(TransactionDefinition definition) {
            super(definition);
            localResource =
                    definition instanceof ResourceTransactionDefinition resource
                            && resource.isLocalResource();
        }

        @Override
        public int getIsolationLevel() {
            return ISOLATION_DEFAULT;
        }

        @Override
        public boolean isLocalResource() {
            return localResource;
        }
    }
}
