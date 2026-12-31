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
package org.apereo.portal.portlet.rendering.worker;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.ServletResponseWrapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * A worker that the portal gave up on still has its request and response. Both must refuse
 * everything then, because the page is finished without the portlet.
 */
public class GuardingRequestAndResponseTest {

    private final AtomicBoolean canceled = new AtomicBoolean();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);

    @Test
    public void everyCallReachesTheRequestUntilTheWorkerIsCanceled() throws Exception {
        for (Method method : guarded(GuardingHttpServletRequest.class)) {
            assertPassedOn(method, new GuardingHttpServletRequest(request, canceled), request);
        }
    }

    @Test
    public void everyCallReachesTheResponseUntilTheWorkerIsCanceled() throws Exception {
        for (Method method : guarded(GuardingHttpServletResponse.class)) {
            assertPassedOn(method, new GuardingHttpServletResponse(response, canceled), response);
        }
    }

    private static void assertPassedOn(Method method, Object guarded, Object wrapped)
            throws Exception {
        if (method.getName().matches("[gs]et(Request|Response)")) {
            return; // of the wrapper itself
        }
        clearInvocations(wrapped);
        method.invoke(guarded, arguments(method));
        assertEquals(
                Collections.singletonList(method.getName()),
                mockingDetails(wrapped).getInvocations().stream()
                        .map(invocation -> invocation.getMethod().getName())
                        .collect(Collectors.toList()));
    }

    @Test
    public void aCanceledWorkerCantUseTheRequest() throws Exception {
        canceled.set(true);
        final List<Method> methods = guarded(GuardingHttpServletRequest.class);
        assertTrue(methods.size() >= 50, methods.size() + " methods");

        for (Method method : methods) {
            assertRefused(method, new GuardingHttpServletRequest(request, canceled));
        }
        verifyNoMoreInteractions(request);
    }

    @Test
    public void aCanceledWorkerCantUseTheResponse() throws Exception {
        canceled.set(true);
        final List<Method> methods = guarded(GuardingHttpServletResponse.class);
        assertTrue(methods.size() >= 25, methods.size() + " methods");

        for (Method method : methods) {
            assertRefused(method, new GuardingHttpServletResponse(response, canceled));
        }
        verifyNoMoreInteractions(response);
    }

    /** The wrapper of the Servlet API has them since 6.1, and would pass them on. */
    @Test
    public void theGuardHasTheMethodsOfServletSixOne() throws Exception {
        final Class<?> response = GuardingHttpServletResponse.class;
        assertDeclares(response, "sendRedirect", String.class, int.class);
        assertDeclares(response, "sendRedirect", String.class, boolean.class);
        assertDeclares(response, "sendRedirect", String.class, int.class, boolean.class);
        assertDeclares(response, "setCharacterEncoding", Charset.class);
        assertDeclares(GuardingHttpServletRequest.class, "setCharacterEncoding", Charset.class);
    }

    private static void assertDeclares(Class<?> guard, String name, Class<?>... parameters)
            throws Exception {
        assertEquals(guard, guard.getMethod(name, parameters).getDeclaringClass());
    }

    private static List<Method> guarded(Class<?> type) {
        return Stream.of(type.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isBridge() && !method.isSynthetic())
                .collect(Collectors.toList());
    }

    private static void assertRefused(Method method, Object guarded) throws Exception {
        try {
            method.invoke(guarded, arguments(method));
        } catch (InvocationTargetException e) {
            assertEquals(IllegalStateException.class, e.getCause().getClass(), method.toString());
            assertFalse(e.getCause().getMessage().isEmpty());
            return;
        }
        throw new AssertionError("A canceled worker can still call " + method);
    }

    private static Object[] arguments(Method method) {
        return Stream.of(method.getParameterTypes())
                .map(GuardingRequestAndResponseTest::argument)
                .toArray();
    }

    private static Object argument(Class<?> type) {
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == boolean.class) {
            return false;
        }
        return type == String.class ? "text" : null;
    }

    /** The wrapped objects are the way around the guard. */
    @Test
    public void aCanceledWorkerCantUnwrapThem() {
        canceled.set(true);
        final ServletRequestWrapper guardedRequest =
                new GuardingHttpServletRequest(request, canceled);
        final ServletResponseWrapper guardedResponse =
                new GuardingHttpServletResponse(response, canceled);

        assertThrows(IllegalStateException.class, guardedRequest::getRequest);
        assertThrows(IllegalStateException.class, guardedResponse::getResponse);
    }
}
