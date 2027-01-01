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
package org.apereo.portal.portlet.rendering.adminpage;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.Objects;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.IdentitySwapperManager;
import org.springframework.context.MessageSource;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * The bar at the top of every page that an administrator sees while they edit a fragment as its
 * owner. The Exit button takes them back to their own account. An owner who signed in with the
 * owner's own account has nothing to exit, so the bar has no button for them.
 */
@Component
public class ExitFragmentAdministrationChannel implements AdminPageChannel {

    private final IdentitySwapperManager identitySwapperManager;
    private final IPersonManager personManager;
    private final MessageSource messageSource;

    public ExitFragmentAdministrationChannel(
            IdentitySwapperManager identitySwapperManager,
            IPersonManager personManager,
            MessageSource messageSource) {
        this.identitySwapperManager = identitySwapperManager;
        this.personManager = personManager;
        this.messageSource = messageSource;
    }

    @Override
    public String getPage() {
        return "exit-fragment-administration";
    }

    @Override
    public String render(HttpServletRequest request, IPortletDefinition definition, Locale locale) {
        final StringBuilder html = new StringBuilder();
        html.append(
                        "<div id=\"portalFragAdminExit\" role=\"region\""
                                + " aria-labelledby=\"portalFragAdminExitTitle\">"
                                + "<h2 id=\"portalFragAdminExitTitle\">")
                .append(message("fragment.administration", locale))
                .append("</h2>");
        final String text =
                message(
                        "you.are.currently.logged.in.as.for.dlm.fragment.administration",
                        locale,
                        Objects.requireNonNull(personManager.getPerson(request)).getUserName());
        if (identitySwapperManager.isImpersonating(request)) {
            html.append("<form method=\"post\" action=\"")
                    .append(
                            escape(
                                    request.getContextPath()
                                            + AdminPageRegistry.getPath(definition)))
                    .append("\">");
            final Object token = request.getAttribute(CsrfToken.class.getName());
            if (token instanceof CsrfToken) {
                html.append("<input type=\"hidden\" name=\"")
                        .append(escape(((CsrfToken) token).getParameterName()))
                        .append("\" value=\"")
                        .append(escape(((CsrfToken) token).getToken()))
                        .append("\">");
            }
            html.append("<span id=\"exitFragmentText\">")
                    .append(text)
                    .append("</span>")
                    .append(
                            "<button type=\"submit\" id=\"exitFragment\" class=\"btn btn-solid theme-secondary\""
                                    + " aria-describedby=\"exitFragmentText\">")
                    .append(message("exit", locale))
                    .append("</button></form>");
        } else {
            html.append("<span>").append(text).append("</span>");
        }
        return html.append("</div>").toString();
    }

    private String message(String code, Locale locale, Object... arguments) {
        return escape(messageSource.getMessage(code, arguments, locale));
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }
}
