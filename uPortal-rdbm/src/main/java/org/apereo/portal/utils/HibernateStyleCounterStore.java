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
/*
 * Hibernate, Relational Persistence for Idiomatic Java
 *
 * Copyright (c) 2010, Red Hat Inc. or third-party contributors as
 * indicated by the @author tags or express copyright attribution
 * statements applied by the authors.  All third-party contributions are
 * distributed under license by Red Hat Inc.
 *
 * This copyrighted material is made available to anyone wishing to use, modify,
 * copy, or redistribute it subject to the terms and conditions of the GNU
 * Lesser General Public License, as published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU Lesser General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this distribution; if not, write to:
 * Free Software Foundation, Inc.
 * 51 Franklin Street, Fifth Floor
 * Boston, MA  02110-1301  USA
 */

package org.apereo.portal.utils;

import jakarta.annotation.Resource;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.apereo.portal.ICounterStore;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Hands out ids from blocks of {@code incrementSize} that it takes from UP_SEQUENCE, as Hibernate's
 * {@code TableGenerator} does with its pooled-lo optimizer. SEQUENCE_VALUE is the first id of the
 * next block. It moves on before an id of the block is handed out, so it is always greater than
 * every id issued so far.
 */
@Repository("counterStore")
public class HibernateStyleCounterStore implements ICounterStore {

    private static final String TRANSACTION_OPERATIONS_BEAN_ID =
            "counterStoreTransactionOperations";

    private static final String SELECT_QUERY =
            "SELECT SEQUENCE_VALUE FROM UP_SEQUENCE WHERE SEQUENCE_NAME=?";
    private static final String UPDATE_QUERY =
            "UPDATE UP_SEQUENCE SET SEQUENCE_VALUE=? WHERE SEQUENCE_NAME=? AND SEQUENCE_VALUE=?";
    private static final String INSERT_QUERY =
            "INSERT INTO UP_SEQUENCE (SEQUENCE_NAME, SEQUENCE_VALUE) VALUES (?, ?)";

    private static final int MAX_ATTEMPTS = 3;

    /** The ids that this server still has of a counter's block, guarded by itself */
    private static final class Block {
        private long next;

        /** The id after the last one */
        private long end;
    }

    private final ConcurrentMap<String, Block> blocks = new ConcurrentHashMap<>();
    private TransactionOperations transactionOperations;
    private JdbcOperations jdbcOperations;
    private volatile int incrementSize = 50;
    private volatile int initialValue = 10;

    @Resource(name = TRANSACTION_OPERATIONS_BEAN_ID)
    public void setTransactionOperations(TransactionOperations transactionOperations) {
        this.transactionOperations = transactionOperations;
    }

    @Autowired
    public void setJdbcOperations(
            @Qualifier(BasePortalJpaDao.PERSISTENCE_UNIT_NAME) JdbcOperations jdbcOperations) {
        this.jdbcOperations = jdbcOperations;
    }

    @Value("${org.apereo.portal.utils.HibernateStyleCounterStore.incrementSize:50}")
    public void setIncrementSize(int incrementSize) {
        // A size below 1 has always meant one id at a time
        this.incrementSize = Math.max(incrementSize, 1);
    }

    @Value("${org.apereo.portal.utils.HibernateStyleCounterStore.initialValue:10}")
    public void setInitialValue(int initialValue) {
        this.initialValue = initialValue;
    }

    @Override
    public int getNextId(String counterName) {
        final Block block = blocks.computeIfAbsent(counterName, name -> new Block());
        synchronized (block) {
            if (block.next >= block.end) {
                final long start = takeBlock(counterName);
                block.end = start + incrementSize;
                // Ids start at 1, also when the counter starts below
                block.next = Math.max(start, 1);
            }
            return (int) block.next++;
        }
    }

    /** Moves the counter on by a block and returns the first id of that block. */
    private long takeBlock(String counterName) {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            final Long start = transactionOperations.execute(status -> tryTakeBlock(counterName));
            if (start != null) {
                return start;
            }
        }
        throw new RuntimeException(
                "Failed to fetch a new batch of sequence values after " + MAX_ATTEMPTS + " tries");
    }

    /** Returns null if another server moved the counter on after this one read it. */
    private Long tryTakeBlock(String counterName) {
        final ResultSetExtractor<Long> firstRow = rs -> rs.next() ? rs.getLong(1) : null;
        final Long stored = jdbcOperations.query(SELECT_QUERY, firstRow, counterName);
        final long start = stored != null ? stored : initialValue;
        if (stored == null) {
            jdbcOperations.update(
                    INSERT_QUERY,
                    ps -> {
                        ps.setString(1, counterName);
                        ps.setLong(2, start);
                    });
        }

        final int rowsAltered =
                jdbcOperations.update(
                        UPDATE_QUERY,
                        ps -> {
                            ps.setLong(1, start + incrementSize);
                            ps.setString(2, counterName);
                            ps.setLong(3, start);
                        });
        return rowsAltered > 0 ? start : null;
    }
}
