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
package org.apereo.portal.spring.web.client.interceptors;

import jakarta.annotation.Resource;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.PropertyResolver;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/**
 * Interceptor to add the authorization headers required for 0-legged oauth signing of requests. The
 * signature is the HMAC-SHA1 of OAuth 1.0 (RFC 5849), without a token.
 */
public class ZeroLeggedOAuthInterceptor implements ClientHttpRequestInterceptor, InitializingBean {
    private String id;
    private PropertyResolver propertyResolver;
    private Consumer consumer;

    public void setId(String id) {
        this.id = id;
    }

    @Override
    public void afterPropertiesSet() {
        Assert.state(this.id != null, "The property 'id' is required");
    }

    @Resource(name = "propertyResolver")
    public void setPropertyResolver(final PropertyResolver resolver) {
        this.propertyResolver = resolver;
    }

    /**
     * Intercept a request and add the oauth headers.
     *
     * @param req the request
     * @param body the request body
     * @param execution the request execution.
     * @return the request response
     * @throws IOException on error
     */
    @Override
    public ClientHttpResponse intercept(
            HttpRequest req, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        Assert.notNull(propertyResolver, "propertyResolver must not be null");
        Assert.notNull(id, "id must not be null");

        try {
            String authString = getOAuthAuthString(req);
            req.getHeaders().add(Headers.Authorization.name(), authString);
        } catch (Exception e) {
            throw new IOException("Error building OAuth header", e);
        }

        return execution.execute(req, body);
    }

    /**
     * Get the oauth Authorization string.
     *
     * @param req the request
     * @return the Authorization string
     */
    private String getOAuthAuthString(HttpRequest req) throws GeneralSecurityException {
        final Consumer consumer = getConsumer();
        // RestTemplate requests always carry a standard HTTP method (MOD-I225)
        final String method =
                Objects.requireNonNull(req.getMethod(), "Request without a standard HTTP method")
                        .name();

        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("oauth_consumer_key", consumer.key());
        parameters.put("oauth_signature_method", "HMAC-SHA1");
        parameters.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000));
        parameters.put("oauth_nonce", UUID.randomUUID().toString());
        parameters.put("oauth_version", "1.0");
        parameters.put(
                "oauth_signature", sign(method, req.getURI(), parameters, consumer.secret()));

        final List<String> fields = new ArrayList<>();
        if (consumer.realm() != null) {
            fields.add("realm=\"" + encode(consumer.realm()) + '"');
        }
        parameters.forEach((name, value) -> fields.add(name + "=\"" + encode(value) + '"'));
        return "OAuth " + String.join(", ", fields);
    }

    /** The signature of section 3.4 of RFC 5849, over the query and the oauth parameters. */
    static String sign(String method, URI uri, Map<String, String> parameters, String secret)
            throws GeneralSecurityException {
        final List<String[]> pairs = new ArrayList<>();
        if (StringUtils.hasLength(uri.getRawQuery())) {
            for (final String pair : uri.getRawQuery().split("&")) {
                final String[] parts = pair.split("=", 2);
                pairs.add(
                        new String[] {
                            encode(decode(parts[0])),
                            parts.length < 2 ? "" : encode(decode(parts[1]))
                        });
            }
        }
        parameters.forEach((name, value) -> pairs.add(new String[] {encode(name), encode(value)}));
        final String normalized =
                pairs.stream()
                        .sorted(
                                Comparator.comparing((String[] pair) -> pair[0])
                                        .thenComparing(pair -> pair[1]))
                        .map(pair -> pair[0] + '=' + pair[1])
                        .collect(Collectors.joining("&"));

        final String text =
                encode(method.toUpperCase(Locale.ROOT))
                        + '&'
                        + encode(addressWithoutQuery(uri))
                        + '&'
                        + encode(normalized);
        final Mac mac = Mac.getInstance("HmacSHA1");
        // The second part of the key is the secret of a token
        final String key = encode(secret) + '&';
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder()
                .encodeToString(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String addressWithoutQuery(URI uri) {
        final String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        String authority = uri.getAuthority().toLowerCase(Locale.ROOT);
        if ((scheme.equals("http") && uri.getPort() == 80)
                || (scheme.equals("https") && uri.getPort() == 443)) {
            authority = authority.substring(0, authority.lastIndexOf(':'));
        }
        final String path = uri.getRawPath();
        return scheme + "://" + authority + (StringUtils.hasLength(path) ? path : "/");
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static String decode(String text) {
        return URLDecoder.decode(text, StandardCharsets.UTF_8);
    }

    /**
     * Get the consumer. Will initialize it lazily.
     *
     * @return the consumer
     */
    private synchronized Consumer getConsumer() {
        // could just inject these, but I kinda prefer pushing this out
        // to the properties file...
        if (consumer == null) {
            String realm =
                    propertyResolver.getProperty(
                            "org.jasig.rest.interceptor.oauth." + id + ".realm");
            String consumerKey =
                    propertyResolver.getProperty(
                            "org.jasig.rest.interceptor.oauth." + id + ".consumerKey");
            String secretKey =
                    propertyResolver.getProperty(
                            "org.jasig.rest.interceptor.oauth." + id + ".secretKey");

            Assert.notNull(
                    consumerKey,
                    "The property \"org.jasig.rest.interceptor.oauth."
                            + id
                            + ".consumerKey\" must be set.");
            Assert.notNull(
                    secretKey,
                    "The property \"org.jasig.rest.interceptor.oauth."
                            + id
                            + ".secretKey\" must be set.");

            consumer = new Consumer(consumerKey, secretKey, realm);
        }

        return consumer;
    }

    private record Consumer(String key, String secret, String realm) {}
}
