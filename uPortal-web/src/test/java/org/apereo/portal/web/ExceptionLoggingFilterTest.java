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
package org.apereo.portal.web;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** A failure that nothing handles is in the portal's log once, and the container still gets it. */
public class ExceptionLoggingFilterTest {

    private final ExceptionLoggingFilter filter = new ExceptionLoggingFilter();
    private final MockHttpServletRequest request =
            new MockHttpServletRequest("GET", "/uPortal/f/home/normal/render.uP");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Logger logger = (Logger) LoggerFactory.getLogger(ExceptionLoggingFilter.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @BeforeEach
    public void watchTheLog() {
        log.start();
        logger.addAppender(log);
        request.setRemoteUser("student");
        request.setRemoteAddr("192.0.2.7");
    }

    @AfterEach
    public void stopWatching() {
        logger.detachAppender(log);
    }

    @Test
    public void aRequestThatSucceedsIsNotLogged() throws Exception {
        final MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertNotNull(chain.getRequest());
        assertTrue(log.list.isEmpty());
    }

    @Test
    public void theContainerGetsTheSameFailureAndTheLogSaysWhere() {
        for (Throwable failure :
                Arrays.asList(
                        new IllegalStateException("broken"),
                        new StackOverflowError("broken"),
                        new ServletException("broken"),
                        new IOException("broken"))) {
            log.list.clear();
            assertSame(
                    failure,
                    assertThrows(
                            Throwable.class,
                            () -> filter.doFilter(request, response, failing(failure))));

            assertEquals(1, log.list.size());
            final ILoggingEvent event = log.list.get(0);
            assertEquals(Level.ERROR, event.getLevel());
            assertSame(failure, ((ThrowableProxy) event.getThrowableProxy()).getThrowable());
            final String message = event.getFormattedMessage();
            for (String part :
                    Arrays.asList(
                            "'broken'",
                            "URL=/uPortal/f/home/normal/render.uP",
                            "user=student",
                            "IP=192.0.2.7")) {
                assertTrue(message.contains(part), message);
            }
        }
    }

    @Test
    public void aCheckedExceptionThatWasThrownPastTheCompilerIsWrapped() {
        final Exception failure = new Exception("broken");
        final ServletException thrown =
                assertThrows(
                        ServletException.class,
                        () -> filter.doFilter(request, response, failing(failure)));
        assertSame(failure, thrown.getCause());
        assertEquals(1, log.list.size());
    }

    private static FilterChain failing(Throwable failure) {
        return (request, response) -> ExceptionLoggingFilterTest.<RuntimeException>sneak(failure);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void sneak(Throwable failure) throws T {
        throw (T) failure;
    }
}
