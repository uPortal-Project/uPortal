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
package org.apereo.portal.tools.dbloader;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.hibernate.DelegatingHibernateIntegrator.HibernateConfiguration;
import org.apereo.portal.hibernate.SchemaTool;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcOperations;

public class HibernateDbLoaderTest {

    @Test
    public void failedDropStatementIsLoggedWithTheMessageOfTheDatabase() throws Exception {
        final String sql = "drop table UP_FOO";
        final SchemaTool schemaTool = mock(SchemaTool.class);
        when(schemaTool.getDropScript(anyCollection())).thenReturn(List.of(sql));
        final HibernateConfiguration hibernate = mock(HibernateConfiguration.class);
        when(hibernate.getSchemaTool()).thenReturn(schemaTool);
        final JdbcOperations jdbcOperations = mock(JdbcOperations.class);
        when(jdbcOperations.update(sql))
                .thenThrow(new BadSqlGrammarException("test", sql, new SQLException("no table")));
        final DbLoaderConfig config = mock(DbLoaderConfig.class);
        when(config.isDropTables()).thenReturn(true);

        final Log logger = mock(Log.class);
        final HibernateDbLoader loader;
        // The loader keeps the logger LogFactory gives it when it is constructed
        try (MockedStatic<LogFactory> logFactory = mockStatic(LogFactory.class)) {
            logFactory.when(() -> LogFactory.getLog(any(Class.class))).thenReturn(logger);
            loader =
                    new HibernateDbLoader() {
                        @Override
                        protected ITableDataProvider loadTables(DbLoaderConfig configuration) {
                            return mock(ITableDataProvider.class);
                        }
                    };
        }
        loader.setJdbcOperations(jdbcOperations);
        loader.setConfiguration("PortalDb", hibernate);

        loader.process(config);

        verify(logger)
                .warn("'" + sql + "' failed to execute due to java.sql.SQLException: no table");
    }
}
