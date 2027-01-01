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
package org.apereo.portal.utils.hibernate7.dialects;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Types;
import java.time.Instant;
import java.util.TimeZone;
import org.hibernate.type.descriptor.ValueBinder;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.JdbcTimeJavaType;
import org.junit.jupiter.api.Test;

public class SQLServerTimeJdbcTypeTest {

    private final PreparedStatement statement = mock(PreparedStatement.class);

    /** uPortal sets hibernate.jdbc.time_zone to UTC and builds its times for that. */
    @Test
    public void aTimeIsSentAsTextInTheZoneOfTheJdbcValues() throws SQLException {
        final Time halfPastEightInUtc =
                new Time(Instant.parse("1970-01-01T08:30:00Z").toEpochMilli());

        binder().bind(statement, halfPastEightInUtc, 1, options("UTC"));
        verify(statement).setString(1, "08:30");

        binder().bind(statement, halfPastEightInUtc, 2, options("GMT+02:00"));
        verify(statement).setString(2, "10:30");
    }

    @Test
    public void nullStaysATimeWithoutAValue() throws SQLException {
        binder().bind(statement, null, 1, options("UTC"));
        verify(statement).setNull(1, Types.TIME);
    }

    private static ValueBinder<Time> binder() {
        return SQLServerTimeJdbcType.INSTANCE.getBinder(JdbcTimeJavaType.INSTANCE);
    }

    private static WrapperOptions options(String zone) {
        final WrapperOptions options = mock(WrapperOptions.class);
        when(options.getJdbcTimeZone()).thenReturn(TimeZone.getTimeZone(zone));
        return options;
    }
}
