/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.spring.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;
import java.util.Map;
import org.apereo.portal.api.portlet.PortletDelegationLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.ModelAndView;

/**
 * What a site's own controller under {@code /api} gets from the view resolvers of mvcContext.xml.
 * uPortal's controllers there return their JSON, or use the view {@code jsonView}.
 */
public class ApiViewsTest {

    private GenericWebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    public void createViewResolvers() {
        // The other beans of the file need the root context
        final DefaultListableBeanFactory definitions = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(definitions)
                .loadBeanDefinitions(new ClassPathResource("properties/contexts/mvcContext.xml"));
        context = new GenericWebApplicationContext(new MockServletContext());
        for (final String name : List.of("xmlViewResolver", "jspViewResolver")) {
            context.registerBeanDefinition(name, definitions.getBeanDefinition(name));
        }
        // For another view of the same file
        context.registerBean(
                PortletDelegationLocator.class, () -> mock(PortletDelegationLocator.class));
        context.registerBean(SiteController.class, SiteController::new);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    public void closeContext() {
        context.close();
    }

    @Test
    public void theViewJsonAnswersInJsonForEveryPath() throws Exception {
        for (final String path : List.of("/names.json", "/names", "/names/jane.xml")) {
            final MockHttpServletResponse response =
                    mvc.perform(get(path).header("Accept", "application/xml"))
                            .andReturn()
                            .getResponse();

            assertEquals("application/json;charset=UTF-8", response.getContentType(), path);
            assertEquals(List.of("no-store"), response.getHeaders("Cache-Control"), path);
            assertEquals("{\"names\":[\"one\",\"two\"]}", response.getContentAsString(), path);
        }
    }

    /** The upgrade notes tell sites to add {@code @ResponseBody} to such a method. */
    @Test
    public void anObjectWithoutAViewIsLookedForAsAJsp() throws Exception {
        assertEquals(
                "/WEB-INF/object.jsp",
                mvc.perform(get("/object")).andReturn().getResponse().getForwardedUrl());
    }

    @Controller
    private static class SiteController {

        @GetMapping({"/names.json", "/names", "/names/{user}"})
        public ModelAndView names() {
            return new ModelAndView("json", "names", List.of("one", "two"));
        }

        @GetMapping("/object")
        @ModelAttribute("object")
        public Map<String, String> object() {
            return Map.of("name", "one");
        }
    }
}
