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

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Gives a connection back to its pool as it was: with its isolation level, and not read-only,
 * whatever a transaction chose. Otherwise the next one to get the connection would have the same. A
 * transaction that is still open is rolled back, as after a commit that failed, because a database
 * can refuse those changes within a transaction, or apply them to the next one only.
 */
public class IsolationRestoringDataSource extends DelegatingDataSource {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(IsolationRestoringDataSource.class);

    public IsolationRestoringDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return restoring(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return restoring(super.getConnection(username, password));
    }

    private static Connection restoring(Connection connection) {
        return (Connection)
                Proxy.newProxyInstance(
                        IsolationRestoringDataSource.class.getClassLoader(),
                        new Class<?>[] {Connection.class},
                        new RestoringHandler(connection));
    }

    private static final class RestoringHandler implements InvocationHandler {
        private final Connection connection;

        // What to restore, or null if nobody changed it
        private Integer isolation;
        private Boolean readOnly;

        /** Whether auto-commit was to be turned off, and not on again */
        private boolean inTransaction;

        private RestoringHandler(Connection connection) {
            this.connection = connection;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            switch (method.getName()) {
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "setTransactionIsolation":
                    if (isolation == null) {
                        isolation = connection.getTransactionIsolation();
                    }
                    break;
                case "setReadOnly":
                    if (readOnly == null) {
                        readOnly = connection.isReadOnly();
                    }
                    break;
                case "setAutoCommit":
                    inTransaction =
                            !(Boolean) args[0] && (inTransaction || connection.getAutoCommit());
                    break;
                case "close":
                    restore();
                    break;
                default:
                    break;
            }
            try {
                return method.invoke(connection, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
        }

        private void restore() {
            try {
                if (inTransaction) {
                    inTransaction = false;
                    // If turning it off failed, there is nothing to roll back, and PostgreSQL
                    // refuses to
                    if (!connection.getAutoCommit()) {
                        connection.rollback();
                        connection.setAutoCommit(true);
                    }
                }
                if (readOnly != null) {
                    connection.setReadOnly(readOnly);
                }
                if (isolation != null) {
                    connection.setTransactionIsolation(isolation);
                }
            } catch (SQLException e) {
                // A broken connection, which the pool finds when it tests it
                LOGGER.warn("Could not restore a connection before it goes back to its pool", e);
            } finally {
                readOnly = null;
                isolation = null;
            }
        }
    }
}
