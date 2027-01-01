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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/**
 * Pins the SQL text that the lock store builds from its column list. The expected strings are the
 * text the lazily built column list produced, so a change in how it is built must leave every
 * statement the same.
 */
public class RDBMEntityLockStoreSqlTest {

    private static final String LOCK_COLUMNS =
            "ENTITY_TYPE_ID, ENTITY_KEY, LOCK_TYPE, EXPIRATION_TIME, LOCK_OWNER";

    private static String sql(String getter) throws Exception {
        Method method = RDBMEntityLockStore.class.getDeclaredMethod(getter);
        method.setAccessible(true);
        return (String) method.invoke(null);
    }

    @Test
    public void columnListAndStatementsThatUseIt() throws Exception {
        assertEquals(LOCK_COLUMNS, sql("getAllLockColumns"));
        assertEquals(
                "INSERT INTO UP_ENTITY_LOCK(" + LOCK_COLUMNS + ") VALUES (?, ?, ?, ?, ?)",
                sql("getAddSql"));
        assertEquals("SELECT " + LOCK_COLUMNS + " FROM UP_ENTITY_LOCK", sql("getSelectSql"));
    }
}
