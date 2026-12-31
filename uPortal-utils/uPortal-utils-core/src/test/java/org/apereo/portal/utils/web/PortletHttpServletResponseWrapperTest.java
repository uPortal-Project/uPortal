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
package org.apereo.portal.utils.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.http.HttpServletResponse;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

public class PortletHttpServletResponseWrapperTest {

    /** A portlet can't redirect the page that it is on. The log says what it tried. */
    @Test
    public void aRedirectWithAStatusIsRefusedInTheLog() {
        final HttpServletResponse response = mock(HttpServletResponse.class);
        final IPortletWindow window = mock(IPortletWindow.class);
        when(window.toString()).thenReturn("window-1");
        final Logger logger =
                (Logger) LoggerFactory.getLogger(PortletHttpServletResponseWrapper.class);
        final ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        logger.addAppender(log);
        try {
            new PortletHttpServletResponseWrapper(response, window)
                    .sendRedirect("/elsewhere", 307, true);
        } finally {
            logger.detachAppender(log);
        }

        verifyNoInteractions(response);
        assertEquals(1, log.list.size());
        assertEquals(Level.WARN, log.list.get(0).getLevel());
        assertEquals(
                "Ignoring call to HttpServletResponse.sendRedirect(/elsewhere, 307, true)"
                        + " from window-1",
                log.list.get(0).getFormattedMessage());
    }
}
