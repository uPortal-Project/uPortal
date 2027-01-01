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
package org.apereo.portal.concurrency.locking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import java.sql.SQLException;
import org.apereo.portal.concurrency.LockingException;
import org.apereo.portal.jdbc.RDBMServices;
import org.apereo.portal.properties.PropertiesManager;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;

public class ReferenceEntityLockServiceTest {

    @Test
    public void failedLockStoreIsReportedWithItsCauseAttached() {
        try (MockedStatic<PropertiesManager> properties = mockStatic(PropertiesManager.class);
                MockedStatic<RDBMServices> rdbm = mockStatic(RDBMServices.class)) {
            properties
                    .when(
                            () ->
                                    PropertiesManager.getPropertyAsBoolean(
                                            "org.apereo.portal.concurrency.multiServer", false))
                    .thenReturn(true);
            final DataAccessResourceFailureException cause =
                    new DataAccessResourceFailureException(
                            "no connection", new SQLException("pool is empty"));
            rdbm.when(RDBMServices::getConnection).thenThrow(cause);

            final LockingException e =
                    assertThrows(LockingException.class, ReferenceEntityLockService::new);

            assertEquals(
                    "ReferenceEntityLockingService.initialize(): Failed to instantiate entity lock"
                            + " store.",
                    e.getMessage());
            assertSame(cause, e.getCause());
        }
    }
}
