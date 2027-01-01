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

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.Filter;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.catalina.Context;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

/** What Tomcat answers to parameters it can't read, with the filters in the order of web.xml. */
public class RequestParametersFilterTest {

    private static final String FORM = "application/x-www-form-urlencoded";

    @TempDir public File temp;

    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private Tomcat tomcat;

    /** Hides the cause, as the XSLT rendering does. */
    private static final class Page extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            try {
                response.getWriter().print("a=" + request.getParameter("a"));
            } catch (IllegalStateException e) {
                throw new RuntimeException("Failed to transform document", e);
            }
        }
    }

    @BeforeEach
    public void startTomcat() throws Exception {
        log.start();
        logger().addAppender(log);
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectory(temp.toPath().resolve("tomcat")).toString());
        final Connector connector = new Connector();
        connector.setPort(0);
        connector.setMaxParameterCount(100);
        tomcat.getService().addConnector(connector);
        tomcat.setConnector(connector);
        final File docBase = Files.createDirectory(temp.toPath().resolve("webapp")).toFile();
        final Context context = tomcat.addContext("", docBase.getPath());
        addFilter(context, "requestParametersFilter", new RequestParametersFilter());
        addFilter(context, "ExceptionLoggingFilter", new ExceptionLoggingFilter());
        Tomcat.addServlet(context, "page", new Page())
                .setMultipartConfigElement(new MultipartConfigElement("", -1, 1000, 0));
        context.addServletMappingDecoded("/page", "page");
        tomcat.start();
    }

    @AfterEach
    public void stopTomcat() throws Exception {
        logger().detachAppender(log);
        tomcat.stop();
        tomcat.destroy();
    }

    private static Logger logger() {
        return (Logger) LoggerFactory.getLogger(ExceptionLoggingFilter.class);
    }

    private static void addFilter(Context context, String name, Filter filter) {
        final FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        context.addFilterDef(def);
        final FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPattern("/*");
        context.addFilterMap(map);
    }

    @Test
    public void goodParametersReachThePage() throws Exception {
        assertEquals("a=b c", get("?a=b%20c").body);
        assertEquals("a=1", post(FORM, "a=1").body);
        assertEquals("a=null", get("").body);
    }

    @Test
    public void aBrokenParameterIsABadRequest() throws Exception {
        assertRefused(400, get("?a=1&x=%zz"));
        assertRefused(400, get("?a=1&x=%ff"));
        assertRefused(400, post(FORM, "a=1&x=%zz"));
    }

    @Test
    public void aFormOverTheLimitIsABadRequest() throws Exception {
        assertEquals("a=1", post(FORM, "a=1&" + fields(99)).body);
        assertRefused(400, post(FORM, "a=1&" + fields(100)));
    }

    @Test
    public void anUploadOverTheLimitIsTooLarge() throws Exception {
        final String upload =
                "--x\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\n"
                        + "u".repeat(2000)
                        + "\r\n--x--\r\n";
        assertRefused(413, post("multipart/form-data; boundary=x", upload));
    }

    private static String fields(int count) {
        return IntStream.range(0, count).mapToObj(i -> "f=" + i).collect(Collectors.joining("&"));
    }

    private void assertRefused(int status, Answer answer) {
        assertEquals(status, answer.status);
        assertFalse(answer.body.contains("Failed to transform"), answer.body);
        assertTrue(log.list.isEmpty(), log.list.toString());
    }

    private record Answer(int status, String body) {}

    private Answer get(String query) throws Exception {
        return answer(open(query));
    }

    private Answer post(String type, String body) throws Exception {
        final HttpURLConnection connection = open("");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", type);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
        }
        return answer(connection);
    }

    /** A URI or HttpClient refuses the broken codes that these tests send. */
    private HttpURLConnection open(String query) throws Exception {
        final int port = tomcat.getConnector().getLocalPort();
        return (HttpURLConnection)
                new URL("http://localhost:" + port + "/page" + query).openConnection();
    }

    private static Answer answer(HttpURLConnection connection) throws IOException {
        final int status = connection.getResponseCode();
        try (InputStream in =
                status < 400 ? connection.getInputStream() : connection.getErrorStream()) {
            return new Answer(status, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
