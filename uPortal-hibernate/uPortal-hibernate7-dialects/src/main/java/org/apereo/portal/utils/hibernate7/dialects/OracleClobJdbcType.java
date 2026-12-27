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
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.JavaType;
import org.hibernate.type.descriptor.jdbc.BasicBinder;
import org.hibernate.type.descriptor.jdbc.ClobJdbcType;

/**
 * Sends long text to Oracle as a Clob. Oracle's driver sends a string in chunks of 32,768
 * characters, and a surrogate pair that lies across the end of one arrives as two U+FFFD. Shorter
 * text stays a string, so an empty one is still stored as NULL.
 */
final class OracleClobJdbcType extends ClobJdbcType {

    static final OracleClobJdbcType INSTANCE = new OracleClobJdbcType();

    private static final long serialVersionUID = 1L;

    private static final int CHUNK = 32_768;

    private OracleClobJdbcType() {}

    @Override
    public Class<?> getPreferredJavaTypeClass(WrapperOptions options) {
        return String.class;
    }

    @Override
    public <X> BasicBinder<X> getClobBinder(JavaType<X> javaType) {
        return new BasicBinder<>(javaType, this) {
            private static final long serialVersionUID = 1L;

            @Override
            protected void doBind(
                    PreparedStatement statement, X value, int index, WrapperOptions options)
                    throws SQLException {
                typeFor(javaType, value, options)
                        .getBinder(javaType)
                        .bind(statement, value, index, options);
            }

            @Override
            protected void doBind(
                    CallableStatement statement, X value, String name, WrapperOptions options)
                    throws SQLException {
                typeFor(javaType, value, options)
                        .getBinder(javaType)
                        .bind(statement, value, name, options);
            }
        };
    }

    private static <X> ClobJdbcType typeFor(JavaType<X> javaType, X value, WrapperOptions options) {
        return javaType.unwrap(value, String.class, options).length() < CHUNK
                ? STRING_BINDING
                : CLOB_BINDING;
    }
}
