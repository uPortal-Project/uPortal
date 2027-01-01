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
package org.apereo.portal.security.filter;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The security headers that a site can turn on, each with its settings. */
public class WebSecurityFilterTest {

    private WebSecurityFilter filter;

    @BeforeEach
    public void turnEverythingOff() throws ServletException {
        filter = new WebSecurityFilter();
        filter.setHstsEnabled(false);
        filter.setAntiJackClickingEnabled(false);
        filter.setContentSecurityPolicyEnabled(false);
        filter.setXContentTypeEnabled(false);
        filter.setReferrerPolicyEnabled(false);
    }

    private MockHttpServletResponse answer() throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockFilterChain chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/uPortal/"), response, chain);
        assertNotNull(chain.getRequest(), "every request goes on");
        return response;
    }

    @Test
    public void nothingIsSentIfEverythingIsOff() throws Exception {
        assertTrue(answer().getHeaderNames().isEmpty());
    }

    @Test
    public void theHeadersAreThereBeforeThePageIsWritten() throws Exception {
        filter.setXContentTypeEnabled(true);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(
                new MockHttpServletRequest(),
                response,
                (request, inner) ->
                        assertEquals("nosniff", response.getHeader("X-Content-Type-Options")));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
    }

    @Test
    public void onlyContentTypeOptionsAreSentIfOnlyTheyAreOn() throws Exception {
        filter.setXContentTypeEnabled(true);
        assertEquals("[X-Content-Type-Options]", answer().getHeaderNames().toString());
    }

    @Test
    public void strictTransportSecurityHasItsAge() throws Exception {
        filter.setHstsEnabled(true);
        filter.setHstsMaxAgeSeconds("31536000");
        assertEquals("max-age=31536000", answer().getHeader("Strict-Transport-Security"));
    }

    /** A browser that gets it forgets that the site wants HTTPS. */
    @Test
    public void anAgeOfZeroWithdrawsStrictTransportSecurity() throws Exception {
        filter.setHstsEnabled(true);
        filter.setHstsMaxAgeSeconds("0");
        assertEquals("max-age=0", answer().getHeader("Strict-Transport-Security"));

        filter.setHstsIncludeSubDomains(true);
        assertEquals(
                "max-age=0; includesubdomains",
                answer().getHeader("Strict-Transport-Security").toLowerCase());
    }

    @Test
    public void strictTransportSecurityCanIncludeSubdomains() throws Exception {
        filter.setHstsEnabled(true);
        filter.setHstsMaxAgeSeconds("60");
        filter.setHstsIncludeSubDomains(true);
        // The names of the directives have no case
        assertEquals(
                "max-age=60; includesubdomains",
                answer().getHeader("Strict-Transport-Security").toLowerCase());
    }

    @Test
    public void strictTransportSecurityCanAskForThePreloadList() throws Exception {
        filter.setHstsEnabled(true);
        filter.setHstsMaxAgeSeconds("60");
        filter.setHstsIncludeSubDomains(true);
        filter.setHstsPreload(true);
        assertEquals(
                "max-age=60; includesubdomains; preload",
                answer().getHeader("Strict-Transport-Security").toLowerCase());
    }

    @Test
    public void anAgeThatIsNoNumberStopsTheStart() {
        assertThrows(ServletException.class, () -> filter.setHstsMaxAgeSeconds("a year"));
    }

    @Test
    public void framesCanBeRefusedOrLimitedToThePortal() throws Exception {
        filter.setAntiJackClickingEnabled(true);
        filter.setAntiJackClickingOptions("deny");
        assertEquals("DENY", answer().getHeader("X-Frame-Options"));

        filter.setAntiJackClickingOptions("sameorigin");
        assertEquals("SAMEORIGIN", answer().getHeader("X-Frame-Options"));
    }

    @Test
    public void theContentSecurityPolicyIsSentAsItIsWritten() throws Exception {
        final String policy = "default-src 'self'; img-src 'self' https://img.example.edu";
        filter.setContentSecurityPolicy(policy);
        assertNull(answer().getHeader("Content-Security-Policy"));

        filter.setContentSecurityPolicyEnabled(true);
        assertEquals(policy, answer().getHeader("Content-Security-Policy"));
    }

    @Test
    public void theReferrerPolicyIsSentAsItIsWritten() throws Exception {
        filter.setReferrerPolicy("same-origin");
        assertNull(answer().getHeader("Referrer-Policy"));

        filter.setReferrerPolicyEnabled(true);
        assertEquals("same-origin", answer().getHeader("Referrer-Policy"));
    }

    @Test
    public void aFilterInWebXmlReadsItsParameters() throws Exception {
        final MockFilterConfig config = new MockFilterConfig();
        config.addInitParameter("sec.hsts.enabled", "true");
        config.addInitParameter("sec.hsts.maxage.seconds", "60");
        config.addInitParameter("sec.anti.click.jacking.options", "sameorigin");
        filter.init(config);

        final MockHttpServletResponse response = answer();

        assertEquals("max-age=60", response.getHeader("Strict-Transport-Security"));
        assertEquals("SAMEORIGIN", response.getHeader("X-Frame-Options"));
        // The defaults of the filter itself
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
        assertNull(response.getHeader("Content-Security-Policy"));
    }
}
