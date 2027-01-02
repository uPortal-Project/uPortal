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
package org.apereo.portal.pluto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import javax.portlet.PortletRequest;
import javax.portlet.RenderResponse;
import org.apache.pluto.container.impl.HttpServletPortletResponseWrapper;
import org.apache.pluto.container.util.DummyServletOutputStream;
import org.apache.pluto.container.util.PrintWriterServletOutputStream;
import org.junit.jupiter.api.Test;

/**
 * Pluto's output streams implement the methods that Servlet 3.1 added. Pluto was compiled against
 * Servlet 2.4, so a call to either of them used to end in an AbstractMethodError.
 */
public class ServletOutputStreamsTest {

    @Test
    public void dummyStream() throws Exception {
        final ServletOutputStream stream = DummyServletOutputStream.getInstance();
        assertBlockingOnly(stream);
        stream.write("discarded".getBytes("UTF-8"));
    }

    @Test
    public void printWriterStream() throws Exception {
        final StringWriter written = new StringWriter();
        final ServletOutputStream stream =
                new PrintWriterServletOutputStream(new PrintWriter(written), "UTF-8");
        assertBlockingOnly(stream);
        stream.print("text");
        stream.println();
        stream.flush();
        assertEquals("text" + System.lineSeparator(), written.toString());
    }

    @Test
    public void streamOfAnIncludedServlet() throws Exception {
        final ByteArrayOutputStream written = new ByteArrayOutputStream();
        final PortletRequest request = mock(PortletRequest.class);
        when(request.getAttribute(PortletRequest.LIFECYCLE_PHASE))
                .thenReturn(PortletRequest.RENDER_PHASE);
        final RenderResponse response = mock(RenderResponse.class);
        when(response.getPortletOutputStream()).thenReturn(written);
        final ServletOutputStream stream =
                new HttpServletPortletResponseWrapper(
                                mock(HttpServletResponse.class), request, response, true)
                        .getOutputStream();
        assertBlockingOnly(stream);
        stream.print("text");
        assertEquals("text", written.toString("UTF-8"));
    }

    private static void assertBlockingOnly(ServletOutputStream stream) {
        assertTrue(stream.isReady());
        assertThrows(
                IllegalStateException.class,
                () -> stream.setWriteListener(mock(WriteListener.class)));
    }
}
