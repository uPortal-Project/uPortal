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
package org.apereo.portal.rendering.xslt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringReader;
import javax.xml.transform.Transformer;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.security.xslt.IXalanAuthorizationHelper;
import org.apereo.portal.security.xslt.XalanAuthorizationHelper;
import org.apereo.portal.utils.cache.resource.TemplatesBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ClassRelativeResourceLoader;

/** The JSON of /api/v4-3/dlm/layout.json when a value has characters that JSON escapes. */
public class LayoutJsonV43StylesheetTest {
    @BeforeEach
    public void setUp() {
        new XalanAuthorizationHelper()
                .setAuthorizationHelper(mock(IXalanAuthorizationHelper.class));
    }

    @AfterEach
    public void tearDown() {
        new XalanAuthorizationHelper().setAuthorizationHelper(null);
    }

    @Test
    public void quotesAndBackslashesAreEscaped() throws Exception {
        final TemplatesBuilder builder = new TemplatesBuilder();
        builder.setResourceLoader(
                new ClassRelativeResourceLoader(LayoutJsonV43StylesheetTest.class));
        final Transformer transformer =
                builder.loadResource(new ClassPathResource("/layout/theme/json/json-v4-3.xsl"))
                        .getLoadedResource()
                        .newTransformer();
        transformer.setParameter("USER_ID", "EXAMPLE\\sam \"s\"");

        final DOMResult result = new DOMResult();
        transformer.transform(
                new StreamSource(
                        new StringReader(
                                "<layout><navigation allowAddTab='false'><tab ID='t'>"
                                        + "<channel ID='n' fname='one'>"
                                        + "<parameter name='mobileIconUrl' value='/i?a=\"b\"\\c'/>"
                                        + "<parameter name='a\"b\"\\c' value='d'/>"
                                        + "</channel></tab></navigation></layout>")),
                result);
        final JsonNode json =
                new ObjectMapper().readTree(result.getNode().getFirstChild().getTextContent());

        assertEquals("EXAMPLE\\sam \"s\"", json.path("user").asText());
        final JsonNode tab = json.path("layout").path("navigation").path("tabs").path(0);
        final JsonNode portlet = tab.path("content").path(0);
        assertEquals("/i?a=\"b\"\\c", portlet.path("iconUrl").asText());
        assertEquals("d", portlet.path("parameters").path("a\"b\"\\c").asText());
    }
}
