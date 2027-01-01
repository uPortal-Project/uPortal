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
package org.apereo.portal.rest;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apereo.portal.utils.web.RemoteCookieCheckFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class RemoteCookieCheckController {
    public static final String COOKIE_CHECK_REQUEST_MAPPING = "/cookiecheck";

    /** The only address that {@link RemoteCookieCheckFilter} is mapped to */
    private static final String LOGIN_PATH = "/Login";

    @SuppressFBWarnings(
            value = "HRS_REQUEST_PARAMETER_TO_HTTP_HEADER",
            justification = "A line break ends the request line, so the raw query string has none")
    @RequestMapping(value = COOKIE_CHECK_REQUEST_MAPPING, method = RequestMethod.GET)
    public ModelAndView verifyCookiesEnabled(
            HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (RemoteCookieCheckFilter.hasSessionCookie(request)) {
            // Always /Login, never an address from the request
            final String queryString = request.getQueryString();
            response.sendRedirect(
                    request.getContextPath()
                            + LOGIN_PATH
                            + (queryString == null ? "" : "?" + queryString));
            return null;
        } else {
            return new ModelAndView("/jsp/PortletError/cookies");
        }
    }
}
