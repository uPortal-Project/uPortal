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

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;
import org.junit.jupiter.api.Test;

/** The forms of each type; that PostgreSQL reads them as the same values is an integration test. */
public class PostgresCopyTextTest {

    private static String text(Object v, Family logical) {
        StringBuilder b = new StringBuilder();
        PostgresCopyText.append(b, v, logical);
        return b.toString();
    }

    @Test
    public void nullIsNotTheTextOfNull() {
        assertEquals("\\N", text(null, Family.STRING));
        assertEquals("\\\\N", text("\\N", Family.STRING));
        assertEquals("", text("", Family.STRING));
    }

    @Test
    public void separatorsInTextAreEscaped() {
        assertEquals("a\\tb\\nc\\rd\\\\.", text("a\tb\nc\rd\\.", Family.STRING));
    }

    @Test
    public void values() {
        assertEquals("t", text(true, Family.BOOLEAN));
        assertEquals("-7", text(-7L, Family.INTEGER));
        assertEquals("1000", text(new BigDecimal("1E+3"), Family.DECIMAL));
        assertEquals("0.30000000000000004", text(0.1 + 0.2, Family.DOUBLE));
        assertEquals("\\\\x00ff", text(new byte[] {0, -1}, Family.BINARY));
        assertEquals("2026-03-08", text(LocalDate.of(2026, 3, 8), Family.DATE));
        assertEquals("02:15", text(LocalTime.of(2, 15), Family.TIME));
        assertEquals(
                "2026-03-08 02:15:00.000001",
                text(LocalDateTime.of(2026, 3, 8, 2, 15, 0, 1000), Family.TIMESTAMP));
        assertEquals(
                "2026-03-08 02:15-05:00",
                text(OffsetDateTime.parse("2026-03-08T02:15:00-05:00"), Family.TIMESTAMP_TZ));
    }

    private static boolean supports(int jdbc, String type, Family logical) {
        return PostgresCopyText.supports(
                ColumnType.classify(Vendor.POSTGRESQL, Column.of("C", jdbc, type, 19, 0), false),
                logical);
    }

    @Test
    public void onlyValuesOfTheColumnsOwnType() {
        assertTrue(supports(Types.BIGINT, "int8", Family.INTEGER));
        assertFalse(supports(Types.BIGINT, "int8", Family.DECIMAL), "1.00");
        assertFalse(supports(Types.BIGINT, "int8", Family.DOUBLE), "5.0");
        assertFalse(supports(Types.INTEGER, "int4", Family.BOOLEAN));
        assertFalse(supports(Types.OTHER, "uuid", Family.OTHER));
        assertFalse(supports(Types.BIGINT, "oid", Family.BINARY));
    }

    @Test
    public void aYearOutsideFourDigitsGoesTheOtherWay() {
        assertTrue(PostgresCopyText.supports(LocalDate.of(9999, 12, 31)));
        assertFalse(PostgresCopyText.supports(LocalDate.of(10000, 1, 1)));
        assertFalse(PostgresCopyText.supports(LocalDateTime.of(0, 1, 1, 0, 0)));
        assertTrue(PostgresCopyText.supports(null));
    }
}
