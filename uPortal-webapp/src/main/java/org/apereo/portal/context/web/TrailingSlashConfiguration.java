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
package org.apereo.portal.context.web;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.UrlHandlerFilter;

/**
 * Keeps API addresses that end in a slash working, such as {@code /api/groups/}. Spring 6 no longer
 * matches them to a mapping without the slash.
 */
@Configuration
public class TrailingSlashConfiguration {

    /**
     * Hides the slash at the end from the rest of the request. The collection of portlet lists is
     * left out, because {@code PortletListRESTController} maps it with the slash.
     *
     * <p>The filter compares a pattern with the whole path, which starts with the context path. The
     * patterns with the asterisk are for {@code /uPortal}, and the others for a portal at the root.
     */
    @Bean
    public UrlHandlerFilter apiTrailingSlashFilter() {
        return UrlHandlerFilter.trailingSlashHandler(
                        "/*/api/{resource:(?!portlet-list$).+}/**",
                        "/*/api/portlet-list/{id}/**",
                        "/api/{resource:(?!portlet-list$).+}/**",
                        "/api/portlet-list/{id}/**")
                .wrapRequest()
                .build();
    }
}
