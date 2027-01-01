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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.Names;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.types.ColumnType;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;

/**
 * Checks, before anything is written, that every source text value fits the characters its target
 * column can hold (MOD-I202). A SQL Server {@code varchar} on a collation that isn't UTF-8 keeps
 * one code page (windows-1252 by default, MOD-I201), a MySQL/MariaDB column has a character set of
 * its own ({@code latin1} is windows-1252; {@code utf8mb3} can't hold emoji), and a PostgreSQL or
 * Oracle database has one for all its columns. A character the target can't hold is stored as '?'
 * or refused, which verification only finds after the whole copy. A plan error names the target
 * column, its encoding, the number of source rows that don't fit, and the key and the first
 * unencodable character of one of them. The last of these errors also says what to do.
 *
 * <p>A source that stores UTF-16 ({@link TextEncoding#UTF16}) can hold a string with an unpaired
 * surrogate, which a UTF-8 target can't store. Such values get a plan warning, not an error, with
 * the number of rows and the key of one of them; verification reports each changed row.
 *
 * <p>Not covered, so still found by verification: PostgreSQL text columns that hold large object
 * OIDs (the text is in the large object), and columns copied through a transform.
 */
public final class TargetCodePageChecks {

    /** The encoding of a column, or null when it holds every character. */
    public interface Encodings {
        TextEncoding of(String table, Column column);
    }

    private TargetCodePageChecks() {}

    /** Adds a plan error for every target text column that source values don't fit. */
    public static void check(MigrationPlan plan, JdbcOperations source, JdbcOperations target) {
        List<String> unknown = new ArrayList<>();
        Encodings targetEncodings = read(plan.target(), target, unknown);
        Encodings sourceEncodings = read(plan.source(), source, new ArrayList<>());
        for (String u : new LinkedHashSet<>(unknown)) {
            plan.warn(
                    "Target character set "
                            + u
                            + " is not one the plan knows; its text columns are not checked"
                            + " (verification still compares every value)");
        }
        check(plan, source, targetEncodings, sourceEncodings);
    }

    /** {@link #check(MigrationPlan, JdbcOperations, JdbcOperations)} with the encodings given. */
    public static void check(
            MigrationPlan plan,
            JdbcOperations source,
            Encodings targetEncodings,
            Encodings sourceEncodings) {
        List<String> misfits = new ArrayList<>();
        for (TableMapping m : plan.tables()) {
            List<Probe> probes = new ArrayList<>();
            for (ColumnMapping cm : m.columns()) {
                if (cm.source() == null || cm.transform() != null) {
                    continue;
                }
                ColumnType st = cm.pair().source();
                if (cm.pair().logical() != Family.STRING
                        || st.postgresLargeObject()
                        || st.postgresOidText()) {
                    continue;
                }
                TextEncoding te = targetEncodings.of(m.target().name(), cm.target());
                TextEncoding se = sourceEncodings.of(m.source().name(), cm.source());
                if (te == null || te.isUnicode()) {
                    if (se == TextEncoding.UTF16 && te != TextEncoding.UTF16) {
                        probes.add(new Probe(cm, null, TextEncoding::firstUnpairedSurrogate));
                    }
                    continue;
                }
                if (se != null && se.name().equals(te.name())) {
                    continue; // the source column holds the same characters
                }
                probes.add(new Probe(cm, te, te::firstUnencodable));
            }
            if (probes.isEmpty()) {
                continue;
            }
            scan(plan.source().dialect(), source, m, probes);
            for (Probe p : probes) {
                if (p.rows > 0) {
                    report(plan, m, p, misfits);
                }
            }
        }
        if (!misfits.isEmpty()) {
            int last = misfits.size() - 1;
            misfits.set(last, misfits.get(last) + ". " + advice(plan.target().vendor()));
            misfits.forEach(plan::error);
        }
    }

    /** What to do about text that the target can't hold. */
    static String advice(Vendor target) {
        String advice =
                "To copy this data, replace those characters in the source and copy again, or copy"
                        + " to a database with a Unicode character set";
        return target == Vendor.SQLSERVER
                ? advice
                        + ", such as PostgreSQL, MySQL, MariaDB or Oracle with UTF-8. uPortal's own"
                        + " columns are nvarchar on SQL Server, but a portlet's can be varchar"
                : advice;
    }

    private static void report(MigrationPlan plan, TableMapping m, Probe p, List<String> misfits) {
        String sourceColumn = m.source().name() + "." + p.column.source().name();
        String targetColumn = m.target().name() + "." + p.column.target().name();
        if (p.encoding == null) {
            plan.warn(
                    p.rows
                            + " source rows of "
                            + sourceColumn
                            + " have an unpaired UTF-16 surrogate, which "
                            + plan.target().vendor().displayName()
                            + " can't store in "
                            + targetColumn
                            + ": its driver writes a replacement character or refuses the row, and"
                            + " verification reports the row as MISMATCH. Fix them in the source,"
                            + " then copy; "
                            + p.example);
        } else {
            misfits.add(
                    "Target column "
                            + targetColumn
                            + " holds "
                            + p.encoding.name()
                            + " only, but "
                            + p.rows
                            + " source rows of "
                            + sourceColumn
                            + " have other characters: "
                            + p.example);
        }
    }

    // ------------------------------------------------------------------ the source values

    /**
     * One source column to look at: for characters a code page target can't hold ({@code encoding}
     * set, a plan error), or for unpaired surrogates ({@code encoding} null, a warning).
     */
    private static final class Probe {
        final ColumnMapping column;
        final TextEncoding encoding;
        final ToIntFunction<String> firstBad;
        long rows;
        String example;

        Probe(ColumnMapping column, TextEncoding encoding, ToIntFunction<String> firstBad) {
            this.column = column;
            this.encoding = encoding;
            this.firstBad = firstBad;
        }
    }

    /** Reads the table once, for all its probed columns, in key order. */
    private static void scan(
            Dialect sd, JdbcOperations source, TableMapping m, List<Probe> probes) {
        List<String> key = m.source().primaryKey();
        List<String> selected = new ArrayList<>();
        for (String k : key) {
            selected.add(sd.quote(k));
        }
        List<String> notNull = new ArrayList<>();
        for (Probe p : probes) {
            String col = sd.quote(p.column.source().name());
            selected.add(col);
            notNull.add(col + " IS NOT NULL");
        }
        String sql =
                "SELECT "
                        + String.join(", ", selected)
                        + " FROM "
                        + sd.qualify(m.source().name())
                        + " WHERE ("
                        + String.join(" OR ", notNull)
                        + ")"
                        + (m.sourceFilter() == null ? "" : " AND (" + m.sourceFilter() + ")")
                        // Each example is the offending row with the lowest key. By position:
                        // a key column that is also probed is selected twice, and Oracle
                        // refuses to order by that name (ORA-00960).
                        + (key.isEmpty() ? "" : " ORDER BY " + positions(key.size()));
        source.execute(
                (ConnectionCallback<Void>)
                        c -> {
                            read(c, sd, sql, key, probes);
                            return null;
                        });
    }

    /** "1, 2, ..., n", the select list positions of the key columns. */
    private static String positions(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            out.add(Integer.toString(i));
        }
        return String.join(", ", out);
    }

    @SuppressFBWarnings(
            value = "SECSQLIJDBC",
            justification =
                    "Table and column names come from the source database's own metadata, quoted by"
                            + " Dialect.quote and Dialect.qualify; the only other condition is the"
                            + " plan's large-object filter, which the tool builds from those names."
                            + " No row value or command-line text enters it.")
    private static void read(
            Connection c, Dialect sd, String sql, List<String> key, List<Probe> probes)
            throws SQLException {
        // PostgreSQL streams only inside a transaction
        boolean autoCommit = c.getAutoCommit();
        if (autoCommit) {
            c.setAutoCommit(false);
        }
        try (PreparedStatement ps =
                c.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            ps.setFetchSize(sd.streamingFetchSize(1000));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    // The key first: SQL Server's adaptive buffering reads a row's columns in
                    // order, and may refuse a column before one it has streamed
                    List<String> keyValues = new ArrayList<>();
                    for (int k = 1; k <= key.size(); k++) {
                        keyValues.add(String.valueOf(rs.getObject(k)));
                    }
                    for (int i = 0; i < probes.size(); i++) {
                        Probe p = probes.get(i);
                        String value = rs.getString(key.size() + 1 + i);
                        int cp = value == null ? -1 : p.firstBad.applyAsInt(value);
                        if (cp < 0) {
                            continue;
                        }
                        p.rows++;
                        if (p.example == null) {
                            p.example = example(key, keyValues, cp);
                        }
                    }
                }
            }
        } finally {
            if (autoCommit) {
                c.rollback();
                c.setAutoCommit(true);
            }
        }
    }

    private static String example(List<String> key, List<String> values, int codePoint) {
        String character = String.format(Locale.ROOT, "U+%04X", codePoint);
        if (key.isEmpty()) {
            return "the first has " + character;
        }
        return "the one with "
                + String.join(", ", key)
                + " = "
                + String.join(", ", values)
                + " has "
                + character;
    }

    // ------------------------------------------------------------------ the encodings

    /**
     * The encodings of a schema's text columns, from the database's catalog. Character sets with no
     * known mapping are added to {@code unknown} and treated as Unicode.
     */
    static Encodings read(SchemaModel model, JdbcOperations jdbc, List<String> unknown) {
        Dialect d = model.dialect();
        switch (model.vendor()) {
            case SQLSERVER:
                Map<String, TextEncoding> sqlServer = new HashMap<>();
                jdbc.query(
                        "SELECT t.name, c.name, c.collation_name,"
                                + " CAST(COLLATIONPROPERTY(c.collation_name, 'CodePage') AS int)"
                                + " FROM sys.columns c"
                                + " JOIN sys.tables t ON t.object_id = c.object_id"
                                + " JOIN sys.schemas s ON s.schema_id = t.schema_id"
                                + " WHERE s.name = ? AND c.collation_name IS NOT NULL"
                                + " AND TYPE_NAME(c.system_type_id) IN ('char', 'varchar', 'text')",
                        rs -> {
                            int codePage = rs.getInt(4);
                            TextEncoding e = TextEncoding.forSqlServerCodePage(codePage);
                            if (e == null) {
                                unknown.add(rs.getString(3) + " (code page " + codePage + ")");
                            } else if (!e.isUnicode()) {
                                sqlServer.put(columnKey(rs.getString(1), rs.getString(2)), e);
                            }
                        },
                        d.schema());
                return (table, column) ->
                        column.typeName() != null
                                        && column.typeName()
                                                .toLowerCase(Locale.ROOT)
                                                .startsWith("n")
                                ? TextEncoding.UTF16
                                : sqlServer.get(columnKey(table, column.name()));
            case MYSQL:
            case MARIADB:
                Map<String, TextEncoding> mysql = new HashMap<>();
                jdbc.query(
                        "SELECT TABLE_NAME, COLUMN_NAME, CHARACTER_SET_NAME"
                                + " FROM information_schema.COLUMNS"
                                + " WHERE TABLE_SCHEMA = ? AND CHARACTER_SET_NAME IS NOT NULL",
                        rs -> {
                            String cs = rs.getString(3);
                            TextEncoding e = TextEncoding.forMySql(cs);
                            if (e == null) {
                                unknown.add(cs);
                            } else if (!e.isUnicode()) {
                                mysql.put(columnKey(rs.getString(1), rs.getString(2)), e);
                            }
                        },
                        d.catalog());
                return (table, column) -> mysql.get(columnKey(table, column.name()));
            case POSTGRESQL:
                String pg =
                        jdbc.queryForObject(
                                "SELECT pg_encoding_to_char(encoding) FROM pg_database"
                                        + " WHERE datname = current_database()",
                                String.class);
                TextEncoding database =
                        pg == null
                                ? TextEncoding.UNICODE
                                : known(TextEncoding.forPostgres(pg), pg, unknown);
                return (table, column) -> database;
            case ORACLE:
                Map<String, String> nls = new HashMap<>();
                jdbc.query(
                        "SELECT parameter, value FROM nls_database_parameters"
                                + " WHERE parameter IN ('NLS_CHARACTERSET', 'NLS_NCHAR_CHARACTERSET')",
                        rs -> {
                            nls.put(rs.getString(1), rs.getString(2));
                        });
                String cs = nls.getOrDefault("NLS_CHARACTERSET", "AL32UTF8");
                String ncs = nls.getOrDefault("NLS_NCHAR_CHARACTERSET", "AL16UTF16");
                TextEncoding chars = known(TextEncoding.forOracle(cs), cs, unknown);
                TextEncoding nchars = known(TextEncoding.forOracle(ncs), ncs, unknown);
                return (table, column) ->
                        column.typeName() != null
                                        && column.typeName()
                                                .toUpperCase(Locale.ROOT)
                                                .startsWith("N")
                                ? nchars
                                : chars;
            case HSQLDB:
                return (table, column) -> TextEncoding.UTF16;
            default:
                return (table, column) -> null;
        }
    }

    private static TextEncoding known(TextEncoding e, String name, List<String> unknown) {
        if (e == null) {
            unknown.add(name);
            return TextEncoding.UNICODE;
        }
        return e;
    }

    private static String columnKey(String table, String column) {
        return Names.key(table) + "." + Names.key(column);
    }
}
