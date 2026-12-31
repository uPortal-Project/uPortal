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
package org.apereo.portal.utils.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.utils.personalize.IPersonalizer;
import org.apereo.portal.utils.personalize.PersonalizerImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

public class PersonalizationFilterTest {

    PersonalizationFilter personalizationFilter;
    private MockHttpServletRequest req;
    private MockHttpServletResponse res;

    @BeforeEach
    public void setup() {
        res = new MockHttpServletResponse();
        req = new MockHttpServletRequest();
        personalizationFilter = new PersonalizationFilter();
        IPerson person = mockPerson("user1");
        IPersonManager pMgr = mockPersonManager(req, person);
        personalizationFilter.setPersonManager(pMgr);
    }

    @Test
    public void testDoFilter() throws IOException, ServletException {
        req.setMethod("POST");
        ReflectionTestUtils.setField(personalizationFilter, "enableFilter", true);
        FilterChain chain = new MockFilterChain();
        personalizationFilter.doFilter(req, res, chain);
        Assertions.assertEquals(0, res.getContentLength());
    }

    @Test
    public void testDoFilterDisabled() throws IOException, ServletException {
        req.setMethod("GET");
        ReflectionTestUtils.setField(personalizationFilter, "enableFilter", false);
        FilterChain chain = new MockFilterChain();
        personalizationFilter.doFilter(req, res, chain);
        Assertions.assertEquals(0, res.getContentLength());
    }

    /** What the client gets for this answer of the API. */
    private String answer(boolean enabled, String method, String type, String text)
            throws Exception {
        req.setMethod(method);
        ReflectionTestUtils.setField(personalizationFilter, "enableFilter", enabled);
        personalizationFilter.setPersonalizer(mockPersonalizer());
        personalizationFilter.doFilter(
                req,
                res,
                (request, response) -> {
                    response.setContentType(type);
                    response.getWriter().write(text);
                });
        return res.getContentAsString();
    }

    @Test
    public void jsonGetsTheAttributesOfTheUser() throws Exception {
        Assertions.assertEquals(
                "{\"title\":\"Mail of user1\"}",
                answer(
                        true,
                        "GET",
                        "application/json;charset=UTF-8",
                        "{\"title\":\"Mail of {{apereo.username}}\"}"));
        Assertions.assertEquals(res.getContentAsByteArray().length, res.getContentLength());
    }

    @Test
    public void anUnknownAttributeStaysAsItIsWritten() throws Exception {
        final String json = "{\"title\":\"{{apereo.none}} {{other}}\"}";
        Assertions.assertEquals(json, answer(true, "GET", "application/json", json));
    }

    @Test
    public void nothingIsReplacedIfTheFilterIsOff() throws Exception {
        final String json = "{\"title\":\"{{apereo.username}}\"}";
        Assertions.assertEquals(json, answer(false, "GET", "application/json", json));
    }

    @Test
    public void theAnswerToAPostIsLeftAlone() throws Exception {
        final String json = "{\"title\":\"{{apereo.username}}\"}";
        Assertions.assertEquals(json, answer(true, "POST", "application/json", json));
    }

    @Test
    public void withoutAPersonTheJsonIsSentAsItIs() throws Exception {
        personalizationFilter.setPersonManager(mockPersonManager(req, null));
        final String json = "{\"title\":\"{{apereo.username}}\"}";
        Assertions.assertEquals(json, answer(true, "GET", "application/json", json));
    }

    /** GET /api/entity/... writes XML without a type. */
    @Test
    public void anAnswerThatIsNotJsonIsSentAsItIs() throws Exception {
        res.setCharacterEncoding("UTF-8");
        final String xml = "<title>{{apereo.username}} \u00f1\u20ac</title>";
        Assertions.assertEquals(xml, answer(true, "GET", "application/xml", xml));
        Assertions.assertEquals("application/xml;charset=UTF-8", res.getContentType());
    }

    @Test
    public void anAnswerWithoutATypeIsSentAsItIs() throws Exception {
        Assertions.assertEquals("<title/>", answer(true, "GET", null, "<title/>"));
    }

    @Test
    public void theLengthOfJsonIsItsNumberOfBytes() throws Exception {
        res.setCharacterEncoding("UTF-8");
        final String json = "{\"title\":\"\u00f1\u20ac {{apereo.username}}\"}";
        Assertions.assertEquals(
                "{\"title\":\"\u00f1\u20ac user1\"}",
                answer(true, "GET", "application/json;charset=UTF-8", json));
        Assertions.assertEquals(res.getContentAsByteArray().length, res.getContentLength());
    }

    /** Spring's converters write to the stream, which the filter doesn't change. */
    @Test
    public void anAnswerWrittenAsBytesIsSentAsItIs() throws Exception {
        final byte[] bytes = "{\"title\":\"{{apereo.username}}\"}".getBytes("UTF-8");
        for (String type : Arrays.asList("application/json", "application/jwt")) {
            res = new MockHttpServletResponse();
            req.setMethod("GET");
            ReflectionTestUtils.setField(personalizationFilter, "enableFilter", true);
            personalizationFilter.setPersonalizer(mockPersonalizer());
            personalizationFilter.doFilter(
                    req,
                    res,
                    (request, response) -> {
                        response.setContentType(type);
                        response.setContentLength(bytes.length);
                        response.getOutputStream().write(bytes);
                    });
            Assertions.assertArrayEquals(bytes, res.getContentAsByteArray());
            Assertions.assertEquals(bytes.length, res.getContentLength());
        }
    }

    // Utility classes.  Was not configuring correctly to bring in from uportal-utils test files

    public static IPerson mockPerson(String username) {
        IPerson person = Mockito.mock(IPerson.class);
        Map<String, List<Object>> atts = new HashMap<>();
        atts.put("username", Arrays.asList(username));
        Mockito.when(person.getAttributeMap()).thenReturn(atts);
        Mockito.when(person.getAttribute("username")).thenReturn(username);
        return person;
    }

    public static IPersonalizer mockPersonalizer() {
        final IPersonalizer p = new PersonalizerImpl();
        ReflectionTestUtils.setField(p, "prefix", "apereo.");
        ReflectionTestUtils.setField(p, "patternStr", "\\{\\{(.*?)\\}\\}");
        ReflectionTestUtils.invokeMethod(p, "postConstruct", null);
        return p;
    }

    public static IPersonManager mockPersonManager(HttpServletRequest req, IPerson person) {
        IPersonManager pMgr = Mockito.mock(IPersonManager.class);
        Mockito.when(pMgr.getPerson(req)).thenReturn(person);
        return pMgr;
    }
}
