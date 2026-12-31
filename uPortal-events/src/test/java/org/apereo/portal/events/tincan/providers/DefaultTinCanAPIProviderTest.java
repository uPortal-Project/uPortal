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
package org.apereo.portal.events.tincan.providers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.Arrays;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

/**
 * P5-d: the provider form-encodes GET parameters with HttpCore 5. HttpCore 4 encoded "~" as "%7E"
 * and left "*" as is. HttpCore 5 does the opposite. Both decode to the same value, and every other
 * character is encoded as before.
 */
public class DefaultTinCanAPIProviderTest {

    @Test
    public void getParametersAreFormEncoded() {
        final DefaultTinCanAPIProvider provider = new DefaultTinCanAPIProvider();
        ReflectionTestUtils.setField(provider, "LRSUrl", "https://lrs.invalid/xAPI");
        final URI uri =
                ReflectionTestUtils.invokeMethod(
                        provider,
                        "buildRequestURI",
                        "/activities/state",
                        Arrays.asList(
                                new BasicNameValuePair("activityId", "urn:x:a b"),
                                new BasicNameValuePair(
                                        "agent",
                                        "{\"mbox\":\"mailto:a+b@x.org\",\"name\":\"Zoë '!\"}"),
                                new BasicNameValuePair("stateId", "s/1&2=3"),
                                new BasicNameValuePair("empty", ""),
                                new BasicNameValuePair("nullValue", null)));
        assertEquals(
                "https://lrs.invalid/xAPI/activities/state"
                        + "?activityId=urn%3Ax%3Aa+b"
                        + "&agent=%7B%22mbox%22%3A%22mailto%3Aa%2Bb%40x.org%22%2C%22name%22%3A%22Zo%C3%AB+%27%21%22%7D"
                        + "&stateId=s%2F1%262%3D3&empty=&nullValue",
                uri.toString());
    }

    @Test
    public void noParameters() {
        final DefaultTinCanAPIProvider provider = new DefaultTinCanAPIProvider();
        ReflectionTestUtils.setField(provider, "LRSUrl", "https://lrs.invalid/xAPI");
        final URI uri =
                ReflectionTestUtils.invokeMethod(provider, "buildRequestURI", "/statements", null);
        assertEquals("https://lrs.invalid/xAPI/statements", uri.toString());
    }

    /** Only a 2xx answer counts as sent. RestTemplate itself throws on 4xx and 5xx. */
    @Test
    public void sendEventAcceptsOnly2xx() {
        assertTrue(sendEvent(HttpStatus.OK));
        assertTrue(sendEvent(HttpStatus.NO_CONTENT));
        assertFalse(sendEvent(HttpStatus.FOUND));
    }

    private static boolean sendEvent(HttpStatus answer) {
        final RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.exchange(
                        any(URI.class),
                        eq(HttpMethod.POST),
                        any(HttpEntity.class),
                        eq(Object.class)))
                .thenReturn(new ResponseEntity<>(answer));
        final DefaultTinCanAPIProvider provider = new DefaultTinCanAPIProvider();
        provider.setRestTemplate(restTemplate);
        provider.setEnabled(true);
        ReflectionTestUtils.setField(provider, "LRSUrl", "https://lrs.invalid/xAPI");
        return provider.sendEvent(null);
    }
}
