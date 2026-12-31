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
package org.apereo.portal.dbmigrate.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The list of servers that a run names; needs no server itself. */
class DbServerListIT {

    @Test
    void theServersComeInAStableOrderWithHsqldb() {
        assertEquals(
                List.of(Kind.HSQLDB, Kind.POSTGRES, Kind.MYSQL),
                DbServer.enabled("mysql, Postgres,mysql"));
    }

    @Test
    void hsqldbAloneIsPossibleByItsName() {
        assertEquals(List.of(Kind.HSQLDB), DbServer.enabled("hsqldb"));
    }

    /** Otherwise the run passes without the server that it should test. */
    @ParameterizedTest
    @ValueSource(strings = {"postgresql", "postgres,maria", "", " ", "postgres,", ","})
    void aNameThatIsNotAServerIsRefused(String servers) {
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> DbServer.enabled(servers));
        assertTrue(e.getMessage().contains("sqlserver"), e.getMessage());
    }
}
