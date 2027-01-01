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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.database.JdbcCursorItemReader;
import org.springframework.jdbc.datasource.AbstractDataSource;

/** Rows added to a copy come after the source's rows, with any JDBC driver. */
public class TableCopierReaderTest {

    /**
     * Wraps a JDBC object so that a result set refuses {@code next()} after its last row, which
     * JDBC allows for a forward-only one.
     */
    private static <T> T strict(Class<T> type, Object target) {
        final boolean[] ended = new boolean[1];
        return type.cast(
                Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, method, args) -> {
                            if (method.getName().equals("next") && ended[0]) {
                                throw new SQLException("next() after the last row");
                            }
                            Object result;
                            try {
                                result = method.invoke(target, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                            if (method.getName().equals("next")) {
                                ended[0] = Boolean.FALSE.equals(result);
                            }
                            if (method.getName().equals("prepareStatement")) {
                                return strict(PreparedStatement.class, result);
                            }
                            if (method.getName().equals("executeQuery")) {
                                return strict(ResultSet.class, result);
                            }
                            return result;
                        }));
    }

    private static List<Object> read(String sql, List<Object[]> added) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:hsqldb:mem:dbmig_reader", "SA", "");
                Statement st = c.createStatement()) {
            st.execute("DECLARE LOCAL TEMPORARY TABLE T (A INTEGER) ON COMMIT PRESERVE ROWS");
            st.execute("INSERT INTO T VALUES (1), (2)");
            DataSource source =
                    new AbstractDataSource() {
                        @Override
                        public Connection getConnection() {
                            return strict(Connection.class, c);
                        }

                        @Override
                        public Connection getConnection(String user, String password) {
                            return getConnection();
                        }
                    };
            JdbcCursorItemReader<Object[]> reader =
                    new TableCopier(
                                    source,
                                    Dialect.forVendor(Vendor.HSQLDB, null, "PUBLIC"),
                                    null,
                                    null,
                                    null,
                                    null,
                                    10,
                                    10,
                                    new StepExecutionListener() {},
                                    false)
                            .reader("t", sql, (rs, n) -> new Object[] {rs.getInt(1)}, added);
            reader.open(new ExecutionContext());
            List<Object> values = new ArrayList<>();
            for (Object[] row = reader.read(); row != null; row = reader.read()) {
                values.add(row[0]);
            }
            reader.close();
            return values;
        }
    }

    @Test
    public void readsTheAddedRowsAfterTheLastSourceRow() throws Exception {
        assertEquals(
                List.of(1, 2, 3, 4),
                read(
                        "SELECT A FROM SESSION.T ORDER BY A",
                        List.of(new Object[] {3}, new Object[] {4})));
    }

    @Test
    public void readsTheAddedRowsOfAnEmptyTable() throws Exception {
        List<Object[]> added = List.<Object[]>of(new Object[] {3}, new Object[] {4});
        assertEquals(List.of(3, 4), read("SELECT A FROM SESSION.T WHERE A > 9", added));
    }
}
