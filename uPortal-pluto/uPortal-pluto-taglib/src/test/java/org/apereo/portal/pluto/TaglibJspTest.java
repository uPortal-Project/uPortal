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
package org.apereo.portal.pluto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.portlet.PortletConfig;
import javax.portlet.PortletMode;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSecurityException;
import javax.portlet.PortletSession;
import javax.portlet.PortletURL;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import javax.portlet.ResourceURL;
import javax.portlet.WindowState;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pluto's tag library in JSPs that Tomcat compiles and runs. Each of the four descriptors is used.
 * The tags with EL find the methods of the JSP and EL APIs by name at run time, so only a JSP shows
 * that they still work.
 */
public class TaglibJspTest {

    private static final String PORTLET_2 =
            "<%@ taglib prefix=\"p\" uri=\"http://java.sun.com/portlet_2_0\" %>";
    private static final String PORTLET_1 =
            "<%@ taglib prefix=\"p\" uri=\"http://java.sun.com/portlet\" %>";
    private static final String PORTLET_2_EL =
            "<%@ taglib prefix=\"p\" uri=\"http://portals.apache.org/pluto/portlet-el_2_0\" %>";
    private static final String PORTLET_1_EL =
            "<%@ taglib prefix=\"p\" uri=\"http://portals.apache.org/pluto/portlet-el\" %>";

    @TempDir private Path folder;

    private final RenderRequest request = mock(RenderRequest.class);
    private final RenderResponse response = mock(RenderResponse.class);
    private final PortletConfig config = mock(PortletConfig.class);
    private final Tomcat tomcat = new Tomcat();
    private File webapp;

    @BeforeEach
    public void startTomcat() throws Exception {
        when(request.getAttribute(PortletRequest.LIFECYCLE_PHASE))
                .thenReturn(PortletRequest.RENDER_PHASE);
        when(response.getNamespace()).thenReturn("ns_");
        when(response.createRenderURL()).thenAnswer(i -> url(PortletURL.class, "render"));
        when(response.createActionURL()).thenAnswer(i -> url(PortletURL.class, "action"));
        when(response.createResourceURL()).thenAnswer(i -> url(ResourceURL.class, "resource"));

        webapp = Files.createDirectory(folder.resolve("webapp")).toFile();
        tomcat.setBaseDir(folder.resolve("tomcat").toString());
        tomcat.setPort(0);
        final Context context = tomcat.addWebapp("", webapp.getPath());
        context.setParentClassLoader(getClass().getClassLoader());
        // The descriptors are in a directory of the class path here, and not in a jar
        ((StandardJarScanner) context.getJarScanner()).setScanAllDirectories(true);
        Tomcat.addServlet(context, "portlet", new PortletServlet());
        context.addServletMappingDecoded("/portlet", "portlet");
        tomcat.getConnector();
        tomcat.start();
    }

    @AfterEach
    public void stopTomcat() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** Dispatches to the JSP with the attributes that the portlet container sets. */
    @SuppressWarnings("serial")
    private final class PortletServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest servletRequest, HttpServletResponse servletResponse)
                throws jakarta.servlet.ServletException, IOException {
            servletRequest.setAttribute("javax.portlet.request", request);
            servletRequest.setAttribute("javax.portlet.response", response);
            servletRequest.setAttribute("javax.portlet.config", config);
            servletRequest.setAttribute("text", "from EL");
            servletRequest
                    .getRequestDispatcher("/" + servletRequest.getQueryString())
                    .forward(servletRequest, servletResponse);
        }
    }

    /** A URL whose text has all calls on it but toString(), in alphabetical order. */
    private static <T> T url(Class<T> type, String name) {
        final TreeSet<String> calls = new TreeSet<>();
        return type.cast(
                Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, method, args) -> {
                            if (method.getName().equals("toString")) {
                                return "/" + name + calls.stream().map(c -> "&" + c).collect(
                                        Collectors.joining());
                            }
                            calls.add(
                                    method.getName()
                                            + Stream.of(args)
                                                    .map(
                                                            a ->
                                                                    a instanceof Object[]
                                                                            ? Arrays.toString(
                                                                                    (Object[]) a)
                                                                            : a.toString())
                                                    .collect(Collectors.joining(",", "(", ")")));
                            return null;
                        }));
    }

    private HttpResponse<String> get(String... jsp) throws Exception {
        // A name of its own, because Tomcat looks for a changed JSP every few seconds only. A session
        // would add its id to each URL
        final File view = File.createTempFile("view", ".jsp", webapp);
        Files.writeString(
                view.toPath(), "<%@ page session=\"false\" %>" + String.join("", jsp));
        final URI uri =
                URI.create(
                        "http://localhost:"
                                + tomcat.getConnector().getLocalPort()
                                + "/portlet?"
                                + view.getName());
        return HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(uri).build(),
                        HttpResponse.BodyHandlers.ofString());
    }

    private void assertRenders(String expected, String... jsp) throws Exception {
        final HttpResponse<String> page = get(jsp);
        assertEquals(200, page.statusCode(), page.body());
        assertEquals(expected, page.body());
    }

    @Test
    public void namespace() throws Exception {
        for (String taglib : List.of(PORTLET_1, PORTLET_2, PORTLET_1_EL, PORTLET_2_EL)) {
            assertRenders("ns_id", taglib, "<p:namespace/>id");
        }
    }

    @Test
    public void urlsOfPortlet2AreEscaped() throws Exception {
        assertRenders(
                "/render&amp;setParameter(a,[1, 2])&amp;setParameter(b,[&lt;&#039;&#034;])",
                PORTLET_2,
                "<p:renderURL>",
                "<p:param name=\"a\" value=\"1\"/><p:param name=\"b\" value=\"<'&quot;\"/>",
                "<p:param name=\"a\" value=\"2\"/>",
                "</p:renderURL>");
        assertRenders(
                "/action&setParameter(a,[1])",
                PORTLET_2,
                "<p:actionURL escapeXml=\"false\"><p:param name=\"a\" value=\"1\"/></p:actionURL>");
    }

    @Test
    public void aPortletCanTurnTheEscapingOff() throws Exception {
        when(config.getContainerRuntimeOptions())
                .thenReturn(Map.of("javax.portlet.escapeXml", new String[] {"false"}));
        assertRenders(
                "/render&setParameter(a,[1])/resource&setResourceID(r)",
                PORTLET_2,
                "<p:renderURL><p:param name=\"a\" value=\"1\"/></p:renderURL>",
                "<p:resourceURL id=\"r\"/>");
    }

    @Test
    public void urlsOfPortlet1AreNotEscaped() throws Exception {
        assertRenders(
                "/render&setParameter(a,[1])",
                PORTLET_1,
                "<p:renderURL><p:param name=\"a\" value=\"1\"/></p:renderURL>");
    }

    @Test
    public void modeStateSecurityAndVariable() throws Exception {
        assertRenders(
                "[/action&setPortletMode(edit)&setSecure(true)&setWindowState(maximized)]",
                PORTLET_2,
                "<p:actionURL var=\"u\" escapeXml=\"false\" portletMode=\"edit\"",
                " windowState=\"maximized\" secure=\"true\"/>",
                "[${u}]");
        assertRenders(
                "/render&setPortletMode(print)&setWindowState(half)",
                PORTLET_1,
                "<p:renderURL portletMode=\"print\" windowState=\"half\"/>");
    }

    @Test
    public void resourceUrl() throws Exception {
        assertRenders(
                "/resource&addProperty(k,v)&setCacheability(cacheLevelPage)&setParameter(a,[1])"
                        + "&setResourceID(r)",
                PORTLET_2,
                "<p:resourceURL id=\"r\" cacheability=\"cacheLevelPage\" escapeXml=\"false\">",
                "<p:param name=\"a\" value=\"1\"/><p:property name=\"k\" value=\"v\"/>",
                "</p:resourceURL>");
    }

    /** A URL takes only the values of the constants, and the tag their names too. */
    @Test
    public void resourceUrlTakesTheNamesOfTheCacheability() throws Exception {
        for (String name : new String[] {"FULL", "PORTLET", "PAGE"}) {
            final Object value = ResourceURL.class.getField(name).get(null);
            for (Object cacheability : new Object[] {name, value}) {
                assertRenders(
                        "/resource&setCacheability(" + value + ")",
                        PORTLET_2,
                        "<p:resourceURL cacheability=\"" + cacheability + "\" escapeXml=\"false\"/>");
            }
        }
    }

    @Test
    public void currentRenderParametersAreCopiedAndAnEmptyParameterRemovesOne() throws Exception {
        when(request.getPrivateParameterMap())
                .thenReturn(
                        Map.of("keep", new String[] {"1", "2"}, "remove", new String[] {"3"}));
        assertRenders(
                "/render&setParameter(keep,[1, 2])&setParameter(new,[4])",
                PORTLET_2,
                "<p:renderURL copyCurrentRenderParameters=\"true\" escapeXml=\"false\">",
                "<p:param name=\"remove\" value=\"\"/><p:param name=\"new\" value=\"4\"/>",
                "</p:renderURL>");
    }

    /** The tags with EL are for pages in which Tomcat doesn't evaluate it, as in a web.xml 2.3. */
    @Test
    public void parametersWithEl() throws Exception {
        final String noEl = "<%@ page isELIgnored=\"true\" %>";
        assertRenders(
                "/render&setParameter(a,[from EL])/resource&addProperty(k,from EL)",
                noEl,
                PORTLET_2_EL,
                "<p:renderURL escapeXml=\"false\"><p:param name=\"a\" value=\"${text}\"/>",
                "</p:renderURL>",
                "<p:resourceURL escapeXml=\"false\"><p:property name=\"k\" value=\"${text}\"/>",
                "</p:resourceURL>");
        assertRenders(
                "/action&setParameter(a,[from EL])",
                noEl,
                PORTLET_1_EL,
                "<p:actionURL><p:param name=\"a\" value=\"${text}\"/></p:actionURL>");
    }

    @Test
    public void objectsOfPortlet2() throws Exception {
        final PortletSession session = mock(PortletSession.class);
        final PortletPreferences preferences = mock(PortletPreferences.class);
        when(session.getAttributeMap()).thenReturn(Collections.singletonMap("s", "session"));
        when(preferences.getMap())
                .thenReturn(Collections.singletonMap("p", new String[] {"preference"}));
        when(request.getPortletSession(false)).thenReturn(session);
        when(request.getPreferences()).thenReturn(preferences);
        when(config.getPortletName()).thenReturn("name");
        assertRenders(
                "session preference name ns_ true true",
                PORTLET_2,
                "<p:defineObjects/>",
                "${portletSessionScope.s} ${portletPreferencesValues.p[0]} ",
                "<%= portletConfig.getPortletName() %> <%= renderResponse.getNamespace() %> ",
                "<%= renderRequest.getPreferences() == portletPreferences %> ",
                "<%= actionRequest == null && resourceRequest == null && eventRequest == null %>");
    }

    @Test
    public void objectsOfPortlet1() throws Exception {
        when(config.getPortletName()).thenReturn("name");
        assertRenders(
                "name ns_ true",
                PORTLET_1,
                "<p:defineObjects/><%= portletConfig.getPortletName() %> ",
                "<%= renderResponse.getNamespace() %> <%= renderRequest != null %>");
    }

    @Test
    public void aModeThatThePortletDoesNotHaveIsAnError() throws Exception {
        final PortletURL url = mock(PortletURL.class);
        doThrow(new javax.portlet.PortletModeException("no such mode", PortletMode.EDIT))
                .when(url)
                .setPortletMode(PortletMode.EDIT);
        doThrow(new javax.portlet.WindowStateException("no such state", WindowState.MAXIMIZED))
                .when(url)
                .setWindowState(WindowState.MAXIMIZED);
        doThrow(new PortletSecurityException("not secure")).when(url).setSecure(true);
        when(response.createRenderURL()).thenReturn(url);
        for (String attribute :
                List.of("portletMode=\"edit\"", "windowState=\"maximized\"", "secure=\"true\"")) {
            final HttpResponse<String> page = get(PORTLET_2, "<p:renderURL " + attribute + "/>");
            assertEquals(500, page.statusCode(), attribute);
            assertTrue(page.body().contains("jakarta.servlet.jsp.JspException"), page.body());
        }
    }

    @Test
    public void aParameterOutsideAUrlIsAnError() throws Exception {
        final HttpResponse<String> page = get(PORTLET_2, "<p:param name=\"a\" value=\"1\"/>");
        assertEquals(500, page.statusCode());
        assertTrue(page.body().contains("must have a actionURL, renderURL"), page.body());
    }
}
