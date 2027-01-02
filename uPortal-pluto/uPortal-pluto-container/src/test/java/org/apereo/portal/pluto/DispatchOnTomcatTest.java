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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.portlet.PortletConfig;
import javax.portlet.PortletException;
import javax.portlet.PortletRequest;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.pluto.container.PortletInvokerService;
import org.apache.pluto.container.PortletRequestContext;
import org.apache.pluto.container.impl.PortletRequestDispatcherImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A portlet's request dispatcher on Tomcat. The container works out the paths and attributes that the
 * other servlet sees from those that Tomcat sets, by their jakarta.servlet names.
 */
public class DispatchOnTomcatTest {

    /** What the portlet does with its dispatcher. */
    private interface Dispatch {
        void to(PortletRequestDispatcherImpl dispatcher, RenderRequest request, RenderResponse response)
                throws PortletException, IOException;
    }

    @TempDir private Path folder;

    // Mockito keeps the class loader of the thread that asks for a mock of a type first. On Tomcat's
    // threads that is the one of the web application, which stops with the test
    private final RenderRequest request = mock(RenderRequest.class);
    private final RenderResponse response = mock(RenderResponse.class);
    private final PortletRequestContext requestContext = mock(PortletRequestContext.class);
    private final PortletConfig config = mock(PortletConfig.class);
    private final Tomcat tomcat = new Tomcat();
    private final Map<String, Object> attributes = new HashMap<>();
    private volatile Dispatch dispatch;
    private volatile String target;

    @BeforeEach
    public void startTomcat() throws Exception {
        tomcat.setBaseDir(folder.resolve("tomcat").toString());
        tomcat.setPort(0);
        final Context context = tomcat.addContext("/app", Files.createDirectory(folder.resolve("webapp")).toString());
        add(context, "portlet", "/portlet/*", new PortletServlet());
        add(context, "target", "/target/*", new TargetServlet());
        add(context, "outer", "/outer/*", new NestedServlet());
        add(context, "failing", "/failing", new FailingServlet());
        tomcat.getConnector();
        tomcat.start();
    }

    private static void add(Context context, String name, String path, HttpServlet servlet) {
        Tomcat.addServlet(context, name, servlet);
        context.addServletMappingDecoded(path, name);
    }

    @AfterEach
    public void stopTomcat() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** Calls the dispatcher as a portlet that uPortal renders does. */
    @SuppressWarnings("serial")
    private final class PortletServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest servletRequest, HttpServletResponse servletResponse)
                throws ServletException, IOException {
            attributes.put(PortletRequest.LIFECYCLE_PHASE, PortletRequest.RENDER_PHASE);
            attributes.put(PortletInvokerService.REQUEST_CONTEXT, requestContext);
            when(request.getAttribute(anyString()))
                    .thenAnswer(i -> attributes.get(i.<String>getArgument(0)));
            doAnswer(i -> attributes.put(i.getArgument(0), i.getArgument(1)))
                    .when(request)
                    .setAttribute(anyString(), any());
            doAnswer(i -> attributes.remove(i.<String>getArgument(0)))
                    .when(request)
                    .removeAttribute(anyString());
            when(request.getParameterMap())
                    .thenReturn(Collections.singletonMap("render", new String[] {"parameter"}));
            when(request.getContextPath()).thenReturn("/app");
            when(response.getWriter()).thenReturn(servletResponse.getWriter());
            when(requestContext.getServletRequest()).thenReturn(servletRequest);
            when(requestContext.getServletResponse()).thenReturn(servletResponse);
            when(requestContext.getServletContext()).thenReturn(getServletContext());
            when(requestContext.getPortletConfig()).thenReturn(config);
            when(requestContext.getAttribute(anyString(), any()))
                    .thenAnswer(
                            i ->
                                    i.<jakarta.servlet.ServletRequest>getArgument(1)
                                            .getAttribute(i.getArgument(0)));
            final boolean named = !target.startsWith("/");
            final RequestDispatcher dispatcher =
                    named
                            ? getServletContext().getNamedDispatcher(target)
                            : getServletContext().getRequestDispatcher(target);
            try {
                dispatch.to(new PortletRequestDispatcherImpl(dispatcher, named), request, response);
            } catch (PortletException e) {
                servletResponse.getWriter().print("PortletException of " + e.getCause());
            }
        }
    }

    /** Writes what it sees of the request. */
    @SuppressWarnings("serial")
    private static final class TargetServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            response.getWriter()
                    .print(
                            String.join(
                                            " ",
                                            request.getContextPath(),
                                            request.getServletPath(),
                                            request.getPathInfo(),
                                            request.getQueryString(),
                                            request.getRequestURI())
                                    + include(request)
                                    + forward(request)
                                    + parameters(request));
        }

        private static String include(HttpServletRequest request) {
            return names(
                    request,
                    "\ninclude",
                    RequestDispatcher.INCLUDE_CONTEXT_PATH,
                    RequestDispatcher.INCLUDE_SERVLET_PATH,
                    RequestDispatcher.INCLUDE_PATH_INFO,
                    RequestDispatcher.INCLUDE_QUERY_STRING,
                    RequestDispatcher.INCLUDE_REQUEST_URI);
        }

        private static String forward(HttpServletRequest request) {
            return names(
                    request,
                    "\nforward",
                    RequestDispatcher.FORWARD_CONTEXT_PATH,
                    RequestDispatcher.FORWARD_SERVLET_PATH,
                    RequestDispatcher.FORWARD_PATH_INFO,
                    RequestDispatcher.FORWARD_QUERY_STRING,
                    RequestDispatcher.FORWARD_REQUEST_URI);
        }

        private static String names(HttpServletRequest request, String kind, String... names) {
            return Stream.of(names)
                    .map(name -> String.valueOf(request.getAttribute(name)))
                    .collect(Collectors.joining(" ", kind + " ", ""));
        }

        private static String parameters(HttpServletRequest request) {
            return request.getParameterMap().entrySet().stream()
                    .map(e -> e.getKey() + "=" + String.join(",", e.getValue()))
                    .sorted()
                    .collect(Collectors.joining(" ", "\nparameters ", ""));
        }
    }

    /** Goes on to the target itself. */
    @SuppressWarnings("serial")
    private static final class NestedServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            final RequestDispatcher dispatcher =
                    request.getRequestDispatcher("/target/nested?n=1");
            if ("/forward".equals(request.getAttribute(RequestDispatcher.INCLUDE_PATH_INFO))) {
                dispatcher.forward(request, response);
            } else {
                dispatcher.include(request, response);
            }
        }
    }

    @SuppressWarnings("serial")
    private static final class FailingServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response)
                throws ServletException {
            throw new ServletException("outer", new IllegalStateException("inner"));
        }
    }

    private String get(String target, Dispatch dispatch) throws Exception {
        this.target = target;
        this.dispatch = dispatch;
        final URI uri =
                URI.create(
                        "http://localhost:"
                                + tomcat.getConnector().getLocalPort()
                                + "/app/portlet/page?q=portal");
        final HttpResponse<String> response =
                HttpClient.newHttpClient()
                        .send(
                                HttpRequest.newBuilder(uri).build(),
                                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }

    /** The paths are those of the servlet, because no servlet comes before it (PLT.19.3). */
    @Test
    public void include() throws Exception {
        assertEquals(
                String.join(
                        "\n",
                        "/app /target /info t=1 /app/target/info",
                        "include /app /target /info t=1 /app/target/info",
                        "forward null null null null null",
                        "parameters render=parameter t=1"),
                get("/target/info?t=1", (d, req, res) -> d.include(req, res)));
    }

    /** So are the attributes, and not those of the portal's own request (PLT.19.4). */
    @Test
    public void forward() throws Exception {
        assertEquals(
                String.join(
                        "\n",
                        "/app /target /info t=1 /app/target/info",
                        "include null null null null null",
                        "forward /app /target /info t=1 /app/target/info",
                        "parameters render=parameter t=1"),
                get("/target/info?t=1", (d, req, res) -> d.forward(req, res)));
    }

    /** A servlet has no path when it is chosen by its name. */
    @Test
    public void namedInclude() throws Exception {
        assertEquals(
                String.join(
                        "\n",
                        "null null null null null",
                        "include null null null null null",
                        "forward null null null null null",
                        "parameters render=parameter"),
                get("target", (d, req, res) -> d.include(req, res)));
    }

    /** The first servlet includes a second one. */
    @Test
    public void nestedInclude() throws Exception {
        assertEquals(
                String.join(
                        "\n",
                        "/app /outer /include o=1 /app/outer/include",
                        "include /app /target /nested n=1 /app/target/nested",
                        "forward null null null null null",
                        "parameters n=1 o=1 render=parameter"),
                get("/outer/include?o=1", (d, req, res) -> d.include(req, res)));
    }

    /** The first servlet forwards to a second one, which sees the paths of the first. */
    @Test
    public void nestedForward() throws Exception {
        assertEquals(
                String.join(
                        "\n",
                        "/app /outer /forward o=1 /app/outer/forward",
                        "include null null null null null",
                        "forward /app /outer /forward o=1 /app/outer/forward",
                        "parameters n=1 o=1 render=parameter"),
                get("/outer/forward?o=1", (d, req, res) -> d.include(req, res)));
    }

    @Test
    public void theCauseOfAServletExceptionIsKept() throws Exception {
        assertEquals(
                "PortletException of java.lang.IllegalStateException: inner",
                get("/failing", (d, req, res) -> d.include(req, res)));
    }
}
