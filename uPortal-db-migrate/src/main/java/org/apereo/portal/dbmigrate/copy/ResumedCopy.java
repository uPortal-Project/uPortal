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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.plan.TablePart;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.apereo.portal.dbmigrate.schema.Names;
import org.apereo.portal.dbmigrate.types.ColumnType;
import org.apereo.portal.dbmigrate.verify.TableVerifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code --resume}: finds the parts that an earlier run already copied, and clears the ones it left
 * half-way. The databases themselves say how far that run came, so nothing has to survive it, and a
 * killed process or a lost server is no special case.
 *
 * <p>A part of a split table counts as copied when both sides have the same number of rows. A table
 * in one part has to have the same content too, because {@code dataInit} can leave as many rows as
 * the source has. The verification at the end of the run compares every row either way.
 */
public final class ResumedCopy {

    private final Map<String, List<TablePart>> remaining = new HashMap<>();
    private final Map<String, Long> keptRows = new HashMap<>();
    private long clearedRows;

    private ResumedCopy() {}

    public static ResumedCopy prepare(
            MigrationPlan plan,
            Map<String, List<TablePart>> parts,
            TableVerifier verifier,
            JdbcTemplate source,
            JdbcTemplate target,
            TransactionTemplate targetTx,
            Runnable hold) {
        ResumedCopy r = new ResumedCopy();
        Dialect sd = plan.source().dialect();
        Dialect td = plan.target().dialect();
        List<TablePart> clear = new ArrayList<>();
        Set<String> cleared = new HashSet<>();
        for (TableMapping m : plan.tables()) { // parents first
            boolean parentCleared = false;
            for (ForeignKey fk : m.target().foreignKeys()) {
                parentCleared |=
                        !m.deferredForeignKeys().contains(fk)
                                && cleared.contains(Names.key(fk.referencedTable()));
            }
            List<TablePart> todo = new ArrayList<>();
            long kept = 0;
            for (TablePart p : parts.get(m.key())) {
                long rows =
                        m.targetRows() == 0
                                ? 0
                                : count(
                                        target,
                                        td.qualify(m.target().name()),
                                        p.targetCondition(td));
                if (rows > 0
                        && !parentCleared
                        && isCopied(p, rows, verifier, source, target, sd, td)) {
                    kept += rows;
                    continue;
                }
                todo.add(p);
                if (rows > 0) {
                    clear.add(p);
                    cleared.add(m.target().key());
                }
            }
            r.remaining.put(m.key(), todo);
            r.keptRows.put(m.key(), kept);
        }
        r.clearedRows = TargetCleaner.clear(plan, clear, target, targetTx, hold);
        return r;
    }

    private static boolean isCopied(
            TablePart p,
            long targetRows,
            TableVerifier verifier,
            JdbcTemplate source,
            JdbcTemplate target,
            Dialect sd,
            Dialect td) {
        TableMapping m = p.table();
        // A clearing that was killed can have removed large objects and left their rows
        for (ColumnMapping c : m.columns()) {
            ColumnType type = c.pair().target();
            if (type.postgresLargeObject()
                    && PostgresLargeObjects.count(
                                    target,
                                    PostgresLargeObjects.countDanglingSql(
                                            td.qualify(m.target().name()),
                                            type,
                                            p.targetCondition(td),
                                            td))
                            > 0) {
                return false;
            }
        }
        long sourceRows =
                p.isWhole()
                        ? m.sourceRows()
                        : count(source, sd.qualify(m.source().name()), p.sourceCondition(sd));
        return sourceRows == targetRows && (!p.isWhole() || verifier.verify(p).matches());
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "Table and column names come from the database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the conditions are the tool's own filters and numbers. No row text or"
                            + " command-line text enters the SQL.")
    private static long count(JdbcTemplate jdbc, String qualifiedTable, String condition) {
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM "
                                + qualifiedTable
                                + (condition == null ? "" : " WHERE " + condition),
                        Long.class);
        return n == null ? 0 : n;
    }

    /** The parts still to copy, by table key; an empty list for a table that is complete. */
    public Map<String, List<TablePart>> remaining() {
        return remaining;
    }

    /** The rows of a table that an earlier run copied. */
    public long keptRows(TableMapping m) {
        return keptRows.getOrDefault(m.key(), 0L);
    }

    public long clearedRows() {
        return clearedRows;
    }
}
