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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apereo.portal.portlet.rendering.adminpage.AdminPageChannelRenderer;
import org.jspecify.annotations.Nullable;
import org.springframework.web.util.UriUtils;
import org.thymeleaf.spring6.view.ThymeleafView;

/**
 * Renders an admin page's template and shows it inside the portal page. The template's output is
 * kept, and the request goes on to the rendering servlet as if the user had maximized the page's
 * channel. The portal then renders its usual header, navigation and footer, and {@link
 * AdminPageChannelRenderer} puts the output into the channel.
 */
public class AdminPageView extends ThymeleafView {

    @Override
    @SuppressFBWarnings(
            value = "REQUESTDISPATCHER_FILE_DISCLOSURE",
            justification = "The path holds the encoded fname of a published portlet definition")
    public void render(
            @Nullable Map<String, ?> model,
            HttpServletRequest request,
            HttpServletResponse response)
            throws Exception {
        final AdminPageFrame frame =
                (AdminPageFrame) request.getAttribute(AdminPageFrame.ATTRIBUTE);
        final StringWriter content = new StringWriter();
        final PrintWriter writer = new PrintWriter(content);
        super.render(
                model,
                request,
                new HttpServletResponseWrapper(response) {
                    @Override
                    public PrintWriter getWriter() {
                        return writer;
                    }

                    @Override
                    public void flushBuffer() {
                        // The portal page isn't written yet
                    }
                });
        final String fname = frame.getDefinition().getFName();
        AdminPageChannelRenderer.setContent(request, fname, content.toString());
        request.getRequestDispatcher(
                        "/p/"
                                + UriUtils.encodePathSegment(fname, StandardCharsets.UTF_8)
                                + "/max/render.uP")
                .forward(request, response);
    }
}
