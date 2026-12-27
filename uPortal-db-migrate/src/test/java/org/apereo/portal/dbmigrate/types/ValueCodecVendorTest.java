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
package org.apereo.portal.dbmigrate.types;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;
import org.junit.Test;

/**
 * The vendor branches of {@link ValueCodec}'s read and write that HSQLDB cannot take: which JDBC
 * call each target column gets, with exactly the value the copy read. The servers themselves run
 * these paths in {@code CopyTypeProperties}.
 */
public class ValueCodecVendorTest {

    private static ColumnType type(Vendor v, int jdbc, String name, int size, Integer digits) {
        return ColumnType.classify(v, Column.of("DATA_COL", jdbc, name, size, digits), false);
    }

    private static final ColumnType ORACLE_CLOB = type(Vendor.ORACLE, Types.CLOB, "CLOB", -1, null);
    private static final ColumnType ORACLE_NCLOB =
            type(Vendor.ORACLE, Types.NCLOB, "NCLOB", -1, null);
    private static final ColumnType ORACLE_VARCHAR =
            type(Vendor.ORACLE, Types.VARCHAR, "VARCHAR2", 255, null);
    private static final ColumnType ORACLE_RAW =
            type(Vendor.ORACLE, Types.VARBINARY, "RAW", 64, null);
    private static final ColumnType ORACLE_DATE =
            type(Vendor.ORACLE, Types.TIMESTAMP, "DATE", 7, null);
    private static final ColumnType PG_TEXT =
            type(Vendor.POSTGRESQL, Types.VARCHAR, "text", Integer.MAX_VALUE, null);
    private static final ColumnType PG_OID_TEXT =
            ColumnType.classify(
                    Vendor.POSTGRESQL,
                    Column.of("EVENT_DATA", Types.VARCHAR, "text", Integer.MAX_VALUE, 0),
                    true);
    private static final ColumnType PG_OID = type(Vendor.POSTGRESQL, Types.BIGINT, "oid", 10, 0);
    private static final ColumnType PG_JSONB =
            type(Vendor.POSTGRESQL, Types.OTHER, "jsonb", Integer.MAX_VALUE, null);
    private static final ColumnType PG_BYTEA =
            type(Vendor.POSTGRESQL, Types.BINARY, "bytea", Integer.MAX_VALUE, null);
    private static final ColumnType SQLSERVER_TIME =
            type(Vendor.SQLSERVER, Types.TIME, "time", 16, 7);
    private static final ColumnType SQLSERVER_DATETIME =
            type(Vendor.SQLSERVER, Types.TIMESTAMP, "datetime", 23, 3);
    private static final ColumnType MARIADB_UUID =
            type(Vendor.MARIADB, Types.OTHER, "UUID", 36, null);
    private static final ColumnType MARIADB_LONGTEXT =
            type(Vendor.MARIADB, Types.LONGVARCHAR, "LONGTEXT", Integer.MAX_VALUE, null);

    private static List<Jdbc.Call> write(ColumnType c, Family logical, Object v)
            throws SQLException {
        List<Jdbc.Call> calls = new ArrayList<>();
        ValueCodec.write(Jdbc.recorder(calls), 3, c, logical, v);
        assertEquals(calls.toString(), 1, calls.size());
        assertEquals("parameter index", 3, calls.get(0).arg(0));
        return calls;
    }

    private static Jdbc.Call call(ColumnType c, Family logical, Object v) throws SQLException {
        return write(c, logical, v).get(0);
    }

    // ------------------------------------------------------------------ write

    /**
     * Oracle's driver converts a String or a character stream in chunks of 32,768 characters and
     * breaks a surrogate pair split between two chunks; the codec hands it the whole text as a
     * Clob.
     */
    @Test
    public void oracleLargeTextIsWrittenWholeAsAClob() throws SQLException {
        String split = "a".repeat(32_767) + "\uD83D\uDE00" + "b".repeat(40_000);
        Jdbc.Call clob = call(ORACLE_CLOB, Family.STRING, split);
        assertEquals("setClob", clob.method);
        assertEquals(split, clob.arg(1));
        assertEquals((long) split.length(), clob.arg(2));

        Jdbc.Call nclob = call(ORACLE_NCLOB, Family.STRING, split);
        assertEquals("setNClob", nclob.method);
        assertEquals(split, nclob.arg(1));
        assertEquals((long) split.length(), nclob.arg(2));

        // An empty Clob is refused by the driver; Oracle stores '' as NULL in any case
        Jdbc.Call empty = call(ORACLE_CLOB, Family.STRING, "");
        assertEquals("setString", empty.method);
        assertEquals("", empty.arg(1));

        Jdbc.Call varchar = call(ORACLE_VARCHAR, Family.STRING, "\uD83D\uDE00 x ");
        assertEquals("setString", varchar.method);
        assertEquals("\uD83D\uDE00 x ", varchar.arg(1));
    }

    @Test
    public void otherLargeTextIsStreamedWithItsLengthInUtf16Units() throws SQLException {
        String s = "\uD83D\uDE00\u00E9 ";
        Jdbc.Call c = call(MARIADB_LONGTEXT, Family.STRING, s);
        assertEquals("setString", c.method);
        ColumnType hsqldbClob = type(Vendor.HSQLDB, Types.CLOB, "CLOB", Integer.MAX_VALUE, null);
        Jdbc.Call stream = call(hsqldbClob, Family.STRING, s);
        assertEquals("setCharacterStream", stream.method);
        assertEquals(s, stream.arg(1));
        assertEquals(4, stream.arg(2));
    }

    @Test
    public void postgresLargeObjectTextIsWrittenAsUtf8Bytes() throws SQLException {
        String s = "{\"t\":\"\u00E9\uD83D\uDE00\"}";
        Jdbc.Call c = call(PG_OID_TEXT, Family.STRING, s);
        assertEquals("setBytes", c.method);
        assertArrayEquals(s.getBytes(StandardCharsets.UTF_8), (byte[]) c.arg(1));
        // @Lob String in an oid column (Notification): text in, bytes to lo_from_bytea
        assertEquals("setBytes", call(PG_OID, Family.STRING, s).method);
    }

    @Test
    public void nullIsBoundWithTheTargetColumnsType() throws SQLException {
        Jdbc.Call oid = call(PG_OID_TEXT, Family.STRING, null);
        assertEquals("setNull", oid.method);
        assertEquals(Types.BINARY, oid.arg(1));
        Jdbc.Call clob = call(ORACLE_CLOB, Family.STRING, null);
        assertEquals("setNull", clob.method);
        assertEquals(Types.CLOB, clob.arg(1));
        Jdbc.Call date = call(ORACLE_DATE, Family.DATE, null);
        assertEquals(Types.TIMESTAMP, date.arg(1));
    }

    @Test
    public void booleansIntoNumbersAreOneAndZero() throws SQLException {
        ColumnType number1 = type(Vendor.ORACLE, Types.NUMERIC, "NUMBER", 1, 0);
        Jdbc.Call t = call(number1, Family.BOOLEAN, true);
        assertEquals("setInt", t.method);
        assertEquals(1, t.arg(1));
        assertEquals(0, call(number1, Family.BOOLEAN, false).arg(1));
        ColumnType bool = type(Vendor.POSTGRESQL, Types.BIT, "bool", 1, null);
        Jdbc.Call b = call(bool, Family.BOOLEAN, false);
        assertEquals("setBoolean", b.method);
        assertEquals(false, b.arg(1));
    }

    @Test
    public void integersBeyondALongStayExact() throws SQLException {
        ColumnType number = type(Vendor.ORACLE, Types.NUMERIC, "NUMBER", 20, 0);
        BigDecimal big = new BigDecimal("18446744073709551615");
        Jdbc.Call c = call(number, Family.INTEGER, big);
        assertEquals("setBigDecimal", c.method);
        assertSame(big, c.arg(1));
        Jdbc.Call l = call(number, Family.INTEGER, Long.MIN_VALUE);
        assertEquals("setLong", l.method);
        assertEquals(Long.MIN_VALUE, l.arg(1));
        BigDecimal d = new BigDecimal("-0.0000000001");
        assertSame(d, call(number, Family.DECIMAL, d).arg(1));
        assertEquals("setDouble", call(PG_TEXT, Family.DOUBLE, -0.0).method);
    }

    @Test
    public void binaryValuesAreBoundWhole() throws SQLException {
        byte[] b = {0, (byte) 0xFF, 42};
        Jdbc.Call raw = call(ORACLE_RAW, Family.BINARY, b);
        assertEquals("setBytes", raw.method);
        assertArrayEquals(b, (byte[]) raw.arg(1));
        ColumnType blob = type(Vendor.ORACLE, Types.BLOB, "BLOB", -1, null);
        Jdbc.Call stream = call(blob, Family.BINARY, b);
        assertEquals("setBinaryStream", stream.method);
        assertArrayEquals(b, (byte[]) stream.arg(1));
        assertEquals(3, stream.arg(2));
        assertEquals("setBytes", call(PG_BYTEA, Family.BINARY, b).method);
    }

    @Test
    public void sqlServerTimeIsSentAsTextToKeepItsDigits() throws SQLException {
        LocalTime t = LocalTime.of(23, 59, 59, 999_999_900);
        Jdbc.Call c = call(SQLSERVER_TIME, Family.TIME, t);
        assertEquals("setString", c.method);
        // The text keeps every digit. LocalTime prints nine when the seventh is not zero; whether
        // SQL Server's time(7) takes nine digits is not covered by any server run yet
        assertEquals(t, LocalTime.parse((String) c.arg(1)));
        ColumnType pgTime = type(Vendor.POSTGRESQL, Types.TIME, "time", 15, 6);
        Jdbc.Call pg = call(pgTime, Family.TIME, t);
        assertEquals("setObject", pg.method);
        assertEquals(t, pg.arg(1));
    }

    @Test
    public void dateAndTimeOnlyValuesGoIntoDatetimeColumnsAsHibernateStoresThem()
            throws SQLException {
        Jdbc.Call date = call(ORACLE_DATE, Family.DATE, LocalDate.of(2026, 3, 8));
        assertEquals("setObject", date.method);
        assertEquals(LocalDateTime.of(2026, 3, 8, 0, 0), date.arg(1));
        Jdbc.Call time = call(SQLSERVER_DATETIME, Family.TIME, LocalTime.of(2, 30));
        assertEquals(LocalDateTime.of(1970, 1, 1, 2, 30), time.arg(1));
        ColumnType pgDate = type(Vendor.POSTGRESQL, Types.DATE, "date", 13, 0);
        assertEquals(
                LocalDate.of(1, 1, 1), call(pgDate, Family.DATE, LocalDate.of(1, 1, 1)).arg(1));
    }

    @Test
    public void typesWithoutAFamilyTakeTextOnPostgresOnly() throws SQLException {
        String uuid = "0f8fad5b-d9cb-469f-a165-70867728950e";
        Jdbc.Call pg = call(PG_JSONB, Family.OTHER, uuid);
        assertEquals("setObject", pg.method);
        assertEquals(uuid, pg.arg(1));
        assertEquals(Types.OTHER, pg.arg(2));
        Jdbc.Call maria = call(MARIADB_UUID, Family.OTHER, uuid);
        assertEquals("setObject", maria.method);
        assertEquals(2, maria.args.size());
        // A non-text value on PostgreSQL is bound as it is
        assertEquals(2, call(PG_JSONB, Family.OTHER, 7L).args.size());
    }

    // ------------------------------------------------------------------ read

    @Test
    public void postgresLargeObjectTextIsReadAsStrictUtf8() throws SQLException {
        String s = "\u00E9\uD83D\uDE00";
        assertEquals(
                s,
                ValueCodec.read(
                        Jdbc.row(s.getBytes(StandardCharsets.UTF_8)),
                        1,
                        PG_OID_TEXT,
                        Family.STRING));
        assertNull(ValueCodec.read(Jdbc.row(null), 1, PG_OID_TEXT, Family.STRING));
        try {
            ValueCodec.read(Jdbc.row(new byte[] {'a', (byte) 0xC3}), 1, PG_OID_TEXT, Family.STRING);
            fail("a broken large object must not be copied as replacement characters");
        } catch (SQLException e) {
            assertEquals("Large object in EVENT_DATA is not valid UTF-8 text", e.getMessage());
        }
        // Not a large object: the driver's string, as it is
        assertEquals("x", ValueCodec.read(Jdbc.row("x"), 1, PG_TEXT, Family.STRING));
    }

    @Test
    public void nullsReadAsNullInEveryFamily() throws SQLException {
        ColumnType number = type(Vendor.ORACLE, Types.NUMERIC, "NUMBER", 19, 0);
        ColumnType bigint = type(Vendor.POSTGRESQL, Types.BIGINT, "int8", 19, 0);
        Object[][] cases = {
            {number, Family.BOOLEAN},
            {number, Family.INTEGER},
            {bigint, Family.INTEGER},
            {bigint, Family.DECIMAL},
            {number, Family.DECIMAL},
            {PG_TEXT, Family.DOUBLE},
            {ORACLE_DATE, Family.DATE},
            {ORACLE_DATE, Family.TIME},
        };
        for (Object[] c : cases) {
            assertNull(
                    c[0] + " as " + c[1],
                    ValueCodec.read(Jdbc.row(null), 1, (ColumnType) c[0], (Family) c[1]));
        }
    }

    @Test
    public void wholeNumbersAreLongsUpToTheirLimitAndExactBeyond() throws SQLException {
        ColumnType number = type(Vendor.ORACLE, Types.NUMERIC, "NUMBER", 20, 0);
        BigDecimal max = BigDecimal.valueOf(Long.MAX_VALUE);
        BigDecimal min = BigDecimal.valueOf(Long.MIN_VALUE);
        assertEquals(Long.MAX_VALUE, ValueCodec.read(Jdbc.row(max), 1, number, Family.INTEGER));
        assertEquals(Long.MIN_VALUE, ValueCodec.read(Jdbc.row(min), 1, number, Family.INTEGER));
        BigDecimal above = max.add(BigDecimal.ONE);
        BigDecimal below = min.subtract(BigDecimal.ONE);
        assertEquals(above, ValueCodec.read(Jdbc.row(above), 1, number, Family.INTEGER));
        assertEquals(below, ValueCodec.read(Jdbc.row(below), 1, number, Family.INTEGER));
        // From an integer column into a decimal one: the same number, as a BigDecimal
        assertEquals(
                new BigDecimal("-42"),
                ValueCodec.read(Jdbc.row(new BigDecimal("-42")), 1, number, Family.DECIMAL));
        assertEquals(above, ValueCodec.read(Jdbc.row(above), 1, number, Family.DECIMAL));
    }

    @Test
    public void datetimeColumnsAreReadAsTheirDateOrTimePart() throws SQLException {
        LocalDateTime midnight = LocalDateTime.of(2026, 3, 8, 0, 0);
        assertEquals(
                LocalDate.of(2026, 3, 8),
                ValueCodec.read(Jdbc.row(midnight), 1, ORACLE_DATE, Family.DATE));
        assertEquals(
                LocalTime.of(2, 30),
                ValueCodec.read(
                        Jdbc.row(LocalDateTime.of(1970, 1, 1, 2, 30)),
                        1,
                        ORACLE_DATE,
                        Family.TIME));
    }

    @Test
    public void typesWithoutAFamilyAreReadAndVerifiedAsTheDriverGivesThem() throws SQLException {
        String uuid = "0f8fad5b-d9cb-469f-a165-70867728950e";
        assertEquals(uuid, ValueCodec.read(Jdbc.row(uuid), 1, PG_JSONB, Family.OTHER));
        ColumnPair p = ColumnPair.resolve(PG_JSONB, PG_JSONB, null);
        assertEquals(Family.OTHER, p.logical());
        assertArrayEquals(uuid.getBytes(StandardCharsets.US_ASCII), ValueCodec.normalize(uuid, p));
    }

    // ------------------------------------------------------------------ SQL and adapt

    @Test
    public void plainColumnsAreSelectedAndBoundAsThemselves() {
        Dialect pg = Dialect.forVendor(Vendor.POSTGRESQL, null, "public");
        assertEquals("\"DATA_COL\"", ValueCodec.selectExpression(PG_TEXT, pg));
        assertEquals("?", ValueCodec.placeholder(PG_TEXT));
        assertEquals("lo_get(CAST(\"DATA_COL\" AS oid))", ValueCodec.selectExpression(PG_OID, pg));
    }

    @Test
    public void emptyBinaryValuesBecomeNullOnOracleOnly() {
        ColumnPair toOracle = ColumnPair.resolve(PG_BYTEA, ORACLE_RAW, null);
        assertNull(ValueCodec.adapt(new byte[0], toOracle));
        byte[] one = {1};
        assertSame(one, ValueCodec.adapt(one, toOracle));
        byte[] empty = new byte[0];
        assertSame(empty, ValueCodec.adapt(empty, ColumnPair.resolve(ORACLE_RAW, PG_BYTEA, null)));
        assertNull(ValueCodec.adapt(null, toOracle));
    }

    @Test
    public void aTimeIntoSqlServerDatetimeIsOnItsGrid() {
        ColumnType pgTime = type(Vendor.POSTGRESQL, Types.TIME, "time", 15, 6);
        ColumnPair p = ColumnPair.resolve(pgTime, SQLSERVER_DATETIME, null);
        assertEquals(Family.TIME, p.logical());
        assertEquals(
                LocalTime.of(10, 0, 0, 997_000_000),
                ValueCodec.adapt(LocalTime.of(10, 0, 0, 995_000_000), p));
        // 23:59:59.999 is midnight on the grid; the date part is not kept
        assertEquals(
                LocalTime.MIDNIGHT, ValueCodec.adapt(LocalTime.of(23, 59, 59, 999_000_000), p));
    }

    @Test
    public void everyNotANumberIsTheSameAndInfinitiesDiffer() {
        ColumnType dbl = type(Vendor.POSTGRESQL, Types.DOUBLE, "float8", 17, 17);
        ColumnPair exact = ColumnPair.resolve(dbl, dbl, null);
        assertArrayEquals(
                ValueCodec.normalize(Double.NaN, exact),
                ValueCodec.normalize(Double.longBitsToDouble(0x7ff8000000000001L), exact));
        assertFalse(
                Arrays.equals(
                        ValueCodec.normalize(Double.POSITIVE_INFINITY, exact),
                        ValueCodec.normalize(Double.NEGATIVE_INFINITY, exact)));
        // Other pairs verify them by name
        ColumnPair p =
                ColumnPair.resolve(type(Vendor.ORACLE, Types.FLOAT, "FLOAT", 126, null), dbl, null);
        assertArrayEquals(
                "NaN".getBytes(StandardCharsets.US_ASCII), ValueCodec.normalize(Double.NaN, p));
        assertArrayEquals(
                "-Infinity".getBytes(StandardCharsets.US_ASCII),
                ValueCodec.normalize(Double.NEGATIVE_INFINITY, p));
        assertEquals("Infinity", ValueCodec.normalizeDouble(Double.POSITIVE_INFINITY));
    }
}
