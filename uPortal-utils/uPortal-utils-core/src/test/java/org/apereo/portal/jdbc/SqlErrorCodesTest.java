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
package org.apereo.portal.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The portal's {@code sql-error-codes.xml} makes Spring read the error codes of the database. The
 * SQL state alone doesn't tell these errors of SQL Server apart.
 */
public class SqlErrorCodesTest {

    @Test
    public void sqlServersErrorCodesAreRead() throws Exception {
        assertEquals(BadSqlGrammarException.class, translated("S0002", 208));
        assertEquals(DuplicateKeyException.class, translated("S0001", 2627));
        assertEquals(CannotAcquireLockException.class, translated("S0051", 1222));
    }

    private static Class<?> translated(String state, int code) throws Exception {
        final DataSource dataSource = mock(DataSource.class);
        final Connection connection = mock(Connection.class, RETURNS_DEEP_STUBS);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData().getDatabaseProductName()).thenReturn("Microsoft SQL Server");
        final DataAccessException translated =
                new JdbcTemplate(dataSource)
                        .getExceptionTranslator()
                        .translate("task", "SELECT 1", new SQLException("reason", state, code));
        return translated == null ? null : translated.getClass();
    }
}
