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
package org.apereo.portal.dbmigrate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.dbmigrate.it.DbServer;
import org.apereo.portal.dbmigrate.it.DbServer.Kind;
import org.apereo.portal.dbmigrate.it.TestDatabase;
import org.apereo.portal.dbmigrate.schema.Column;
import org.apereo.portal.dbmigrate.types.ColumnType;
import org.apereo.portal.dbmigrate.types.ColumnType.Family;
import org.apereo.portal.dbmigrate.types.ValueCodec;
import org.junit.jupiter.api.Test;

/**
 * A time with every fraction digit its column keeps arrives exactly. {@link ValueCodec} sends a SQL
 * Server time as the text {@code LocalTime.toString()} prints, which has nine digits when the
 * seventh is not zero; time(7) must take that text. CopyTypeProperties stops at microseconds, so
 * nothing else writes a seventh digit. Oracle has no time type (5.17 keeps times in a DATE).
 */
public class TimeDigitsIT {

    private static final LocalTime[] TIMES = {
        LocalTime.of(23, 59, 59, 999_999_900),
        LocalTime.of(0, 0, 0, 100),
        LocalTime.of(12, 34, 56, 123_456_700),
        LocalTime.of(2, 30, 0, 999_999_000),
        LocalTime.MIDNIGHT,
    };

    @Test
    public void aTimeArrivesWithEveryDigitItsColumnKeeps() throws Exception {
        List<String> problems = new ArrayList<>();
        for (Kind kind : DbServer.enabled()) {
            String ddl;
            ColumnType type;
            switch (kind) {
                case SQLSERVER:
                    ddl = "time(7)";
                    type = type(kind, "time", 16, 7);
                    break;
                case POSTGRES:
                    ddl = "time(6)";
                    type = type(kind, "time", 15, 6);
                    break;
                case MARIADB:
                case MYSQL:
                    ddl = "TIME(6)";
                    type = type(kind, "TIME", 15, 6);
                    break;
                case HSQLDB:
                    ddl = "TIME(9)";
                    type = type(kind, "TIME", 18, 9);
                    break;
                default:
                    continue;
            }
            problems.addAll(check(kind, ddl, type));
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static ColumnType type(Kind kind, String name, int size, int digits) {
        return ColumnType.classify(
                kind.vendor(), Column.of("C", Types.TIME, name, size, digits), false);
    }

    private static List<String> check(Kind kind, String ddl, ColumnType type) throws Exception {
        List<String> problems = new ArrayList<>();
        try (TestDatabase db = DbServer.shared(kind).create("tdig");
                Connection c = db.connect()) {
            c.setAutoCommit(true);
            try (PreparedStatement ps =
                    c.prepareStatement("CREATE TABLE TIME_DIGITS (ID INT, C " + ddl + ")")) {
                ps.execute();
            }
            for (int i = 0; i < TIMES.length; i++) {
                LocalTime written = ValueCodec.truncate(TIMES[i], type.fractionDigits());
                try (PreparedStatement ps =
                        c.prepareStatement("INSERT INTO TIME_DIGITS (ID, C) VALUES (?, ?)")) {
                    ps.setInt(1, i);
                    ValueCodec.write(ps, 2, type, Family.TIME, written);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    problems.add(kind + " " + ddl + ": writing " + written + ": " + e);
                    continue;
                }
                try (PreparedStatement ps =
                        c.prepareStatement("SELECT C FROM TIME_DIGITS WHERE ID = ?")) {
                    ps.setInt(1, i);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        Object read = ValueCodec.read(rs, 1, type, Family.TIME);
                        if (!written.equals(read)) {
                            problems.add(
                                    kind + " " + ddl + ": wrote " + written + ", read " + read);
                        }
                    }
                }
            }
        }
        return problems;
    }
}
