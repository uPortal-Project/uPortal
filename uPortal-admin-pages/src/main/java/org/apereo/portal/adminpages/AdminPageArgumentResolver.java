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

import javax.portlet.PortletPreferences;
import org.apereo.portal.portlet.container.services.PortletPreferencesFactory;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Gives a controller's method what belongs to the portlet definition that the request is for: the
 * {@link AdminPageFrame}, or the definition's {@link PortletPreferences}. The preferences are read
 * only. They include the defaults of {@code portlet.xml}, and none that a user has saved.
 */
@Component
public class AdminPageArgumentResolver implements HandlerMethodArgumentResolver {

    private final PortletPreferencesFactory portletPreferencesFactory;

    public AdminPageArgumentResolver(PortletPreferencesFactory portletPreferencesFactory) {
        this.portletPreferencesFactory = portletPreferencesFactory;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == AdminPageFrame.class
                || parameter.getParameterType() == PortletPreferences.class;
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            @Nullable ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            @Nullable WebDataBinderFactory binderFactory) {
        final AdminPageFrame frame =
                (AdminPageFrame)
                        webRequest.getAttribute(
                                AdminPageFrame.ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (frame == null) {
            throw new IllegalStateException("AdminPageAccessInterceptor has not run");
        }
        return parameter.getParameterType() == AdminPageFrame.class
                ? frame
                : portletPreferencesFactory.createDefinitionPreferences(
                        frame.getDefinition().getPortletDefinitionId(), true);
    }
}
