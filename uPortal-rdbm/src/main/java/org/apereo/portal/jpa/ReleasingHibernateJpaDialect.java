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
import java.sql.Connection;
import java.sql.SQLException;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.resource.jdbc.spi.LogicalConnectionImplementor;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.DelegatingTransactionDefinition;

/**
 * Lets a transaction choose its isolation level when Hibernate gives the connection back after each
 * transaction. Spring's dialect refuses that, because it restores the level at the end of the
 * transaction, when the connection is gone already. The connections have to restore their level
 * themselves: see {@link IsolationRestoringDataSource}.
 */
public class ReleasingHibernateJpaDialect extends HibernateJpaDialect {
    private static final long serialVersionUID = 1L;

    @Override
    public Object beginTransaction(EntityManager entityManager, TransactionDefinition definition)
            throws PersistenceException, SQLException, TransactionException {
        final int isolation = definition.getIsolationLevel();
        final SessionImplementor session = entityManager.unwrap(SessionImplementor.class);
        final LogicalConnectionImplementor logicalConnection =
                session.getJdbcCoordinator().getLogicalConnection();
        if (isolation == TransactionDefinition.ISOLATION_DEFAULT
                || logicalConnection.getConnectionHandlingMode().getReleaseMode()
                        == ConnectionReleaseMode.ON_CLOSE) {
            return super.beginTransaction(entityManager, definition);
        }

        // The session keeps this connection until the end of the transaction that starts below
        final Connection connection = logicalConnection.getPhysicalConnection();
        if (connection.getTransactionIsolation() != isolation) {
            connection.setTransactionIsolation(isolation);
        }
        return super.beginTransaction(
                entityManager,
                new DelegatingTransactionDefinition(definition) {
                    @Override
                    public int getIsolationLevel() {
                        return ISOLATION_DEFAULT;
                    }
                });
    }
}
