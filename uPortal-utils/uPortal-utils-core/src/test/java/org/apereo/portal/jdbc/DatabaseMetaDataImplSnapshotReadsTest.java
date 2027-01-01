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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;

/** The warning at startup when SQL Server's READ_COMMITTED_SNAPSHOT is off (MOD-I930). */
public class DatabaseMetaDataImplSnapshotReadsTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final DatabaseMetaData metaData = mock(DatabaseMetaData.class);
    private final Statement statement = mock(Statement.class);
    private final ResultSet setting = mock(ResultSet.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(DatabaseMetaDataImpl.class);

    @BeforeEach
    public void setUp() throws SQLException {
        final Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(connection.createStatement()).thenReturn(statement);
        when(metaData.getDatabaseProductName()).thenReturn("Microsoft SQL Server");

        final ResultSetMetaData columns = mock(ResultSetMetaData.class);
        when(columns.getColumnCount()).thenReturn(1);
        when(setting.getMetaData()).thenReturn(columns);
        when(setting.next()).thenReturn(true, false);
        when(statement.executeQuery(contains("sys.databases WHERE name = DB_NAME()")))
                .thenReturn(setting);
        // No portal tables, so the other tests of the class don't run
        when(statement.executeQuery(contains("UP_USER")))
                .thenThrow(new SQLException("Invalid object name", "42S02"));

        log.start();
        logger.addAppender(log);
    }

    @AfterEach
    public void tearDown() {
        logger.detachAppender(log);
    }

    private List<String> warnings() throws Exception {
        new DatabaseMetaDataImpl(dataSource, mock(PlatformTransactionManager.class))
                .afterPropertiesSet();
        return log.list.stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.contains("READ_COMMITTED_SNAPSHOT"))
                .collect(Collectors.toList());
    }

    @Test
    public void warnsOnceWhenTheSettingIsOff() throws Exception {
        when(setting.getBoolean(1)).thenReturn(false);
        final List<String> warnings = warnings();
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("Stop uPortal"), warnings.toString());
    }

    @Test
    public void isSilentWhenTheSettingIsOn() throws Exception {
        when(setting.getBoolean(1)).thenReturn(true);
        assertEquals(List.of(), warnings());
        verify(statement).executeQuery(contains("sys.databases WHERE name = DB_NAME()"));
    }

    @Test
    public void startsWhenTheSettingCannotBeRead() throws Exception {
        when(statement.executeQuery(contains("sys.databases WHERE name = DB_NAME()")))
                .thenThrow(new SQLException("permission denied", "S0005", 229));
        assertEquals(List.of(), warnings());
    }

    @Test
    public void asksOnlySqlServer() throws Exception {
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL");
        assertEquals(List.of(), warnings());
        verify(statement, never()).executeQuery(contains("sys.databases WHERE name = DB_NAME()"));
    }
}
