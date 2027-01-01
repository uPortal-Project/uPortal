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
package org.apereo.portal.events.aggr;

import java.util.function.Supplier;
import org.apereo.portal.jpa.BaseAggrEventsJpaDao;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionOperations;

/** Base for the DAOs that create the row for a tab, portlet or group when it is first asked for. */
public abstract class BaseMappingLookupDao extends BaseAggrEventsJpaDao {
    private final Logger logger = LoggerFactory.getLogger(getClass());

    /**
     * Finds the mapping, or creates it. When another thread or server creates the same mapping at
     * the same time, the insert here fails on the unique key. A page has no transaction, so this
     * uses one of its own, and a second one then finds the other row.
     *
     * <p>In a transaction of the caller, as in the event aggregation, the mapping is created there,
     * and a failed insert fails that transaction. A transaction of its own doesn't work then:
     * MariaDB 11.6 and later refuse a row that refers to a mapping newer than the caller's
     * snapshot.
     */
    protected final <T> T findOrCreateMapping(Supplier<T> find, Supplier<T> create) {
        final TransactionOperations transaction = this.getTransactionOperations();
        T mapping = transaction.execute(status -> tryOnce(status, find, create));
        if (mapping == null) {
            mapping = transaction.execute(status -> tryOnce(status, find, create));
        }
        if (mapping == null) {
            throw new IllegalStateException("Failed to find or create " + create.get());
        }
        return mapping;
    }

    /** Returns null if the mapping was created elsewhere after this transaction looked for it. */
    private <T> T tryOnce(TransactionStatus status, Supplier<T> find, Supplier<T> create) {
        final T existing = find.get();
        if (existing != null) {
            return existing;
        }
        final T created = create.get();
        this.getEntityManager().persist(created);
        if (status.isNewTransaction()) {
            try {
                this.getEntityManager().flush();
            } catch (RuntimeException e) {
                // Hibernate 5 wraps the violation, Hibernate 6 throws it as it is
                if (e instanceof ConstraintViolationException
                        || e.getCause() instanceof ConstraintViolationException) {
                    status.setRollbackOnly();
                    return null;
                }
                throw e;
            }
        }
        logger.debug("Created {}", created);
        return created;
    }
}
