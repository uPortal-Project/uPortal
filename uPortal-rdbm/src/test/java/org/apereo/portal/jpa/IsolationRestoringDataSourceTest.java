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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

public class IsolationRestoringDataSourceTest {
    private final Connection pooled = mock(Connection.class);
    private Connection connection;

    @BeforeEach
    public void changeTheConnection() throws SQLException {
        final DataSource pool = mock(DataSource.class);
        when(pool.getConnection()).thenReturn(pooled);
        when(pooled.getAutoCommit()).thenReturn(true);
        when(pooled.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        connection = new IsolationRestoringDataSource(pool).getConnection();
        connection.setReadOnly(true);
        connection.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
    }

    @Test
    public void anOpenTransactionIsRolledBackFirst() throws SQLException {
        connection.setAutoCommit(false);
        when(pooled.getAutoCommit()).thenReturn(false);
        connection.close();

        final InOrder order = inOrder(pooled);
        order.verify(pooled).rollback();
        order.verify(pooled).setAutoCommit(true);
        order.verify(pooled).setReadOnly(false);
        order.verify(pooled).setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        order.verify(pooled).close();
    }

    @Test
    public void aFailedStepDoesNotKeepTheOthersFromBeingRestored() throws SQLException {
        connection.setAutoCommit(false);
        when(pooled.getAutoCommit()).thenReturn(false);
        doThrow(new SQLException("rollback")).when(pooled).rollback();
        doThrow(new SQLException("read-only")).when(pooled).setReadOnly(false);
        connection.close();

        // That would commit what could not be rolled back
        verify(pooled, never()).setAutoCommit(true);
        verify(pooled).setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        verify(pooled).close();
    }

    @Test
    public void nothingIsRolledBackIfAutoCommitIsStillOn() throws SQLException {
        doThrow(new SQLException("off")).when(pooled).setAutoCommit(false);
        assertThrows(SQLException.class, () -> connection.setAutoCommit(false));
        connection.close();

        verify(pooled, never()).rollback();
        verify(pooled).setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
    }

    @Test
    public void autoCommitIsTurnedOnIfThatFailedBefore() throws SQLException {
        connection.setAutoCommit(false);
        when(pooled.getAutoCommit()).thenReturn(false);
        doThrow(new SQLException("on")).doNothing().when(pooled).setAutoCommit(true);
        assertThrows(SQLException.class, () -> connection.setAutoCommit(true));
        connection.close();

        final InOrder order = inOrder(pooled);
        order.verify(pooled).setAutoCommit(true);
        order.verify(pooled).rollback();
        order.verify(pooled).setAutoCommit(true);
        order.verify(pooled).close();
    }

    @Test
    public void aPoolWithoutAutoCommitKeepsItOff() throws SQLException {
        when(pooled.getAutoCommit()).thenReturn(false);
        connection.setAutoCommit(false);
        connection.close();

        verify(pooled, never()).setAutoCommit(true);
        verify(pooled).setAutoCommit(anyBoolean());
    }
}
