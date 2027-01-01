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
package org.apereo.portal.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.catalina.Context;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.ErrorPage;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.filter.CharacterEncodingFilter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** The portal's page for a 500 says its charset, also after Spring cleared the content type. */
public class ErrorPageCharsetTest {

    private static final File WEBAPP = new File("src/main/webapp");

    @TempDir public File temp;

    private Tomcat tomcat;

    /** What DispatcherServlet does with an exception that no handler takes */
    private static final class Controller extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException {
            response.setContentType("application/json");
            response.setHeader("Content-Type", null);
            throw new ServletException("Request processing failed");
        }
    }

    @BeforeEach
    public void startTomcat() throws Exception {
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectory(temp.toPath().resolve("tomcat")).toString());
        final Connector connector = new Connector();
        connector.setPort(0);
        tomcat.getService().addConnector(connector);
        tomcat.setConnector(connector);
        final Context context = tomcat.addContext("", WEBAPP.getAbsolutePath());
        final FilterDef encoding = new FilterDef();
        encoding.setFilterName("CharacterEncodingFilter");
        encoding.setFilter(new CharacterEncodingFilter("UTF-8", true));
        context.addFilterDef(encoding);
        final FilterMap everything = new FilterMap();
        everything.setFilterName("CharacterEncodingFilter");
        everything.addURLPattern("/*");
        context.addFilterMap(everything);
        Tomcat.addServlet(context, "files", "org.apache.catalina.servlets.DefaultServlet");
        context.addServletMappingDecoded("/", "files");
        Tomcat.addServlet(context, "controller", new Controller());
        context.addServletMappingDecoded("/controller", "controller");
        useWebXml(context);
        tomcat.start();
    }

    @AfterEach
    public void stopTomcat() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** The MIME types and error pages of the portal */
    private static void useWebXml(Context context) throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        final Document webXml =
                factory.newDocumentBuilder().parse(new File(WEBAPP, "WEB-INF/web.xml"));
        final NodeList types = webXml.getElementsByTagName("mime-mapping");
        for (int i = 0; i < types.getLength(); i++) {
            final Element type = (Element) types.item(i);
            context.addMimeMapping(text(type, "extension"), text(type, "mime-type"));
        }
        final NodeList pages = webXml.getElementsByTagName("error-page");
        for (int i = 0; i < pages.getLength(); i++) {
            final Element page = (Element) pages.item(i);
            final ErrorPage errorPage = new ErrorPage();
            errorPage.setErrorCode(text(page, "error-code"));
            errorPage.setLocation(text(page, "location"));
            context.addErrorPage(errorPage);
        }
    }

    private static String text(Element parent, String name) {
        return parent.getElementsByTagName(name).item(0).getTextContent().trim();
    }

    @Test
    public void thePageForA500HasItsCharset() throws Exception {
        assertPage(500, "/controller");
    }

    @Test
    public void thePageItselfHasItOnce() throws Exception {
        assertPage(200, "/500.html");
    }

    private void assertPage(int status, String path) throws Exception {
        final int port = tomcat.getConnector().getLocalPort();
        final HttpURLConnection connection =
                (HttpURLConnection)
                        URI.create("http://localhost:" + port + path).toURL().openConnection();
        assertEquals(status, connection.getResponseCode());
        assertEquals("text/html;charset=UTF-8", connection.getContentType());
        try (InputStream in =
                status == 200 ? connection.getInputStream() : connection.getErrorStream()) {
            final String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(body.contains("An Error Has Occurred"), body);
        }
    }
}
