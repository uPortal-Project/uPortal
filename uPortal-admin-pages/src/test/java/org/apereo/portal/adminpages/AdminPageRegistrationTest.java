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
package org.apereo.portal.adminpages;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.util.TreeSet;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * A page has two halves: its portlet in {@code WEB-INF/portlet.xml}, whose definitions carry the
 * permission and the permalink, and its controller. One without the other answers 404.
 */
public class AdminPageRegistrationTest {

    private static final File PORTLET_XML =
            new File("../uPortal-webapp/src/main/webapp/WEB-INF/portlet.xml");

    @Test
    public void everyPortletThatIsAnAdminPageHasAController() throws Exception {
        final TreeSet<String> portlets = pagesInPortletXml();
        assertFalse(portlets.isEmpty());
        assertEquals(portlets, pagesOfControllers());
    }

    private static TreeSet<String> pagesInPortletXml() throws Exception {
        final TreeSet<String> pages = new TreeSet<>();
        final NodeList portlets =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(PORTLET_XML)
                        .getElementsByTagName("portlet");
        for (int i = 0; i < portlets.getLength(); i++) {
            final Element portlet = (Element) portlets.item(i);
            final boolean adminPageClass =
                    AdminPagePortlet.class.getName().equals(text(portlet, "portlet-class"));
            final NodeList params = portlet.getElementsByTagName("init-param");
            String page = null;
            for (int j = 0; j < params.getLength(); j++) {
                final Element param = (Element) params.item(j);
                if (AdminPageRegistry.PAGE_INIT_PARAM.equals(text(param, "name"))) {
                    page = text(param, "value");
                }
            }
            assertEquals(adminPageClass, page != null, text(portlet, "portlet-name"));
            if (page != null) {
                pages.add(page);
            }
        }
        return pages;
    }

    private static TreeSet<String> pagesOfControllers() {
        final TreeSet<String> pages = new TreeSet<>();
        final ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        scanner.findCandidateComponents(AdminPagesConfiguration.class.getPackageName())
                .forEach(
                        candidate -> {
                            final AdminPage page =
                                    AnnotationUtils.findAnnotation(
                                            ClassUtils.resolveClassName(
                                                    candidate.getBeanClassName(), null),
                                            AdminPage.class);
                            assertNotNull(page, candidate.getBeanClassName());
                            pages.add(page.value());
                        });
        return pages;
    }

    private static String text(Element parent, String name) {
        return parent.getElementsByTagName(name).item(0).getTextContent().trim();
    }
}
