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
package org.apereo.portal.spring.web.bind.annotation.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * The annotation-handler support classes that Spring Framework 5 removed and the vendored portlet
 * {@code AnnotationMethodHandlerAdapter} builds on.
 */
public class HandlerMethodSupportTest {

    @Controller
    public static class GreetingController {
        boolean binderInitialised;

        @InitBinder
        public void initBinder(WebDataBinder binder) {
            binderInitialised = true;
        }

        @ModelAttribute("salutation")
        public String salutation() {
            return "Hello";
        }

        @RequestMapping("greet")
        public String greet(
                @RequestParam("name") String name,
                @ModelAttribute("salutation") String salutation) {
            return salutation + " " + name;
        }
    }

    @Controller
    public static class HeadersController {
        @RequestMapping("headers")
        public Object headers(@RequestHeader HttpHeaders headers) {
            return headers;
        }

        @RequestMapping("multiValueMap")
        public Object multiValueMap(@RequestHeader MultiValueMap<String, String> headers) {
            return headers;
        }

        @RequestMapping("map")
        public Object map(@RequestHeader Map<String, String> headers) {
            return headers;
        }
    }

    private static Method greetMethod() throws NoSuchMethodException {
        return GreetingController.class.getMethod("greet", String.class, String.class);
    }

    @Test
    public void resolverFindsAnnotatedMethods() throws Exception {
        final HandlerMethodResolver resolver = new HandlerMethodResolver();
        resolver.init(GreetingController.class);

        assertTrue(resolver.hasHandlerMethods());
        assertEquals(1, resolver.getHandlerMethods().size());
        assertTrue(resolver.getHandlerMethods().contains(greetMethod()));
        assertEquals(1, resolver.getInitBinderMethods().size());
        assertEquals(1, resolver.getModelAttributeMethods().size());
    }

    @Test
    public void invokerResolvesArgumentsAndModelAttributes() throws Exception {
        final HandlerMethodResolver resolver = new HandlerMethodResolver();
        resolver.init(GreetingController.class);
        final GreetingController controller = new GreetingController();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("name", "World");
        final ExtendedModelMap model = new ExtendedModelMap();

        final Object result =
                new HandlerMethodInvoker(resolver)
                        .invokeHandlerMethod(
                                greetMethod(), controller, new ServletWebRequest(request), model);

        assertEquals("Hello World", result);
        assertEquals("Hello", model.get("salutation"));
        assertTrue(controller.binderInitialised);
    }

    /** Spring 7's HttpHeaders is no Map, so it needs a case of its own. */
    @Test
    public void invokerPassesAllHeadersInEachForm() throws Exception {
        final HttpHeaders headers = (HttpHeaders) invokeWithHeaders("headers", HttpHeaders.class);
        assertEquals(List.of("one", "two"), headers.get("X-Many"));
        assertEquals("single", headers.getFirst("x-one"));

        final MultiValueMap<?, ?> multiValueMap =
                (MultiValueMap<?, ?>) invokeWithHeaders("multiValueMap", MultiValueMap.class);
        assertEquals(List.of("one", "two"), multiValueMap.get("X-Many"));

        final Map<?, ?> map = (Map<?, ?>) invokeWithHeaders("map", Map.class);
        assertEquals("one", map.get("X-Many"));
    }

    private static Object invokeWithHeaders(String method, Class<?> parameterType)
            throws Exception {
        final HandlerMethodResolver resolver = new HandlerMethodResolver();
        resolver.init(HeadersController.class);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Many", "one");
        request.addHeader("X-Many", "two");
        request.addHeader("X-One", "single");
        return new HandlerMethodInvoker(resolver)
                .invokeHandlerMethod(
                        HeadersController.class.getMethod(method, parameterType),
                        new HeadersController(),
                        new ServletWebRequest(request),
                        new ExtendedModelMap());
    }

    @Test
    public void missingParameterIsReportedWithTheHandlerMethod() throws Exception {
        final HandlerMethodResolver resolver = new HandlerMethodResolver();
        resolver.init(GreetingController.class);

        try {
            new HandlerMethodInvoker(resolver)
                    .invokeHandlerMethod(
                            greetMethod(),
                            new GreetingController(),
                            new ServletWebRequest(new MockHttpServletRequest()),
                            new ExtendedModelMap());
            fail("expected HandlerMethodInvocationException");
        } catch (HandlerMethodInvocationException e) {
            assertTrue(e.getMessage().contains("greet"), e.getMessage());
            assertTrue(e.getCause() instanceof IllegalStateException);
        }
    }
}
