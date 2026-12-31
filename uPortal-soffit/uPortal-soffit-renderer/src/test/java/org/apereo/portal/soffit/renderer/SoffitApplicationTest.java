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
package org.apereo.portal.soffit.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.ServletRegistration;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apereo.portal.soffit.Headers;
import org.apereo.portal.soffit.model.v1_0.Bearer;
import org.apereo.portal.soffit.service.BearerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * A soffit with only what docs/developer/soffits/minimal_soffit.md and soffit_data_model.md tell a
 * developer to write. Like Spring Boot, the context doesn't allow beans that need each other.
 */
public class SoffitApplicationTest {

    /** Spring Boot's own annotation would bring Spring MVC. */
    @EnableWebMvc
    @SoffitApplication
    public static class Application {

        @SoffitModelAttribute("greeting")
        public String greet(Bearer bearer) {
            return "Hello " + bearer.getUsername();
        }
    }

    @TempDir public File folder;

    private final AnnotationConfigWebApplicationContext context =
            new AnnotationConfigWebApplicationContext() {
                @Override
                protected void customizeBeanFactory(DefaultListableBeanFactory beanFactory) {
                    super.customizeBeanFactory(beanFactory);
                    beanFactory.setAllowCircularReferences(false);
                }
            };
    private final Tomcat tomcat = new Tomcat();

    @BeforeEach
    public void startSoffit() throws Exception {
        final File webapp = Files.createDirectory(folder.toPath().resolve("webapp")).toFile();
        final File views = new File(webapp, "WEB-INF/soffit/my-soffit");
        assertTrue(views.mkdirs());
        Files.writeString(
                new File(views, "view.jsp").toPath(),
                "<h2>Hello World!</h2><p>${greeting}, ${bearer.groups}</p>");

        context.register(Application.class);
        tomcat.setBaseDir(Files.createDirectory(folder.toPath().resolve("tomcat")).toString());
        tomcat.setPort(0);
        final Context servletContext = tomcat.addWebapp("", webapp.getPath());
        servletContext.setParentClassLoader(getClass().getClassLoader());
        // Spring MVC in place of Tomcat's default servlet, as Spring Boot does it
        servletContext.addServletContainerInitializer(
                (classes, servlets) -> {
                    final ServletRegistration.Dynamic dispatcher =
                            servlets.addServlet("dispatcher", new DispatcherServlet(context));
                    dispatcher.setLoadOnStartup(1);
                    dispatcher.addMapping("/");
                },
                null);
        tomcat.getConnector();
        tomcat.start();
    }

    @AfterEach
    public void stopSoffit() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    @Test
    public void rendersItsView() throws Exception {
        final Bearer bearer =
                context.getBean(BearerService.class)
                        .createBearer(
                                "student",
                                Collections.emptyMap(),
                                List.of("Students"),
                                new Date(System.currentTimeMillis() + 60_000L));
        final URI uri =
                URI.create(
                        "http://localhost:"
                                + tomcat.getConnector().getLocalPort()
                                + "/soffit/my-soffit");
        final HttpRequest request =
                HttpRequest.newBuilder(uri)
                        .header(
                                Headers.AUTHORIZATION.getName(),
                                Headers.BEARER_TOKEN_PREFIX + bearer.getEncryptedToken())
                        .build();

        final HttpResponse<String> response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode(), response.body());
        assertEquals(
                "<h2>Hello World!</h2><p>Hello student, [Students]</p>", response.body().trim());
    }
}
