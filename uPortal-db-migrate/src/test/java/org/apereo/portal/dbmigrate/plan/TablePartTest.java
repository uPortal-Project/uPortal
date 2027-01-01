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

import java.util.List;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

public class TablePartTest {

    private EmbeddedDatabase db;
    private JdbcTemplate jdbc;

    @BeforeEach
    public void setUp() {
        db =
                new EmbeddedDatabaseBuilder()
                        .generateUniqueName(true)
                        .setType(EmbeddedDatabaseType.HSQL)
                        .build();
        jdbc = new JdbcTemplate(db);
        jdbc.execute("CREATE TABLE T (ID BIGINT PRIMARY KEY)");
    }

    @AfterEach
    public void tearDown() {
        db.shutdown();
    }

    private List<TablePart> split(long partRows, long... keys) {
        for (long key : keys) {
            jdbc.update("INSERT INTO T VALUES (?)", key);
        }
        SchemaModel schema = SchemaReader.read(db, null);
        TableMapping t =
                new Planner(
                                SchemaProfile.load("5.17"),
                                SchemaProfile.load("5.17"),
                                org.apereo.portal.dbmigrate.rules.RuleSet.empty(),
                                List.of("T"))
                        .plan(schema, schema)
                        .table("T");
        t.sourceRows(keys.length);
        List<TablePart> parts = TablePart.split(t, partRows, schema.dialect(), jdbc);
        // Every row is in exactly one part, and so is every other key
        long rows = 0;
        for (TablePart p : parts) {
            String condition = p.sourceCondition(schema.dialect());
            assertEquals(condition, p.targetCondition(schema.dialect()));
            Long n =
                    jdbc.queryForObject(
                            "SELECT COUNT(*) FROM T"
                                    + (condition == null ? "" : " WHERE " + condition),
                            Long.class);
            assertTrue(n > 0, p + " is empty");
            rows += n;
        }
        assertEquals(keys.length, rows);
        return parts;
    }

    @Test
    public void aSmallTableStaysWhole() {
        assertTrue(split(3, 1, 2, 3).get(0).isWhole());
    }

    @Test
    public void gapsInTheKeysMakeNoEmptyParts() {
        List<TablePart> parts = split(2, 1, 2, 1_000_000, 1_000_001, 2_000_000);
        assertEquals("[T#1, T#2, T#3]", parts.toString());
        assertEquals(2, parts.get(2).number());
    }

    @Test
    public void keysAtBothEndsOfTheRangeOfALong() {
        assertEquals(3, split(2, Long.MIN_VALUE, 0, Long.MAX_VALUE - 1, Long.MAX_VALUE).size());
    }

    @Test
    public void scatteredKeysMakeALimitedNumberOfParts() {
        long[] keys = new long[1000];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = i * 1_000_000L;
        }
        int parts = split(100, keys).size();
        assertTrue(parts > 10 && parts <= 100, parts + " parts");
    }
}
