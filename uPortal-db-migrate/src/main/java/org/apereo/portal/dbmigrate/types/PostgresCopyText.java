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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;

/**
 * The text format of PostgreSQL's COPY: a line for each row, tabs between the values. Each value
 * has to arrive as {@link ValueCodec#write} would have bound it.
 */
public final class PostgresCopyText {

    private PostgresCopyText() {}

    /**
     * Whether COPY can load a column. A large object needs a function call. And COPY reads a value
     * only as the column's own type, where INSERT also converts, such as 1.00 for a bigint.
     */
    public static boolean supports(ColumnType target, Family logical) {
        return target.vendor() == Vendor.POSTGRESQL
                && !target.postgresLargeObject()
                && logical == target.family()
                && logical != Family.OTHER;
    }

    /** Whether a value has a form here: PostgreSQL writes a year outside 1 to 9999 its own way. */
    public static boolean supports(Object v) {
        int year =
                v instanceof LocalDate
                        ? ((LocalDate) v).getYear()
                        : v instanceof LocalDateTime
                                ? ((LocalDateTime) v).getYear()
                                : v instanceof OffsetDateTime ? ((OffsetDateTime) v).getYear() : 1;
        return year >= 1 && year <= 9999;
    }

    public static void append(StringBuilder out, Object v, Family logical) {
        if (v == null) {
            out.append("\\N");
            return;
        }
        switch (logical) {
            case BOOLEAN:
                out.append((Boolean) v ? 't' : 'f');
                break;
            case INTEGER:
            case DECIMAL:
                out.append(v instanceof BigDecimal ? ((BigDecimal) v).toPlainString() : v);
                break;
            case STRING:
                escape(out, (String) v);
                break;
            case BINARY:
                out.append("\\\\x");
                HexFormat.of().formatHex(out, (byte[]) v);
                break;
            case TIMESTAMP:
            case TIMESTAMP_TZ:
                out.append(v.toString().replace('T', ' '));
                break;
            default: // DOUBLE, DATE, TIME
                out.append(v);
        }
    }

    private static void escape(StringBuilder out, String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\':
                    out.append("\\\\");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                default:
                    out.append(c);
            }
        }
    }
}
