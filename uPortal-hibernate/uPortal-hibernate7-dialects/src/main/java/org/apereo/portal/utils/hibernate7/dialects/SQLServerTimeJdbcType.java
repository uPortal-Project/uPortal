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

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Time;
import java.time.Instant;
import java.time.ZoneId;
import java.util.TimeZone;
import org.hibernate.type.descriptor.ValueBinder;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.JavaType;
import org.hibernate.type.descriptor.jdbc.BasicBinder;
import org.hibernate.type.descriptor.jdbc.TimeJdbcType;

/**
 * Sends times to SQL Server as text, such as 08:30. The driver sends a {@link Time} or a {@code
 * LocalTime} as a datetime, unless its URL has {@code sendTimeAsDatetime=false}, and SQL Server
 * doesn't compare a datetime with a time column. It converts text to a time.
 */
final class SQLServerTimeJdbcType extends TimeJdbcType {

    static final SQLServerTimeJdbcType INSTANCE = new SQLServerTimeJdbcType();

    private static final long serialVersionUID = 1L;

    private SQLServerTimeJdbcType() {}

    @Override
    public <X> ValueBinder<X> getBinder(JavaType<X> javaType) {
        return new BasicBinder<>(javaType, this) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void doBind(
                    PreparedStatement statement, X value, int index, WrapperOptions options)
                    throws SQLException {
                statement.setString(index, text(javaType, value, options));
            }

            @Override
            protected void doBind(
                    CallableStatement statement, X value, String name, WrapperOptions options)
                    throws SQLException {
                statement.setString(name, text(javaType, value, options));
            }
        };
    }

    /** The time of day in the zone that Hibernate would give to {@code setTime}. */
    private static <X> String text(JavaType<X> javaType, X value, WrapperOptions options) {
        final TimeZone zone = options.getJdbcTimeZone();
        return Instant.ofEpochMilli(javaType.unwrap(value, Time.class, options).getTime())
                .atZone(zone == null ? ZoneId.systemDefault() : zone.toZoneId())
                .toLocalTime()
                .toString();
    }
}
