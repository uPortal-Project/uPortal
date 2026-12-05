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

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Recording JDBC fakes for the vendor branches of {@link ValueCodec} that the HSQLDB round trip
 * cannot reach: which setter the codec calls for a column of another vendor, and with what.
 */
final class Jdbc {

    private Jdbc() {}

    /** One call to a {@link PreparedStatement} setter, with streams and readers read out. */
    static final class Call {
        final String method;
        final List<Object> args;

        Call(String method, List<Object> args) {
            this.method = method;
            this.args = args;
        }

        Object arg(int i) {
            return args.get(i);
        }

        @Override
        public String toString() {
            return method + args;
        }
    }

    /** A statement that records every call. */
    static PreparedStatement recorder(List<Call> calls) {
        return (PreparedStatement)
                Proxy.newProxyInstance(
                        Jdbc.class.getClassLoader(),
                        new Class<?>[] {PreparedStatement.class},
                        (proxy, method, args) -> {
                            List<Object> values = new ArrayList<>();
                            for (Object a : args == null ? new Object[0] : args) {
                                values.add(drain(a));
                            }
                            calls.add(new Call(method.getName(), values));
                            return null;
                        });
    }

    private static Object drain(Object a) {
        try {
            if (a instanceof Reader) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[8192];
                int n;
                while ((n = ((Reader) a).read(buf)) > 0) {
                    sb.append(buf, 0, n);
                }
                return sb.toString();
            }
            if (a instanceof InputStream) {
                return ((InputStream) a).readAllBytes();
            }
            return a;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * A one-column result set whose getters return {@code value} (and {@code wasNull} whether it is
     * null), as a driver would for that column. {@code getObject(i, Class)} returns the value as it
     * is.
     */
    static ResultSet row(Object value) {
        boolean[] lastNull = {false};
        return (ResultSet)
                Proxy.newProxyInstance(
                        Jdbc.class.getClassLoader(),
                        new Class<?>[] {ResultSet.class},
                        (proxy, method, args) -> {
                            String m = method.getName();
                            if ("wasNull".equals(m)) {
                                return lastNull[0];
                            }
                            lastNull[0] = value == null;
                            switch (m) {
                                case "getBoolean":
                                    return value != null && (Boolean) value;
                                case "getLong":
                                    return value == null ? 0L : ((Number) value).longValue();
                                case "getDouble":
                                    return value == null ? 0.0 : ((Number) value).doubleValue();
                                case "getBigDecimal":
                                case "getString":
                                case "getBytes":
                                case "getObject":
                                    return value;
                                default:
                                    throw new UnsupportedOperationException(
                                            m + Arrays.toString(args));
                            }
                        });
    }
}
