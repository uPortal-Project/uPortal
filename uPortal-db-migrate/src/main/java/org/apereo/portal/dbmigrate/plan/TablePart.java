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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.Names;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;
import org.springframework.jdbc.core.JdbcOperations;

/**
 * The rows of one table that are copied, and verified, together: the whole table, or a range of its
 * numeric primary key. The ranges of a table touch each other and the outer ones are open, so every
 * row of either database is in exactly one part, whatever its key.
 */
public final class TablePart {

    /** Limits the parts of a table with few keys spread over a wide range. */
    private static final int PARTS_PER_EXPECTED = 8;

    private final TableMapping table;
    private final int number;
    private final ColumnMapping key;
    private final Long from;
    private final Long to;

    private TablePart(TableMapping table, int number, ColumnMapping key, Long from, Long to) {
        this.table = table;
        this.number = number;
        this.key = key;
        this.from = from;
        this.to = to;
    }

    public static TablePart whole(TableMapping table) {
        return new TablePart(table, 0, null, null, null);
    }

    /**
     * Splits a table with more than {@code partRows} rows by its primary key, when that is one
     * integer column copied as it is. A part spans at least {@code partRows} key values and starts
     * at an existing key, so gaps in the keys don't make empty parts. Finding the parts takes one
     * index lookup each.
     */
    public static List<TablePart> split(
            TableMapping m, long partRows, Dialect sourceDialect, JdbcOperations source) {
        ColumnMapping key = m.sourceRows() > partRows ? splitKey(m) : null;
        if (key == null) {
            return List.of(whole(m));
        }
        String column = sourceDialect.quote(key.source().name());
        String from = " FROM " + sourceDialect.qualify(m.source().name());
        String filter = m.sourceFilter() == null ? "" : "(" + m.sourceFilter() + ")";
        String where = filter.isEmpty() ? "" : " WHERE " + filter;
        Long min = key(source, "SELECT MIN(" + column + ")" + from + where);
        Long max = key(source, "SELECT MAX(" + column + ")" + from + where);
        if (min == null || max == null) {
            return List.of(whole(m));
        }
        long expected = m.sourceRows() / partRows + 1;
        BigInteger span = BigInteger.valueOf(max).subtract(BigInteger.valueOf(min));
        BigInteger width =
                span.divide(BigInteger.valueOf(expected * PARTS_PER_EXPECTED))
                        .max(BigInteger.valueOf(partRows));
        List<TablePart> parts = new ArrayList<>();
        Long start = null;
        long first = min;
        while (true) {
            BigInteger end = BigInteger.valueOf(first).add(width);
            Long next =
                    end.compareTo(BigInteger.valueOf(max)) > 0
                            ? null
                            : key(
                                    source,
                                    "SELECT MIN("
                                            + column
                                            + ")"
                                            + from
                                            + " WHERE "
                                            + column
                                            + " >= "
                                            + end
                                            + (filter.isEmpty() ? "" : " AND " + filter));
            parts.add(new TablePart(m, parts.size(), key, start, next));
            if (next == null) {
                return parts;
            }
            start = next;
            first = next;
        }
    }

    private static ColumnMapping splitKey(TableMapping m) {
        List<String> pk = m.source().primaryKey();
        List<String> targetPk = m.target().primaryKey();
        if (pk.size() != 1 || targetPk.size() != 1 || !m.addedRows().isEmpty()) {
            return null;
        }
        for (ColumnMapping c : m.sourcedColumns()) {
            if (c.source().key().equals(Names.key(pk.get(0)))
                    && c.target().key().equals(Names.key(targetPk.get(0)))
                    && c.transform() == null
                    && c.pair().logical() == Family.INTEGER) {
                return c;
            }
        }
        return null;
    }

    /** A key value; null when there is none, or when a long can't hold it. */
    @SuppressFBWarnings(
            value = "SQL_INJECTION_SPRING_JDBC",
            justification =
                    "Table and column names come from the database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the other values are numbers. No row text or"
                            + " command-line text enters the SQL.")
    private static Long key(JdbcOperations source, String sql) {
        BigDecimal v = source.queryForObject(sql, BigDecimal.class);
        return v == null || v.toBigInteger().bitLength() > 63 ? null : v.longValue();
    }

    public TableMapping table() {
        return table;
    }

    /** Its place among the parts of the table, from 0. */
    public int number() {
        return number;
    }

    public boolean isWhole() {
        return key == null || (from == null && to == null);
    }

    /** Names the part's step and log lines: the table's key, with a number when it is split. */
    public String name() {
        return isWhole() ? table.key() : table.key() + "#" + (number + 1);
    }

    /** The WHERE condition on the source: the table's own filter and the key range; or null. */
    public String sourceCondition(Dialect d) {
        return and(table.sourceFilter(), isWhole() ? null : range(d.quote(key.source().name())));
    }

    /** The WHERE condition on the target, likewise. */
    public String targetCondition(Dialect d) {
        return and(table.targetFilter(), isWhole() ? null : range(d.quote(key.target().name())));
    }

    private static String and(String filter, String range) {
        if (filter == null) {
            return range;
        }
        return range == null ? filter : "(" + filter + ") AND " + range;
    }

    private String range(String column) {
        List<String> conditions = new ArrayList<>();
        if (from != null) {
            conditions.add(column + " >= " + from);
        }
        if (to != null) {
            conditions.add(column + " < " + to);
        }
        return String.join(" AND ", conditions);
    }

    @Override
    public String toString() {
        return name();
    }
}
