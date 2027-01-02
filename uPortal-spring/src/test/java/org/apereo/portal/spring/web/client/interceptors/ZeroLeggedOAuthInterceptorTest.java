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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.core.env.PropertyResolver;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestTemplate;

public class ZeroLeggedOAuthInterceptorTest {
    @Test
    public void testInterceptor() throws Exception {
        final String url = "http://www.test.com/lrs?param1=val1&param2=val2";
        final String data = "test";
        final String id = "test";
        final String realm = "realm";
        final String consumerKey = "consumerKey";
        final String secretKey = "secretKey";

        PropertyResolver resolver = mock(PropertyResolver.class);
        when(resolver.getProperty(
                        ArgumentMatchers.eq("org.jasig.rest.interceptor.oauth." + id + ".realm")))
                .thenReturn(realm);
        when(resolver.getProperty(
                        ArgumentMatchers.eq(
                                "org.jasig.rest.interceptor.oauth." + id + ".consumerKey")))
                .thenReturn(consumerKey);
        when(resolver.getProperty(
                        ArgumentMatchers.eq(
                                "org.jasig.rest.interceptor.oauth." + id + ".secretKey")))
                .thenReturn(secretKey);

        // holder for the headers...
        HttpHeaders headers = new HttpHeaders();

        // Mock guts of RestTemplate so no need to actually hit the web...
        ClientHttpResponse resp = mock(ClientHttpResponse.class);
        when(resp.getStatusCode()).thenReturn(HttpStatus.ACCEPTED);
        when(resp.getHeaders()).thenReturn(new HttpHeaders());

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ClientHttpRequest client = mock(ClientHttpRequest.class);
        when(client.getHeaders()).thenReturn(headers);
        when(client.getBody()).thenReturn(buffer);
        when(client.execute()).thenReturn(resp);

        ClientHttpRequestFactory factory = mock(ClientHttpRequestFactory.class);
        when(factory.createRequest(
                        ArgumentMatchers.any(URI.class), ArgumentMatchers.any(HttpMethod.class)))
                .thenReturn(client);

        // add the new interceptor...
        ZeroLeggedOAuthInterceptor interceptor = new ZeroLeggedOAuthInterceptor();
        interceptor.setPropertyResolver(resolver);
        interceptor.setId(id);
        List<ClientHttpRequestInterceptor> interceptors = new ArrayList<>();
        interceptors.add(interceptor);

        RestTemplate rest = new RestTemplate(factory);
        rest.setInterceptors(interceptors);

        rest.postForLocation(url, data, Collections.emptyMap());

        // make sure auth header is correctly set...
        assertNotNull(headers.get(Headers.Authorization.name()));

        String authHeader = headers.get(Headers.Authorization.name()).get(0);
        assertThat(authHeader, containsString("OAuth realm=\"" + realm + "\""));
        assertThat(authHeader, containsString("oauth_consumer_key=\"" + consumerKey + "\""));
        // for now, only supports HMAC-SHA1.  May have to fix later...
        assertThat(authHeader, containsString("oauth_signature_method=\"HMAC-SHA1\""));
        assertThat(authHeader, containsString("oauth_version=\"1.0\""));
        assertThat(authHeader, containsString("oauth_timestamp="));
        assertThat(authHeader, containsString("oauth_nonce="));
        assertThat(authHeader, containsString("oauth_signature="));

        // oauth lib will create 2 oauth_signature params if you call sign
        // multiple times.  Make sure only get 1.
        assertThat(StringUtils.countMatches(authHeader, "oauth_signature="), is(1));
    }

    /** A server that reads the header gets the values that were signed. */
    @Test
    public void theHeaderHasTheSignatureOfItsValues() throws Exception {
        final String secret = "s&cret";
        final URI uri = URI.create("http://lrs.example.edu/statements?a=1");
        final long before = System.currentTimeMillis() / 1000;
        final Set<String> nonces = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            final Map<String, String> values = header(uri, "key \u00e9+/=", secret, null);

            final String signature = values.remove("oauth_signature");
            assertThat(signature, is(ZeroLeggedOAuthInterceptor.sign("POST", uri, values, secret)));
            assertThat(values.get("oauth_consumer_key"), is("key \u00e9+/="));
            assertThat(values.containsKey("realm"), is(false));
            final long timestamp = Long.parseLong(values.get("oauth_timestamp"));
            assertThat(
                    timestamp >= before && timestamp <= System.currentTimeMillis() / 1000,
                    is(true));
            nonces.add(values.get("oauth_nonce"));
        }
        assertThat(nonces.size(), is(20));

        assertThat(header(uri, "key", secret, "a \"realm\"").get("realm"), is("a \"realm\""));
    }

    private static Map<String, String> header(URI uri, String key, String secret, String realm)
            throws IOException {
        final PropertyResolver resolver = mock(PropertyResolver.class);
        final String prefix = "org.jasig.rest.interceptor.oauth.lrs.";
        when(resolver.getProperty(prefix + "consumerKey")).thenReturn(key);
        when(resolver.getProperty(prefix + "secretKey")).thenReturn(secret);
        when(resolver.getProperty(prefix + "realm")).thenReturn(realm);
        final HttpHeaders headers = new HttpHeaders();
        final HttpRequest request = mock(HttpRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.POST);
        when(request.getURI()).thenReturn(uri);
        when(request.getHeaders()).thenReturn(headers);
        final ZeroLeggedOAuthInterceptor interceptor = new ZeroLeggedOAuthInterceptor();
        interceptor.setPropertyResolver(resolver);
        interceptor.setId("lrs");

        interceptor.intercept(request, new byte[0], (sent, body) -> null);

        final String header = headers.getFirst("Authorization");
        assertThat(header, startsWith("OAuth "));
        final Map<String, String> values = new LinkedHashMap<>();
        for (final String field : header.substring("OAuth ".length()).split(", ")) {
            final String[] parts = field.split("=", 2);
            final String quoted = parts[1];
            assertThat(quoted, startsWith("\""));
            assertThat(quoted, endsWith("\""));
            values.put(
                    parts[0],
                    URLDecoder.decode(
                            quoted.substring(1, quoted.length() - 1), StandardCharsets.UTF_8));
        }
        return values;
    }

    /** The first request in section 1.2 of RFC 5849. */
    @Test
    public void signsTheExampleOfTheRfc() throws Exception {
        final Map<String, String> parameters =
                Map.of(
                        "oauth_consumer_key", "dpf43f3p2l4k3l03",
                        "oauth_signature_method", "HMAC-SHA1",
                        "oauth_timestamp", "137131200",
                        "oauth_nonce", "wIjqoS",
                        "oauth_callback", "http://printer.example.com/ready");

        assertThat(
                ZeroLeggedOAuthInterceptor.sign(
                        "POST",
                        URI.create("https://photos.example.net/initiate"),
                        parameters,
                        "kd94hf93k423kf44"),
                is("74KNZJeDHnMBp0EMJ9ZHt/XKycU="));
    }

    /** The signatures are recorded from net.oauth.core:oauth 20100527. */
    @Test
    public void signsAsTheOldLibraryDid() throws Exception {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("oauth_consumer_key", "key with & and \u00e9");
        parameters.put("oauth_signature_method", "HMAC-SHA1");
        parameters.put("oauth_timestamp", "1767225600");
        parameters.put("oauth_nonce", "n*~1");
        parameters.put("oauth_version", "1.0");
        final String secret = "s&cret=+ \u00e9";
        for (final Map.Entry<String, String> expected :
                List.of(
                        Map.entry(
                                "http://lrs.example.edu/statements",
                                "TG4L68eF8q6mtzpX2hStFvnTb2U="),
                        Map.entry("http://lrs.example.edu", "h2hTCfi6JSJci2v3ifZiEp3BCY0="),
                        Map.entry("http://lrs.example.edu/s?", "k0gpy7CmQylEdqUQNodO0J/qOj4="),
                        Map.entry(
                                "HTTPS://LRS.example.edu:443/a%20b/%7Ec?x=1",
                                "o60hmxGh8Rs9c5xBK02LMxpZ4r8="),
                        Map.entry(
                                "http://lrs.example.edu:8080/s?b=2&a=2&a=1&a=&c",
                                "sUZBRLfO3E+pi4AREun3j9tIvi0="),
                        Map.entry(
                                "http://lrs.example.edu:80/s?q=a+b%2Bc&agent=%7B%22n%22%3A%22%C3%A9%22%7D",
                                "XqLNaklWN1BHfXr24djNrMl/bCU="),
                        Map.entry(
                                "http://lrs.example.edu/s?a%2Fb=1&a-b=2&a=3&aa=4",
                                "I/PenBWTv07dyinE1aftWzYCy7c="))) {
            final String url = expected.getKey();
            assertThat(
                    url,
                    ZeroLeggedOAuthInterceptor.sign("PUT", URI.create(url), parameters, secret),
                    is(expected.getValue()));
        }
    }
}
