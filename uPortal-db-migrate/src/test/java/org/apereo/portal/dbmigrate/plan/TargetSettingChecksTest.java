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
package org.apereo.portal.dbmigrate.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcOperations;

/**
 * The warning about READ_COMMITTED_SNAPSHOT (MOD-I930). CopyFaultIT reads it from a real server.
 */
public class TargetSettingChecksTest {

    private final JdbcOperations target = mock(JdbcOperations.class);

    private MigrationPlan check(Vendor vendor) {
        SchemaModel model = new SchemaModel(Dialect.forVendor(vendor, null, null), "", "", "");
        MigrationPlan plan = new MigrationPlan(model, model);
        TargetSettingChecks.check(plan, target);
        assertEquals(List.of(), plan.errors());
        return plan;
    }

    private void settingIs(Boolean value) {
        when(target.queryForList(
                        contains("sys.databases WHERE name = DB_NAME()"), eq(Boolean.class)))
                .thenReturn(List.of(value));
    }

    @Test
    public void offIsAWarning() {
        settingIs(false);
        List<String> warnings = check(Vendor.SQLSERVER).warnings();
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).startsWith("READ_COMMITTED_SNAPSHOT is off"), warnings.get(0));
    }

    @Test
    public void onIsSilent() {
        settingIs(true);
        assertEquals(List.of(), check(Vendor.SQLSERVER).warnings());
    }

    @Test
    public void aSettingItCannotReadIsAWarning() {
        when(target.queryForList(
                        contains("sys.databases WHERE name = DB_NAME()"), eq(Boolean.class)))
                .thenThrow(new DataAccessResourceFailureException("no"));
        List<String> warnings = check(Vendor.SQLSERVER).warnings();
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).startsWith("Can't read"), warnings.get(0));
    }

    @Test
    public void otherVendorsAreNotAsked() {
        assertEquals(List.of(), check(Vendor.POSTGRESQL).warnings());
        verifyNoInteractions(target);
    }
}
