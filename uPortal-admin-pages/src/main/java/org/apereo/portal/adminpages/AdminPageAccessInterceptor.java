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
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.rendering.webcomponent.WebComponentModuleResolver;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.url.LoginRefUrlEncoder;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Lets a request reach an admin page's controller only when the user may see the portlet definition
 * that the URL names ({@link AdminPageAccess}). A guest is sent to sign in and comes back
 * afterwards. Any other user gets 403.
 *
 * <p>The page comes from the controller's {@link AdminPage} annotation, and the definition has to
 * lead to that page. A controller without the annotation is refused for everybody.
 */
@Component
public class AdminPageAccessInterceptor implements HandlerInterceptor {

    private final AdminPageAccess access;
    private final IPersonManager personManager;
    private final LoginRefUrlEncoder loginRefUrlEncoder;
    private final WebComponentModuleResolver moduleResolver;

    public AdminPageAccessInterceptor(
            AdminPageAccess access,
            IPersonManager personManager,
            @Qualifier("loginRefUrlEncoder") LoginRefUrlEncoder loginRefUrlEncoder,
            WebComponentModuleResolver moduleResolver) {
        this.access = access;
        this.personManager = personManager;
        this.loginRefUrlEncoder = loginRefUrlEncoder;
        this.moduleResolver = moduleResolver;
    }

    @Override
    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "The target is the configured login URL, with this request as refUrl")
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        final IPerson person = personManager.getPerson(request);
        final IPortletDefinition definition =
                person != null ? findDefinition(request, handler, person) : null;
        if (person == null || definition == null) {
            if (person == null || person.isGuest()) {
                response.sendRedirect(loginRefUrlEncoder.encodeLoginAndRefUrl(request));
            } else {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
            }
            return false;
        }
        final Locale locale = RequestContextUtils.getLocale(request);
        request.setAttribute(
                AdminPageFrame.ATTRIBUTE,
                new AdminPageFrame(
                        definition,
                        person,
                        moduleResolver.resolve(request, AdminPageFrame.STYLESHEET),
                        locale));
        return true;
    }

    private @Nullable IPortletDefinition findDefinition(
            HttpServletRequest request, Object handler, IPerson person) {
        final AdminPage page =
                handler instanceof HandlerMethod
                        ? AnnotationUtils.findAnnotation(
                                ((HandlerMethod) handler).getBeanType(), AdminPage.class)
                        : null;
        final Map<?, ?> pathVariables =
                (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (page == null || pathVariables == null) {
            return null;
        }
        final Object fname = pathVariables.get(AdminPage.FNAME);
        return fname != null ? access.findDefinition(page.value(), fname.toString(), person) : null;
    }
}
