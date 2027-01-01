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
package org.apereo.portal.security.provider.cas;

import java.net.HttpURLConnection;
import java.net.URLConnection;
import org.apereo.cas.client.ssl.HttpURLConnectionFactory;
import org.apereo.cas.client.ssl.HttpsURLConnectionFactory;

/**
 * The CAS client's connections to the CAS server, with time limits. The client sets none, and a
 * user who signs in would wait as long as CAS does. A session holds this object, so it is
 * serializable.
 */
public class TimeLimitedConnectionFactory implements HttpURLConnectionFactory {
    private static final long serialVersionUID = 1L;

    private final HttpURLConnectionFactory delegate = new HttpsURLConnectionFactory();
    private final int connectTimeout;
    private final int readTimeout;

    /**
     * @param connectTimeout how long to wait for a connection, in milliseconds, 0 for no limit
     * @param readTimeout how long to wait for the answer, in milliseconds, 0 for no limit
     */
    public TimeLimitedConnectionFactory(int connectTimeout, int readTimeout) {
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
    }

    @Override
    public HttpURLConnection buildHttpURLConnection(URLConnection connection) {
        final HttpURLConnection result = delegate.buildHttpURLConnection(connection);
        result.setConnectTimeout(connectTimeout);
        result.setReadTimeout(readTimeout);
        return result;
    }
}
