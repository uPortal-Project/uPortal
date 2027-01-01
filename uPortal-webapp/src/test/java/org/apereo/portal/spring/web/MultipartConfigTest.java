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
package org.apereo.portal.spring.web;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.spring.context.SpringXmlContextValidator.DefinitionsOnlyContext;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.multipart.support.StandardServletMultipartResolver;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * P5-a: Tomcat parses multipart requests through StandardServletMultipartResolver. The limits that
 * CommonsMultipartResolver set (100000 bytes per request) are in web.xml, on the DispatcherServlets
 * that may get uploads. The NoMultipartDispatcherServlets leave the body to the portlets, and
 * nothing reads an upload on /Login, so neither parses it.
 */
public class MultipartConfigTest {

    @Test
    public void theRootContextUsesTheServletContainersMultipartParser() {
        final DefinitionsOnlyContext context =
                new DefinitionsOnlyContext(
                        null, new ClassPathResource("properties/contexts/mvcContext.xml"));
        context.loadDefinitions();
        assertEquals(
                StandardServletMultipartResolver.class.getName(),
                context.getBeanFactory().getBeanDefinition("multipartResolver").getBeanClassName());
    }

    @Test
    public void eachDispatcherServletKeepsTheOldSizeLimit() throws Exception {
        final Document webXml =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new File("src/main/webapp/WEB-INF/web.xml"));
        final Map<String, String> limits = new TreeMap<>();
        final NodeList servlets = webXml.getElementsByTagName("servlet");
        for (int i = 0; i < servlets.getLength(); i++) {
            final Element servlet = (Element) servlets.item(i);
            final String servletClass = text(servlet, "servlet-class");
            if (!servletClass.endsWith("DispatcherServlet")) {
                continue;
            }
            final NodeList config = servlet.getElementsByTagName("multipart-config");
            final String limit =
                    config.getLength() == 0
                            ? null
                            : text((Element) config.item(0), "max-request-size")
                                    + "/"
                                    + text((Element) config.item(0), "max-file-size")
                                    + "/"
                                    + text((Element) config.item(0), "file-size-threshold");
            if (servletClass.endsWith("NoMultipartDispatcherServlet")
                    || "AuthenticationDispatcherServlet".equals(text(servlet, "servlet-name"))) {
                assertNull(limit, text(servlet, "servlet-name"));
            } else {
                limits.put(text(servlet, "servlet-name"), limit);
            }
        }
        final String expected = "100000/-1/10240";
        assertEquals(
                "{AdminPagesServlet="
                        + expected
                        + ", AnalyticsEventsServlet="
                        + expected
                        + ", HealthCheckServlet="
                        + expected
                        + ", MVCDispatcherServlet="
                        + expected
                        + "}",
                limits.toString());
    }

    /** The import endpoint reads its upload as the MultipartFile named "file". */
    @Test
    public void anUploadReachesTheControllerAsAMultipartFile() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/import");
        request.setContentType("multipart/form-data; boundary=x");
        final MockPart part =
                new MockPart("file", "user.xml", "<user/>".getBytes(StandardCharsets.UTF_8));
        part.getHeaders().set("Content-Type", "text/xml");
        request.addPart(part);

        final StandardServletMultipartResolver resolver = new StandardServletMultipartResolver();
        assertTrue(resolver.isMultipart(request));
        final MultipartHttpServletRequest multipart = resolver.resolveMultipart(request);
        final MultipartFile file = multipart.getFile("file");
        assertEquals("user.xml", file.getOriginalFilename());
        assertEquals("<user/>", new String(file.getBytes(), StandardCharsets.UTF_8));
    }

    private static String text(Element parent, String tag) {
        final NodeList nodes = parent.getElementsByTagName(tag);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent().trim();
    }
}
