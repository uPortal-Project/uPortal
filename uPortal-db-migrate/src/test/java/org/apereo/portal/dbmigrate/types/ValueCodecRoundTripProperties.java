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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.RandomDistribution;
import net.jqwik.api.Tuple;
import net.jqwik.api.lifecycle.AddLifecycleHook;
import net.jqwik.api.lifecycle.AfterContainer;
import net.jqwik.api.lifecycle.BeforeContainer;
import org.apereo.portal.dbmigrate.PropertySettings;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;

/**
 * A value goes through the copy the way {@code TableCopier} moves it: stored in a source column,
 * read with {@link ValueCodec#read}, converted with {@link ValueCodec#adapt}, written with {@link
 * ValueCodec#write} into the target column, and read back. For every pair of column types below (in
 * an in-memory HSQLDB database), the target then holds the source value exactly, or as the pair
 * documents it (fractional seconds truncated to the lower precision, CHAR padding), and the
 * verification ({@link ValueCodec#normalize}) gives both sides the same bytes.
 *
 * <p>The awkward values come first in each generator: NULL, empty strings and binaries, trailing
 * spaces, characters outside the BMP, integers at the limits of a long and of NUMERIC(19,0),
 * DECIMAL(38,10) at full precision, negative zero and the extreme doubles, the first Gregorian day
 * and the last day of 9999, and local times inside the daylight-saving gap and overlap of the JVM's
 * zone (America/New_York in the build). The vendors' own types run in {@code CopyTypeProperties}.
 */
@AddLifecycleHook(PropertySettings.class)
class ValueCodecRoundTripProperties {

    private static Connection db;

    /**
     * The first Gregorian day. HSQLDB's driver converts a {@code LocalDate} before it through the
     * Julian calendar, and each write moves such a date by the calendars' difference (ten days in
     * 1582). {@link #aDateBeforeTheGregorianCalendarIsReportedNotCopiedSilently} covers them.
     */
    static final LocalDate GREGORIAN = LocalDate.of(1582, 10, 15);

    /** A source column, a target column, and what the target keeps of a source value. */
    static final class Pair {
        final String name;
        final String sourceDdl;
        final ColumnType source;
        final String targetDdl;
        final ColumnType target;
        final UnaryOperator<Object> kept;
        final Arbitrary<Object> values;
        final ColumnPair pair;

        Pair(
                String name,
                String sourceDdl,
                ColumnType source,
                String targetDdl,
                ColumnType target,
                UnaryOperator<Object> kept,
                Arbitrary<?> values) {
            this.name = name;
            this.sourceDdl = sourceDdl;
            this.source = source;
            this.targetDdl = targetDdl;
            this.target = target;
            this.kept = kept;
            this.values = values.map(v -> (Object) v).injectNull(0.05);
            this.pair = ColumnPair.resolve(source, target, null);
        }

        @Override
        public String toString() {
            return name + " (" + pair + ")";
        }
    }

    private static ColumnType hsqldb(int jdbc, String typeName, int size, Integer digits) {
        return ColumnType.classify(
                Vendor.HSQLDB, Column.of("C", jdbc, typeName, size, digits), false);
    }

    private static final Map<String, Pair> PAIRS = new LinkedHashMap<>();

    private static void add(
            String name,
            String sourceDdl,
            ColumnType source,
            String targetDdl,
            ColumnType target,
            UnaryOperator<Object> kept,
            Arbitrary<?> values) {
        PAIRS.put(name, new Pair(name, sourceDdl, source, targetDdl, target, kept, values));
    }

    static {
        ColumnType bool = hsqldb(Types.BOOLEAN, "BOOLEAN", 0, null);
        ColumnType smallint = hsqldb(Types.SMALLINT, "SMALLINT", 5, 0);
        ColumnType number1 = hsqldb(Types.NUMERIC, "NUMERIC", 1, 0);
        ColumnType bigint = hsqldb(Types.BIGINT, "BIGINT", 19, 0);
        ColumnType number19 = hsqldb(Types.NUMERIC, "NUMERIC", 19, 0);
        ColumnType decimal = hsqldb(Types.DECIMAL, "DECIMAL", 38, 10);
        ColumnType dbl = hsqldb(Types.DOUBLE, "DOUBLE", 64, null);
        ColumnType char10 = hsqldb(Types.CHAR, "CHARACTER", 10, null);
        ColumnType varchar10 = hsqldb(Types.VARCHAR, "VARCHAR", 10, null);
        ColumnType varchar = hsqldb(Types.VARCHAR, "VARCHAR", 100, null);
        ColumnType clob = hsqldb(Types.CLOB, "CLOB", 1 << 20, null);
        ColumnType varbinary = hsqldb(Types.VARBINARY, "VARBINARY", 64, null);
        ColumnType blob = hsqldb(Types.BLOB, "BLOB", 1 << 20, null);
        ColumnType date = hsqldb(Types.DATE, "DATE", 10, null);
        ColumnType time6 = hsqldb(Types.TIME, "TIME", 15, 6);
        ColumnType time0 = hsqldb(Types.TIME, "TIME", 8, 0);
        ColumnType ts9 = hsqldb(Types.TIMESTAMP, "TIMESTAMP", 29, 9);
        ColumnType ts6 = hsqldb(Types.TIMESTAMP, "TIMESTAMP", 26, 6);
        ColumnType ts3 = hsqldb(Types.TIMESTAMP, "TIMESTAMP", 23, 3);
        ColumnType ts0 = hsqldb(Types.TIMESTAMP, "TIMESTAMP", 19, 0);
        ColumnType tz6 = hsqldb(Types.TIMESTAMP_WITH_TIMEZONE, "TIMESTAMP WITH TIME ZONE", 32, 6);
        ColumnType tz3 = hsqldb(Types.TIMESTAMP_WITH_TIMEZONE, "TIMESTAMP WITH TIME ZONE", 29, 3);
        // Oracle's DATE (a date and time to the second) is what 5.17 stores date-only and
        // time-only values in there; HSQLDB's TIMESTAMP(0) holds the same
        ColumnType oracleDate =
                ColumnType.classify(
                        Vendor.ORACLE, Column.of("C", Types.TIMESTAMP, "DATE", 7, null), false);

        add("boolean", "BOOLEAN", bool, "BOOLEAN", bool, v -> v, Arbitraries.of(true, false));
        add(
                "boolean into a number",
                "BOOLEAN",
                bool,
                "SMALLINT",
                smallint,
                v -> v,
                Arbitraries.of(true, false));
        add(
                "NUMERIC(1) into boolean",
                "NUMERIC(1)",
                number1,
                "BOOLEAN",
                bool,
                v -> v,
                Arbitraries.of(0, 1));
        add("bigint", "BIGINT", bigint, "BIGINT", bigint, v -> v, longs());
        add("bigint into NUMERIC(19)", "BIGINT", bigint, "NUMERIC(19)", number19, v -> v, longs());
        add(
                "NUMERIC(19) beyond a long",
                "NUMERIC(19)",
                number19,
                "NUMERIC(19)",
                number19,
                v -> v,
                number19s());
        add(
                "bigint into DECIMAL(38,10)",
                "BIGINT",
                bigint,
                "DECIMAL(38,10)",
                decimal,
                v -> v,
                longs());
        add(
                "DECIMAL(38,10)",
                "DECIMAL(38,10)",
                decimal,
                "DECIMAL(38,10)",
                decimal,
                v -> v,
                decimals());
        add("double", "DOUBLE", dbl, "DOUBLE", dbl, v -> v, doubles());
        add(
                "CHAR(10) into VARCHAR(10)",
                "CHAR(10)",
                char10,
                "VARCHAR(10)",
                varchar10,
                v -> pad((String) v, 10),
                texts(10));
        add(
                "VARCHAR(10) into CHAR(10)",
                "VARCHAR(10)",
                varchar10,
                "CHAR(10)",
                char10,
                v -> pad((String) v, 10),
                texts(10));
        add("varchar", "VARCHAR(100)", varchar, "VARCHAR(100)", varchar, v -> v, texts(100));
        add("varchar into CLOB", "VARCHAR(100)", varchar, "CLOB", clob, v -> v, texts(100));
        add("CLOB", "CLOB", clob, "CLOB", clob, v -> v, texts(5000));
        add("varbinary", "VARBINARY(64)", varbinary, "VARBINARY(64)", varbinary, v -> v, bytes(64));
        add("varbinary into BLOB", "VARBINARY(64)", varbinary, "BLOB", blob, v -> v, bytes(64));
        add("BLOB", "BLOB", blob, "BLOB", blob, v -> v, bytes(20_000));
        add("date", "DATE", date, "DATE", date, v -> v, dates());
        add(
                "date into a datetime column",
                "DATE",
                date,
                "TIMESTAMP(0)",
                oracleDate,
                v -> v,
                dates());
        add(
                "datetime column into a date",
                "TIMESTAMP(0)",
                oracleDate,
                "DATE",
                date,
                v -> v,
                timestamps().map(t -> t.toLocalDate().atStartOfDay()));
        add(
                "time",
                "TIME(6)",
                time6,
                "TIME(6)",
                time6,
                v -> v,
                times().map(t -> t.truncatedTo(ChronoUnit.MICROS)));
        add(
                "time into TIME(0)",
                "TIME(6)",
                time6,
                "TIME(0)",
                time0,
                v -> ((LocalTime) v).truncatedTo(ChronoUnit.SECONDS),
                times().map(t -> t.truncatedTo(ChronoUnit.MICROS)));
        add(
                "time into a datetime column",
                "TIME(0)",
                time0,
                "TIMESTAMP(0)",
                oracleDate,
                v -> v,
                times().map(t -> t.truncatedTo(ChronoUnit.SECONDS)));
        add(
                "TIMESTAMP(9) into TIMESTAMP(6)",
                "TIMESTAMP(9)",
                ts9,
                "TIMESTAMP(6)",
                ts6,
                v -> ((LocalDateTime) v).truncatedTo(ChronoUnit.MICROS),
                timestamps());
        add(
                "TIMESTAMP(6) into TIMESTAMP(0)",
                "TIMESTAMP(6)",
                ts6,
                "TIMESTAMP(0)",
                ts0,
                v -> ((LocalDateTime) v).truncatedTo(ChronoUnit.SECONDS),
                timestamps().map(t -> t.truncatedTo(ChronoUnit.MICROS)));
        add(
                "TIMESTAMP(3) into TIMESTAMP(9)",
                "TIMESTAMP(3)",
                ts3,
                "TIMESTAMP(9)",
                ts9,
                v -> v,
                timestamps().map(t -> t.truncatedTo(ChronoUnit.MILLIS)));
        add(
                "timestamp with time zone",
                "TIMESTAMP(6) WITH TIME ZONE",
                tz6,
                "TIMESTAMP(3) WITH TIME ZONE",
                tz3,
                v -> ((OffsetDateTime) v).truncatedTo(ChronoUnit.MILLIS),
                zoned());
    }

    // ------------------------------------------------------------------ values

    static Arbitrary<Long> longs() {
        return Arbitraries.longs()
                .edgeCases(c -> c.add(Long.MIN_VALUE, Long.MAX_VALUE, 0L, -1L, 1L));
    }

    /** NUMERIC(19): beyond a long on both sides, and across 2^63. */
    static Arbitrary<BigDecimal> number19s() {
        BigInteger limit = BigInteger.TEN.pow(19).subtract(BigInteger.ONE);
        BigInteger two63 = BigInteger.ONE.shiftLeft(63);
        return Arbitraries.bigIntegers()
                .between(limit.negate(), limit)
                .withDistribution(RandomDistribution.uniform())
                .edgeCases(
                        c ->
                                c.add(
                                        limit,
                                        limit.negate(),
                                        two63,
                                        two63.negate(),
                                        two63.subtract(BigInteger.ONE),
                                        two63.negate().subtract(BigInteger.ONE)))
                .map(BigDecimal::new);
    }

    /** DECIMAL(38,10): 28 integer and 10 fraction digits. */
    static Arbitrary<BigDecimal> decimals() {
        BigInteger limit = BigInteger.TEN.pow(38).subtract(BigInteger.ONE);
        return Arbitraries.bigIntegers()
                .between(limit.negate(), limit)
                .withDistribution(RandomDistribution.uniform())
                .edgeCases(c -> c.add(limit, limit.negate(), BigInteger.ONE))
                .map(u -> new BigDecimal(u, 10));
    }

    static Arbitrary<Double> doubles() {
        return Arbitraries.doubles()
                .ofScale(1074)
                .edgeCases(
                        c ->
                                c.add(
                                        -0.0,
                                        Double.MIN_VALUE,
                                        -Double.MIN_VALUE,
                                        Double.MAX_VALUE,
                                        -Double.MAX_VALUE,
                                        0.1 + 0.2,
                                        1e-300));
    }

    /**
     * Text of at most {@code max} UTF-16 units (HSQLDB counts lengths in them): ASCII, spaces,
     * Latin-1, CJK and characters outside the BMP.
     */
    static Arbitrary<String> texts(int max) {
        Arbitrary<String> unit =
                Arbitraries.frequencyOf(
                        Tuple.of(6, Arbitraries.chars().range(' ', '~').map(String::valueOf)),
                        Tuple.of(2, Arbitraries.of(" ")),
                        Tuple.of(
                                2,
                                Arbitraries.chars().range('\u00A0', '\u00FF').map(String::valueOf)),
                        Tuple.of(
                                1,
                                Arbitraries.chars().range('\u4E00', '\u4FFF').map(String::valueOf)),
                        Tuple.of(
                                1,
                                Arbitraries.integers()
                                        .between(0x1F300, 0x1FAFF)
                                        .map(Character::toString)));
        return unit.list()
                .ofMaxSize(max)
                .map(l -> String.join("", l))
                .filter(s -> s.length() <= max)
                .edgeCases(
                        c ->
                                c.add(
                                        "",
                                        " ",
                                        "a ",
                                        " a",
                                        "\uD83D\uDE00",
                                        // HSQLDB keeps an unpaired surrogate as it is
                                        "\uD800",
                                        "a\uDE00 ",
                                        "e\u0301",
                                        "\u00a0"));
    }

    static Arbitrary<byte[]> bytes(int max) {
        return Arbitraries.bytes()
                .array(byte[].class)
                .ofMaxSize(max)
                .edgeCases(c -> c.add(new byte[0], new byte[] {0}, new byte[] {(byte) 0xFF}));
    }

    static Arbitrary<LocalDate> dates() {
        return Arbitraries.longs()
                .between(GREGORIAN.toEpochDay(), LocalDate.of(9999, 12, 31).toEpochDay())
                .withDistribution(RandomDistribution.uniform())
                .map(LocalDate::ofEpochDay)
                .edgeCases(
                        c ->
                                c.add(
                                        GREGORIAN,
                                        LocalDate.of(9999, 12, 31),
                                        LocalDate.of(1970, 1, 1),
                                        LocalDate.of(2000, 2, 29)));
    }

    static Arbitrary<LocalTime> times() {
        return Arbitraries.longs()
                .between(0, LocalTime.MAX.toNanoOfDay())
                .withDistribution(RandomDistribution.uniform())
                .map(LocalTime::ofNanoOfDay)
                .edgeCases(
                        c ->
                                c.add(
                                        LocalTime.MIDNIGHT,
                                        LocalTime.MAX,
                                        LocalTime.of(23, 59, 59, 999_000_000),
                                        LocalTime.of(2, 30)));
    }

    /** Year 1 to 9999 to the nanosecond, with the New York daylight-saving gap and overlap. */
    static Arbitrary<LocalDateTime> timestamps() {
        return Combinators.combine(dates(), times())
                .as(LocalDateTime::of)
                .edgeCases(
                        c ->
                                c.add(
                                        LocalDateTime.of(2026, 3, 8, 2, 30, 0, 123_456_789),
                                        LocalDateTime.of(2026, 11, 1, 1, 30),
                                        GREGORIAN.atStartOfDay(),
                                        LocalDateTime.of(9999, 12, 31, 23, 59, 59, 999_999_999)));
    }

    static Arbitrary<OffsetDateTime> zoned() {
        return Combinators.combine(
                        timestamps()
                                .filter(t -> t.getYear() < 9999)
                                .map(t -> t.truncatedTo(ChronoUnit.MICROS)),
                        Arbitraries.integers().between(-14 * 60, 14 * 60))
                .as((t, m) -> t.atOffset(ZoneOffset.ofTotalSeconds(m * 60)));
    }

    private static String pad(String s, int length) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < length) {
            sb.append(' ');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ the property

    @Provide
    Arbitrary<Tuple.Tuple2<Pair, Object>> copies() {
        return Arbitraries.of(PAIRS.values()).flatMap(p -> p.values.map(v -> Tuple.of(p, v)));
    }

    @Property(tries = 3000)
    void aValueArrivesAsTheTargetKeepsItAndVerifies(@ForAll("copies") Tuple.Tuple2<Pair, Object> c)
            throws SQLException {
        Pair p = c.get1();
        Object value = c.get2();
        String table = table(p);
        try (Statement st = db.createStatement()) {
            st.execute("DELETE FROM " + table);
        }
        try (PreparedStatement ps =
                db.prepareStatement("INSERT INTO " + table + " (S) VALUES (?)")) {
            ps.setObject(1, value);
            ps.executeUpdate();
        }
        Object read;
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT S FROM " + table)) {
            rs.next();
            read = ValueCodec.read(rs, 1, p.source, p.pair.logical());
        }
        try (PreparedStatement ps = db.prepareStatement("UPDATE " + table + " SET T = ?")) {
            ValueCodec.write(ps, 1, p.target, p.pair.logical(), ValueCodec.adapt(read, p.pair));
            assertEquals(1, ps.executeUpdate());
        }
        Object arrived;
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT T FROM " + table)) {
            rs.next();
            arrived = ValueCodec.read(rs, 1, p.target, p.pair.logical());
        }
        String what =
                p + ": " + show(value) + " read as " + show(read) + ", arrived as " + show(arrived);
        if (value == null) {
            assertNull(what, read);
            assertNull(what, arrived);
            return;
        }
        assertEqualValue(what, expected(p, value), arrived);
        assertArrayEquals(
                what, ValueCodec.normalize(read, p.pair), ValueCodec.normalize(arrived, p.pair));
    }

    /**
     * HSQLDB moves a date before the Gregorian calendar on each write. The copy then writes another
     * date than it read, and the verification, which reads both sides back, must see the
     * difference.
     */
    @Example
    void aDateBeforeTheGregorianCalendarIsReportedNotCopiedSilently() throws SQLException {
        Pair p = PAIRS.get("date");
        String table = table(p);
        try (Statement st = db.createStatement()) {
            st.execute("DELETE FROM " + table);
        }
        try (PreparedStatement ps =
                db.prepareStatement("INSERT INTO " + table + " (S) VALUES (?)")) {
            ps.setObject(1, LocalDate.of(1500, 6, 1));
            ps.executeUpdate();
        }
        Object read;
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT S FROM " + table)) {
            rs.next();
            read = ValueCodec.read(rs, 1, p.source, Family.DATE);
        }
        try (PreparedStatement ps = db.prepareStatement("UPDATE " + table + " SET T = ?")) {
            ValueCodec.write(ps, 1, p.target, Family.DATE, ValueCodec.adapt(read, p.pair));
            ps.executeUpdate();
        }
        Object sourceSide;
        Object targetSide;
        try (Statement st = db.createStatement();
                ResultSet rs = st.executeQuery("SELECT S, T FROM " + table)) {
            rs.next();
            sourceSide = ValueCodec.read(rs, 1, p.source, Family.DATE);
            targetSide = ValueCodec.read(rs, 2, p.target, Family.DATE);
        }
        assertTrue(
                sourceSide + " copied as " + targetSide,
                !Arrays.equals(
                        ValueCodec.normalize(sourceSide, p.pair),
                        ValueCodec.normalize(targetSide, p.pair)));
    }

    /** The source value in the logical family's Java form, as the target keeps it. */
    private static Object expected(Pair p, Object value) {
        Object v = value;
        switch (p.pair.logical()) {
            case BOOLEAN:
                if (v instanceof Integer) {
                    v = ((Integer) v) != 0;
                }
                break;
            case DECIMAL:
                if (v instanceof Long) {
                    v = BigDecimal.valueOf((Long) v);
                }
                break;
            case INTEGER:
                if (v instanceof BigDecimal
                        && ((BigDecimal) v).toBigIntegerExact().bitLength() < 64) {
                    v = ((BigDecimal) v).longValueExact();
                }
                break;
            case DATE:
                if (v instanceof LocalDateTime) {
                    v = ((LocalDateTime) v).toLocalDate();
                }
                break;
            default:
                break;
        }
        return p.kept.apply(v);
    }

    private static void assertEqualValue(String what, Object expected, Object actual) {
        if (expected instanceof byte[]) {
            assertArrayEquals(what, (byte[]) expected, (byte[]) actual);
        } else if (expected instanceof BigDecimal) {
            assertTrue(what, actual instanceof BigDecimal);
            assertEquals(what, 0, ((BigDecimal) expected).compareTo((BigDecimal) actual));
        } else if (expected instanceof OffsetDateTime) {
            assertTrue(what, ((OffsetDateTime) expected).isEqual((OffsetDateTime) actual));
        } else if (expected instanceof Double) {
            // -0.0 and 0.0 are the same number to every vendor's DOUBLE comparison
            assertEquals(what, (Double) expected, (Double) actual, 0.0);
        } else {
            assertEquals(what, expected, actual);
        }
    }

    private static String show(Object v) {
        if (v instanceof byte[]) {
            return Arrays.toString((byte[]) v);
        }
        return v == null ? "NULL" : v.getClass().getSimpleName() + " '" + v + "'";
    }

    private static String table(Pair p) {
        return "R" + Arrays.asList(PAIRS.keySet().toArray()).indexOf(p.name);
    }

    @BeforeContainer
    static void open() throws SQLException {
        db = DriverManager.getConnection("jdbc:hsqldb:mem:valuecodec;shutdown=true", "SA", "");
        try (Statement st = db.createStatement()) {
            for (Pair p : PAIRS.values()) {
                st.execute(
                        "CREATE TABLE "
                                + table(p)
                                + " (S "
                                + p.sourceDdl
                                + ", T "
                                + p.targetDdl
                                + ")");
            }
        }
    }

    @AfterContainer
    static void close() throws SQLException {
        try (Statement st = db.createStatement()) {
            st.execute("SHUTDOWN");
        }
        db.close();
    }
}
