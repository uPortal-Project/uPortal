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

import org.apereo.portal.dbmigrate.Vendor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcOperations;

/** Checks the settings of the target database that uPortal 6.0 expects. */
public final class TargetSettingChecks {

    private TargetSettingChecks() {}

    /**
     * Adds a plan warning when READ_COMMITTED_SNAPSHOT is off in a SQL Server target (MOD-I930).
     * The copy works either way, and the portal that starts on the target expects it to be on.
     */
    public static void check(MigrationPlan plan, JdbcOperations target) {
        if (plan.target().vendor() != Vendor.SQLSERVER) {
            return;
        }
        String setting;
        try {
            if (!target.queryForList(
                            "SELECT is_read_committed_snapshot_on FROM sys.databases"
                                    + " WHERE name = DB_NAME()",
                            Boolean.class)
                    .contains(false)) {
                return;
            }
            setting = "READ_COMMITTED_SNAPSHOT is off in the target database";
        } catch (DataAccessException e) {
            setting = "Can't read whether READ_COMMITTED_SNAPSHOT is on in the target database";
        }
        plan.warn(
                setting
                        + ". uPortal 6.0 expects it to be on, so that readers don't block writers."
                        + " Switch it on before you start uPortal on this database. See \"SQL"
                        + " Server: switch READ_COMMITTED_SNAPSHOT on\" in docs/UPGRADING-6.0.md");
    }
}
