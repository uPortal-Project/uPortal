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
package org.apereo.portal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.google.common.base.Throwables;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.portlet.CacheControl;
import org.apache.pluto.container.PortletContainer;
import org.apereo.portal.jmx.JavaManagementServerBean;
import org.apereo.portal.layout.dlm.Noderef;
import org.apereo.portal.portlet.container.PortletMimeResponseContextImpl;
import org.apereo.portal.portlet.container.properties.IRequestPropertiesManager;
import org.apereo.portal.portlet.container.services.IPortletCookieService;
import org.apereo.portal.portlet.dao.jpa.JpaPortletDefinitionDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.rendering.IPortletRenderer;
import org.apereo.portal.portlet.rendering.PortletOutputHandler;
import org.apereo.portal.url.IPortalUrlProvider;
import org.apereo.portal.url.processing.RequestParameterProcessorInterceptor;
import org.junit.jupiter.api.Test;
import org.mockito.exceptions.base.MockitoException;

/**
 * The argument checks that used Commons Lang 2 throw an {@link IllegalArgumentException} for null,
 * and callers catch it. Commons Lang 3's {@code Validate} throws a {@link NullPointerException}
 * there. The methods are in argument-checks.txt. Checks that already used Commons Lang 3 aren't.
 */
public class ArgumentChecksTest {

    @Test
    public void nullIsAnIllegalArgument() throws Exception {
        final List<String> problems = new ArrayList<>();
        final List<String> rows = rows();
        assertFalse(rows.isEmpty());
        for (final String row : rows) {
            final String[] columns = row.split(" ");
            final Executable executable = find(Class.forName(columns[0]), columns[1]);
            if (executable == null) {
                problems.add("Not found: " + row);
                continue;
            }
            for (final String position : columns[2].split(",")) {
                check(row, executable, Integer.parseInt(position), null, problems);
            }
            if (columns.length > 3) {
                for (final String position : columns[3].split(",")) {
                    check(row, executable, Integer.parseInt(position), "", problems);
                }
            }
        }
        assertEquals("", String.join("\n", problems));
    }

    @Test
    public void aPortletIsStoredWithItsTypeAndNamesOnly() {
        final JpaPortletDefinitionDao dao = new JpaPortletDefinitionDao();
        for (final String missing : List.of("type", "fname", "name", "title")) {
            final IPortletDefinition portlet = mock(IPortletDefinition.class);
            when(portlet.getType())
                    .thenReturn(missing.equals("type") ? null : mock(IPortletType.class));
            when(portlet.getFName()).thenReturn(missing.equals("fname") ? "" : "news");
            when(portlet.getName()).thenReturn(missing.equals("name") ? "" : "News");
            when(portlet.getTitle()).thenReturn(missing.equals("title") ? "" : "News");

            for (final Runnable call :
                    List.<Runnable>of(
                            () -> dao.savePortletDefinition(portlet),
                            () -> dao.mergePortletDefinition(portlet))) {
                final String message =
                        assertThrows(IllegalArgumentException.class, call::run, missing)
                                .getMessage();
                assertTrue(message.contains(missing), message);
            }
        }
    }

    @Test
    public void aPortletResponseNeedsItsOutputHandlerAndCacheControl() {
        final HttpServletRequest request = mock(HttpServletRequest.class);
        assertResponseIsRefused(request);

        when(request.getAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_OUTPUT_HANDLER))
                .thenReturn(mock(PortletOutputHandler.class));
        assertResponseIsRefused(request);

        when(request.getAttribute(IPortletRenderer.ATTRIBUTE__PORTLET_CACHE_CONTROL))
                .thenReturn(mock(CacheControl.class));
        assertNotNull(newResponse(request));
    }

    private static void assertResponseIsRefused(HttpServletRequest request) {
        final MockitoException e = assertThrows(MockitoException.class, () -> newResponse(request));
        assertEquals(IllegalArgumentException.class, Throwables.getRootCause(e).getClass());
    }

    private static PortletMimeResponseContextImpl newResponse(HttpServletRequest request) {
        return mock(
                PortletMimeResponseContextImpl.class,
                withSettings()
                        .useConstructor(
                                mock(PortletContainer.class),
                                mock(IPortletWindow.class),
                                request,
                                mock(HttpServletResponse.class),
                                mock(IRequestPropertiesManager.class),
                                mock(IPortalUrlProvider.class),
                                mock(IPortletCookieService.class)));
    }

    @Test
    public void valuesOutOfRangeAreIllegalArguments() {
        final RequestParameterProcessorInterceptor processors =
                new RequestParameterProcessorInterceptor();
        for (final Runnable call :
                List.<Runnable>of(
                        () -> new JavaManagementServerBean().setPortOne(0),
                        () -> new Noderef(1, 0, "n1"),
                        () -> new Noderef(0, 1, "n1"),
                        () ->
                                mock(PortletDefinitionImpl.class, CALLS_REAL_METHODS)
                                        .setUsersRated(-1L),
                        () ->
                                processors.setDynamicRequestParameterProcessors(
                                        Collections.singletonList(null)))) {
            assertThrows(IllegalArgumentException.class, call::run);
        }
    }

    private static void check(
            String row, Executable executable, int position, String value, List<String> problems)
            throws Exception {
        final Throwable thrown = call(executable, position, value);
        if (thrown == null || thrown.getClass() != IllegalArgumentException.class) {
            problems.add(row + " with " + value + " at " + position + ": " + thrown);
        }
    }

    private static List<String> rows() throws IOException {
        try (InputStream in = ArgumentChecksTest.class.getResourceAsStream("argument-checks.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.startsWith("#"))
                    .collect(Collectors.toList());
        }
    }

    private static Executable find(Class<?> type, String signature) {
        return Stream.<Executable>concat(
                        Stream.of(type.getDeclaredConstructors()),
                        Stream.of(type.getDeclaredMethods()).filter(m -> !m.isBridge()))
                .filter(e -> signature(e).equals(signature))
                .findFirst()
                .orElse(null);
    }

    private static String signature(Executable e) {
        return (e instanceof Constructor ? "new" : e.getName())
                + Stream.of(e.getParameterTypes())
                        .map(Class::getSimpleName)
                        .collect(Collectors.joining(",", "(", ")"));
    }

    private static Throwable call(Executable executable, int position, String value)
            throws Exception {
        final Class<?>[] types = executable.getParameterTypes();
        final Object[] arguments = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            arguments[i] = i == position ? value : value(types[i]);
        }
        executable.setAccessible(true);
        try {
            final Class<?> type = executable.getDeclaringClass();
            if (executable instanceof Constructor<?> && Modifier.isAbstract(type.getModifiers())) {
                final Object unused = mock(type, withSettings().useConstructor(arguments));
            } else if (executable instanceof Constructor<?> constructor) {
                constructor.newInstance(arguments);
            } else {
                final Object target =
                        Modifier.isStatic(executable.getModifiers())
                                ? null
                                : mock(type, CALLS_REAL_METHODS);
                ((Method) executable).invoke(target, arguments);
            }
            return null;
        } catch (InvocationTargetException e) {
            return e.getCause();
        } catch (MockitoException e) {
            return Throwables.getRootCause(e);
        }
    }

    private static Object value(Class<?> type) {
        if (type == String.class) {
            return "x";
        }
        if (type == Integer.class) {
            return 1;
        }
        if (type == Class.class) {
            return Object.class;
        }
        if (type.isPrimitive()) {
            return Array.get(Array.newInstance(type, 1), 0);
        }
        if (type.isArray()) {
            return Array.newInstance(type.getComponentType(), 0);
        }
        return type.isEnum() ? type.getEnumConstants()[0] : mock(type);
    }
}
