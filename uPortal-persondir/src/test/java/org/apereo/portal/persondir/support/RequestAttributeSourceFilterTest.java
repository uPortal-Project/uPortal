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
package org.apereo.portal.persondir.support;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The text of attributes that a web server passes on as request attributes. Shibboleth sends UTF-8,
 * and Tomcat's AJP connector reads each byte as one ISO-8859-1 character.
 */
public class RequestAttributeSourceFilterTest {

    @Test
    public void utf8FromTheWebServerIsRead() throws Exception {
        assertEquals(List.of("Zoë Müller-Łukasz 学生 😀"), read(ajp("Zoë Müller-Łukasz 学生 😀")));
    }

    @Test
    public void eachValueIsRead() throws Exception {
        assertEquals(List.of("Müller", "学生;x", "plain"), read(ajp("Müller;学生\\;x;plain")));
    }

    /** Another filter of the site may set an attribute whose text is already right. */
    @Test
    public void textThatIsNotUtf8StaysAsItIs() throws Exception {
        assertEquals(List.of("Zoë"), read("Zoë"));
        assertEquals(List.of("Łukasz 学生"), read("Łukasz 学生"));
        assertEquals(List.of("plain"), read("plain"));
        assertEquals(List.of(""), read(""));
    }

    private static String ajp(String text) {
        return new String(text.getBytes(UTF_8), ISO_8859_1);
    }

    private static List<Object> read(String value) throws Exception {
        final AdditionalDescriptors descriptors = new AdditionalDescriptors();
        final RequestAttributeSourceFilter filter = new RequestAttributeSourceFilter();
        filter.setAdditionalDescriptors(descriptors);
        filter.setUsernameAttribute("remoteUser");
        filter.setRemoteUserAttribute("remoteUser");
        filter.setRequestAttributeMapping(Map.of("cn", Set.of("displayName")));
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteUser("student");
        request.setAttribute("cn", value);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return descriptors.getAttributeValues("displayName");
    }
}
