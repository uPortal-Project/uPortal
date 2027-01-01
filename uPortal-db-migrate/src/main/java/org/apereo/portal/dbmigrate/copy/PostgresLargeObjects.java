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
import java.util.List;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.types.ColumnType;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SQL for PostgreSQL large objects (MOD-I24): Hibernate 4 writes a {@code @Lob String} as a large
 * object and stores its OID, as digits, in a {@code text} column; {@code oid} columns hold the OID
 * directly.
 */
public final class PostgresLargeObjects {

    private static final int UNLINK_BATCH = 1000;

    private PostgresLargeObjects() {}

    /** The column value as an {@code oid} expression. */
    public static String oidExpression(ColumnType c, Dialect d) {
        String col = d.quote(c.column().name());
        return c.postgresOidText() ? "CAST(" + col + " AS oid)" : col;
    }

    /** A condition true for rows whose reference is NULL or points to an existing object. */
    public static String resolvableCondition(ColumnType c, Dialect d) {
        return d.quote(c.column().name())
                + " IS NULL OR EXISTS (SELECT 1 FROM pg_largeobject_metadata m WHERE m.oid = "
                + oidExpression(c, d)
                + ")";
    }

    /** Rows whose column references a large object that no longer exists. */
    public static String countDanglingSql(
            String qualifiedTable, ColumnType c, String filter, Dialect d) {
        return "SELECT count(*) FROM "
                + qualifiedTable
                + " WHERE NOT ("
                + resolvableCondition(c, d)
                + ")"
                + (filter == null ? "" : " AND " + filter);
    }

    /**
     * Rows of a plain {@code text} column whose value is the OID of an existing large object: the
     * column holds LOB references nobody declared, and copying it as text would lose the data.
     * Nested CASEs keep PostgreSQL from casting non-numeric text.
     */
    public static String countUndeclaredSql(String qualifiedTable, String column, Dialect d) {
        String col = d.quote(column);
        return "SELECT count(*) FROM "
                + qualifiedTable
                + " WHERE EXISTS (SELECT 1 FROM pg_largeobject_metadata m WHERE m.oid = CASE WHEN "
                + col
                + " ~ '^[0-9]{1,10}$' THEN CASE WHEN CAST("
                + col
                + " AS bigint) < 4294967296 THEN CAST(CAST("
                + col
                + " AS bigint) AS oid) END END)";
    }

    /**
     * Unlinks the large objects a column references, before its rows are deleted. Each unlinked
     * object holds a lock until its transaction ends, and the server has room for a few thousand
     * (max_locks_per_transaction), so every batch is a transaction of its own.
     *
     * @param condition the rows to unlink for, or null for the whole table
     */
    static void unlink(
            JdbcTemplate jdbc,
            TransactionTemplate tx,
            String qualifiedTable,
            ColumnType c,
            String condition,
            Dialect d,
            Runnable hold) {
        String oids =
                "SELECT "
                        + oidExpression(c, d)
                        + " FROM "
                        + qualifiedTable
                        + " WHERE "
                        + d.quote(c.column().name())
                        + " IS NOT NULL"
                        + (condition == null ? "" : " AND " + condition);
        TransactionTemplate batch = new TransactionTemplate(tx.getTransactionManager());
        batch.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        JdbcTemplate reader = new JdbcTemplate(jdbc.getDataSource());
        reader.setFetchSize(UNLINK_BATCH);
        List<Long> found = new ArrayList<>();
        // The transaction around the query is what makes PostgreSQL stream it
        tx.executeWithoutResult(
                status ->
                        stream(
                                reader,
                                oids,
                                oid -> {
                                    found.add(oid);
                                    if (found.size() == UNLINK_BATCH) {
                                        batch.executeWithoutResult(
                                                s -> {
                                                    hold.run();
                                                    unlink(jdbc, found);
                                                });
                                        found.clear();
                                    }
                                }));
        if (!found.isEmpty()) {
            batch.executeWithoutResult(
                    s -> {
                        hold.run();
                        unlink(jdbc, found);
                    });
        }
    }

    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "Table and column names come from the database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the condition holds only the tool's own filters and numbers. No row text or"
                            + " command-line text enters the SQL.")
    private static void stream(JdbcTemplate reader, String oids, LongConsumer each) {
        reader.query(oids, (RowCallbackHandler) rs -> each.accept(rs.getLong(1)));
    }

    /** Objects that no longer exist are passed over, so a clearing that stopped can go on. */
    private static void unlink(JdbcTemplate jdbc, List<Long> oids) {
        jdbc.query(
                "SELECT lo_unlink(m.oid) FROM pg_largeobject_metadata m WHERE m.oid = ANY"
                        + " (CAST(string_to_array(?, ',') AS oid[]))",
                rs -> {},
                oids.stream().map(String::valueOf).collect(Collectors.joining(",")));
    }

    public static long count(JdbcOperations jdbc, String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
