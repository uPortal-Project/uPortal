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
import static org.mockito.Mockito.mock;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.apereo.portal.api.portlet.PortletDelegationLocator;
import org.apereo.portal.portlet.delegation.PortletDelegationView;
import org.apereo.portal.web.view.JsonLibCompatibleJsonView;
import org.apereo.portal.web.view.ReportTableCsvView;
import org.apereo.portal.web.view.ReportTableHtmlView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.view.json.MappingJackson2JsonView;

/** The views that {@code mvcContext.xml} finds by name in {@code mvcViews.xml}. */
public class MvcViewsTest {

    private final View viewOfASite = mock(View.class);
    private GenericWebApplicationContext context;
    private ViewResolver resolver;

    @BeforeEach
    public void createViewResolver() {
        // The other beans of the file need the root context
        final DefaultListableBeanFactory definitions = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(definitions)
                .loadBeanDefinitions(new ClassPathResource("properties/contexts/mvcContext.xml"));
        context = new GenericWebApplicationContext(new MockServletContext());
        context.registerBeanDefinition(
                "xmlViewResolver", definitions.getBeanDefinition("xmlViewResolver"));
        context.registerBean(
                PortletDelegationLocator.class, () -> mock(PortletDelegationLocator.class));
        context.registerBean("noView", String.class, () -> "a bean of the portal");
        context.registerBean("siteView", View.class, () -> viewOfASite);
        context.refresh();
        resolver = context.getBean("xmlViewResolver", ViewResolver.class);
    }

    @AfterEach
    public void closeContext() {
        context.close();
    }

    @Test
    public void findsEachViewOfTheFile() throws Exception {
        final Map<String, Class<?>> expected =
                new TreeMap<>(
                        Map.of(
                                "json", MappingJackson2JsonView.class,
                                "jsonView", JsonLibCompatibleJsonView.class,
                                "dataTableCsvView", ReportTableCsvView.class,
                                "dataTableHtmlView", ReportTableHtmlView.class,
                                "portletDelegationView", PortletDelegationView.class));

        for (final Map.Entry<String, Class<?>> view : expected.entrySet()) {
            final View found = resolver.resolveViewName(view.getKey(), Locale.US);
            assertEquals(view.getValue(), found.getClass(), view.getKey());
            assertSame(found, resolver.resolveViewName(view.getKey(), Locale.GERMANY));
        }
    }

    @Test
    public void leavesAPathToTheJspResolver() throws Exception {
        assertNull(resolver.resolveViewName("/jsp/PortletError/cookies", Locale.US));
        assertEquals(1, ((Ordered) resolver).getOrder(), "before the JSP resolver");
    }

    @Test
    public void findsAViewBeanOfASite() throws Exception {
        assertSame(viewOfASite, resolver.resolveViewName("siteView", Locale.US));
    }

    @Test
    public void aBeanThatIsNoViewDoesNotBecomeOne() throws Exception {
        assertNull(resolver.resolveViewName("noView", Locale.US));
        assertNull(resolver.resolveViewName("xmlViewResolver", Locale.US));
    }
}
