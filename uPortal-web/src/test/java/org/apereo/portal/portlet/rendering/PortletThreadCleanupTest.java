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
package org.apereo.portal.portlet.rendering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.rendering.worker.LocaleThreadLocalPortletExecutionInterceptor;
import org.apereo.portal.portlet.rendering.worker.RequestContextThreadLocalPortletExecutionInterceptor;
import org.apereo.portal.portlet.rendering.worker.ThreadNamingPortletExecutionInterceptorAdaptor;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** What a portlet's thread knows of a user must be gone before the next user's portlet has it. */
public class PortletThreadCleanupTest {

    private PortletExecutionFixture portal;

    @BeforeEach
    public void setUp() throws Exception {
        final IPersonManager personManager = Mockito.mock(IPersonManager.class);
        final IPerson person = Mockito.mock(IPerson.class);
        Mockito.when(person.getUserName()).thenReturn("student");
        Mockito.when(personManager.getPerson(Mockito.any())).thenReturn(person);
        final ThreadNamingPortletExecutionInterceptorAdaptor naming =
                new ThreadNamingPortletExecutionInterceptorAdaptor();
        naming.setPersonManager(personManager);
        // One thread, so that the second task has the thread of the first
        portal =
                new PortletExecutionFixture(
                        new ThreadPoolExecutor(
                                1, 1, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>()),
                        new LocaleThreadLocalPortletExecutionInterceptor(),
                        new RequestContextThreadLocalPortletExecutionInterceptor(),
                        naming);
        naming.setPortletWindowRegistry(portal.windowRegistry);
    }

    @AfterEach
    public void tearDown() throws Exception {
        LocaleContextHolder.resetLocaleContext();
        RequestContextHolder.resetRequestAttributes();
        portal.close();
    }

    @Test
    public void thePortletKnowsTheUsersRequestAndLanguage() throws Exception {
        final AtomicReference<RequestAttributes> attributes = new AtomicReference<>();
        final AtomicReference<Locale> locale = new AtomicReference<>();
        final AtomicReference<String> threadName = new AtomicReference<>();
        final IPortletWindowId news =
                portal.portlet(
                        "news",
                        (request, response) -> {
                            attributes.set(RequestContextHolder.getRequestAttributes());
                            locale.set(LocaleContextHolder.getLocale());
                            threadName.set(Thread.currentThread().getName());
                            return "the news";
                        });

        final RequestAttributes request = render(news);

        assertEquals(request, attributes.get());
        assertEquals(Locale.FRENCH, locale.get());
        assertEquals(
                "-student-RENDER-[news]",
                threadName.get().substring(threadName.get().indexOf("-student")));
        assertClean();
    }

    @Test
    public void aFailedPortletLeavesNothingBehind() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new IllegalArgumentException("broken");
                        });

        render(broken);

        assertClean();
    }

    @Test
    public void aPortletWithAnErrorLeavesNothingBehind() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new NoClassDefFoundError("broken");
                        });

        render(broken);

        assertClean();
    }

    private RequestAttributes render(IPortletWindowId windowId) throws Exception {
        LocaleContextHolder.setLocale(Locale.FRENCH);
        final PortletExecutionFixture.Page page = portal.new Page();
        final RequestAttributes attributes = new ServletRequestAttributes(page.request);
        RequestContextHolder.setRequestAttributes(attributes);
        page.content(windowId);
        return attributes;
    }

    private void assertClean() throws Exception {
        assertNull(portal.pool.submit(RequestContextHolder::getRequestAttributes).get());
        assertNull(portal.pool.submit(LocaleContextHolder::getLocaleContext).get());
        final String name = portal.pool.submit(() -> Thread.currentThread().getName()).get();
        assertEquals(-1, name.indexOf("student"), name);
    }
}
