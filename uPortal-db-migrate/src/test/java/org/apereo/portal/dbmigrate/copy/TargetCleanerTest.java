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

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.Planner;
import org.apereo.portal.dbmigrate.plan.SchemaProfile;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.plan.TablePart;
import org.apereo.portal.dbmigrate.rules.RuleSet;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.Table;
import org.junit.jupiter.api.Test;

/** Which tables of a PostgreSQL target are emptied with TRUNCATE: never one with other rows. */
public class TargetCleanerTest {

    private static Table table(String name) {
        return new Table(null, "public", name)
                .addColumn(new Column("id", Types.BIGINT, "int8", 19, 0, false, false, false, 1))
                .addColumn(
                        new Column("parent_id", Types.BIGINT, "int8", 19, 0, true, false, false, 2))
                .primaryKey(List.of("id"));
    }

    private static Table child(String name, String parent) {
        return table(name)
                .addForeignKey(
                        new ForeignKey("fk", name, List.of("parent_id"), parent, List.of("id")));
    }

    private static MigrationPlan plan(Table... tables) {
        SchemaModel source = model();
        SchemaModel target = model();
        for (Table t : tables) {
            if (!t.name().startsWith("site_")) {
                source.addTable(t);
            }
            target.addTable(t);
        }
        SchemaProfile profile = SchemaProfile.load("5.17");
        MigrationPlan plan =
                new Planner(profile, profile, RuleSet.empty(), List.of()).plan(source, target);
        plan.tables().forEach(m -> m.targetRows(10));
        return plan;
    }

    private static SchemaModel model() {
        return new SchemaModel(
                Dialect.forVendor(Vendor.POSTGRESQL, null, "public"), "PostgreSQL", "18", "pgjdbc");
    }

    private static Set<String> truncated(MigrationPlan plan) {
        List<TablePart> all = new ArrayList<>();
        plan.tables().forEach(m -> all.add(TablePart.whole(m)));
        return TargetCleaner.truncatable(plan, all).keySet();
    }

    @Test
    public void tablesTheCopyLoadsAreTruncatedTogether() {
        assertEquals(
                Set.of("PARENT", "CHILD"),
                truncated(plan(table("parent"), child("child", "parent"))));
    }

    @Test
    public void aTableThatAlsoHoldsThePortalsRowsIsNot() {
        MigrationPlan plan = plan(table("parent"), table("events"));
        TableMapping events = plan.table("EVENTS");
        events.targetFilter("id < 5");
        assertEquals(Set.of("PARENT"), truncated(plan));
        // None of this copy's rows are there yet; the portal's are
        events.targetRows(0);
        assertEquals(Set.of("PARENT"), truncated(plan));
        assertEquals(
                Set.of("PARENT"),
                TargetCleaner.truncatable(plan, List.of(TablePart.whole(plan.table("PARENT"))))
                        .keySet());
    }

    @Test
    public void aTableThatATableOutsideTheCopyRefersToIsNotNorAreItsParents() {
        assertEquals(
                Set.of("OTHER"),
                truncated(
                        plan(
                                table("parent"),
                                child("child", "parent"),
                                table("other"),
                                child("site_table", "child"))));
    }
}
