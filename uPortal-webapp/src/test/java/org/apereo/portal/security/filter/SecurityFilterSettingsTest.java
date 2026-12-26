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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import jakarta.servlet.Filter;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * The filters for CORS and for the security headers as securityContext.xml configures them: with
 * the values of security.properties, and with those that a site writes into uPortal.properties.
 */
public class SecurityFilterSettingsTest {

    private static final String LIBRARY = "https://library.example.edu";

    /** The bean of the portal, with these lines added to its properties. */
    private static Filter filter(String name, String... lines) throws Exception {
        final Properties settings =
                PropertiesLoaderUtils.loadProperties(
                        new ClassPathResource("properties/security.properties"));
        for (String line : lines) {
            final int equals = line.indexOf('=');
            settings.setProperty(line.substring(0, equals), line.substring(equals + 1));
        }
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beans)
                .loadBeanDefinitions(
                        new ClassPathResource("properties/contexts/securityContext.xml"));
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setProperties(settings);
        placeholders.setIgnoreUnresolvablePlaceholders(true);
        placeholders.postProcessBeanFactory(beans);
        return beans.getBean(name, Filter.class);
    }

    private static MockHttpServletRequest from(String origin, String method) {
        final MockHttpServletRequest request = new MockHttpServletRequest(method, "/uPortal/api/x");
        request.addHeader("Origin", origin);
        return request;
    }

    private static MockHttpServletResponse send(Filter filter, MockHttpServletRequest request)
            throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    public void asShippedNoOtherOriginIsAllowed() throws Exception {
        final Filter cors = filter("corsFilter");
        for (String origin : Arrays.asList(LIBRARY, "null", "http://localhost:8080")) {
            assertEquals(origin, 403, send(cors, from(origin, "GET")).getStatus());
        }
        assertEquals(200, send(cors, from("http://localhost", "GET")).getStatus());
    }

    @Test
    public void aSiteCanAllowOriginsMethodsAndHeaders() throws Exception {
        final Filter cors =
                filter(
                        "corsFilter",
                        "cors.allowed.origins=" + LIBRARY,
                        "cors.allowed.methods=GET,POST",
                        "cors.allowed.headers=X-Library",
                        "cors.exposed.headers=X-Total",
                        "cors.support.credentials=false",
                        "cors.preflight.maxage=60");

        final MockHttpServletResponse read = send(cors, from(LIBRARY, "POST"));
        assertEquals(LIBRARY, read.getHeader("Access-Control-Allow-Origin"));
        assertEquals("X-Total", read.getHeader("Access-Control-Expose-Headers"));
        assertNull(read.getHeader("Access-Control-Allow-Credentials"));

        final MockHttpServletRequest preflight = from(LIBRARY, "OPTIONS");
        preflight.addHeader("Access-Control-Request-Method", "POST");
        preflight.addHeader("Access-Control-Request-Headers", "x-library");
        final MockHttpServletResponse allowed = send(cors, preflight);
        assertEquals(200, allowed.getStatus());
        assertEquals("60", allowed.getHeader("Access-Control-Max-Age"));
        assertEquals("x-library", allowed.getHeader("Access-Control-Allow-Headers"));
    }

    @Test
    public void asShippedAnAllowedOriginMayOnlyRead() throws Exception {
        final Filter cors = filter("corsFilter", "cors.allowed.origins=" + LIBRARY);
        assertEquals(200, send(cors, from(LIBRARY, "GET")).getStatus());
        assertEquals(200, send(cors, from(LIBRARY, "HEAD")).getStatus());
        for (String method : Arrays.asList("POST", "PUT", "DELETE")) {
            assertEquals(method, 403, send(cors, from(LIBRARY, method)).getStatus());
        }
    }

    @Test
    public void asShippedTheHeaderFilterAddsNothing() throws Exception {
        assertTrue(
                send(filter("webSecurityFilter"), new MockHttpServletRequest())
                        .getHeaderNames()
                        .isEmpty());
    }

    @Test
    public void turnedOnTheHeadersHaveTheShippedValues() throws Exception {
        final MockHttpServletResponse response =
                send(
                        filter(
                                "webSecurityFilter",
                                "sec.hsts.enabled=true",
                                "sec.content.sec.policy.enabled=true",
                                "sec.x.content.type.enabled=true",
                                "sec.referrer.policy.enabled=true"),
                        new MockHttpServletRequest());
        assertEquals(
                "max-age=31536000; includesubdomains",
                response.getHeader("Strict-Transport-Security").toLowerCase());
        assertEquals("default-src 'self'", response.getHeader("Content-Security-Policy"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
    }

    @Test
    public void aSiteCanChangeTheValuesOfTheHeaders() throws Exception {
        final MockHttpServletResponse response =
                send(
                        filter(
                                "webSecurityFilter",
                                "sec.hsts.enabled=true",
                                "sec.hsts.maxage.seconds=60",
                                "sec.hsts.include.subdomains=false",
                                "sec.hsts.preload=true",
                                "sec.content.sec.policy.enabled=true",
                                "sec.content.sec.policy=img-src 'self'",
                                "sec.referrer.policy.enabled=true",
                                "sec.referrer.policy=same-origin"),
                        new MockHttpServletRequest());
        assertEquals("max-age=60; preload", response.getHeader("Strict-Transport-Security"));
        assertEquals("img-src 'self'", response.getHeader("Content-Security-Policy"));
        assertEquals("same-origin", response.getHeader("Referrer-Policy"));
        assertNull(response.getHeader("X-Content-Type-Options"));
    }

    /** Each entry is a mapping of web.xml: the filter and the servlets or addresses. */
    private static List<String> mappings() throws Exception {
        final NodeList elements =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new File("src/main/webapp/WEB-INF/web.xml"))
                        .getElementsByTagName("filter-mapping");
        final List<String> mappings = new ArrayList<>();
        for (int i = 0; i < elements.getLength(); i++) {
            final Element mapping = (Element) elements.item(i);
            mappings.add(mapping.getTextContent().trim().replaceAll("\\s+", " "));
        }
        return mappings;
    }

    /** The encoding first, since a filter that reads a parameter fixes it for the request. */
    @Test
    public void everyRequestPassesEncodingThenCorsThenHeaders() throws Exception {
        assertEquals(
                Arrays.asList(
                        "CharacterEncodingFilter /*", "corsFilter /*", "webSecurityFilter /*"),
                mappings().subList(0, 3));
    }

    /** Otherwise a page without a session would start one or fail instead of asking to sign in. */
    @Test
    public void theSessionIsCheckedBeforeThePageIsPrepared() throws Exception {
        final List<String> mappings = mappings();
        final String servlets =
                " RenderingDispatcherServlet AdminPagesServlet MVCDispatcherServlet"
                        + " JsonRenderingDispatcherServlet";
        final int session = mappings.indexOf("requireValidSessionFilter" + servlets);
        final int address = mappings.indexOf("urlCanonicalizingFilter RenderingDispatcherServlet");
        assertTrue(mappings.toString(), session >= 0);
        assertTrue(mappings.toString(), address > session);
        assertTrue(mappings.toString(), mappings.indexOf("maxInactiveFilter" + servlets) > session);
    }
}
