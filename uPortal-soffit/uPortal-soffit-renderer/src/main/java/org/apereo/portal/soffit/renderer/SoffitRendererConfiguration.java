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
package org.apereo.portal.soffit.renderer;

import org.apereo.portal.soffit.service.BearerService;
import org.apereo.portal.soffit.service.DefinitionService;
import org.apereo.portal.soffit.service.JwtEncryptor;
import org.apereo.portal.soffit.service.JwtSignatureAlgorithmFactory;
import org.apereo.portal.soffit.service.PortalRequestService;
import org.apereo.portal.soffit.service.PreferencesService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Provided for Java-based Spring configuration of Soffit Render technology. Add this single class
 * to your application context, rather than several individual beans.
 *
 * <p>The two components that the token services need are imported, not declared as beans. A soffit
 * that already scans for them or imports them still has one of each.
 *
 * @since 5.0
 */
@Configuration
@Import({JwtEncryptor.class, JwtSignatureAlgorithmFactory.class})
public class SoffitRendererConfiguration {

    @Bean
    public BearerService bearerService() {
        return new BearerService();
    }

    @Bean
    public PortalRequestService portalRequestService() {
        return new PortalRequestService();
    }

    @Bean
    public PreferencesService preferencesService() {
        return new PreferencesService();
    }

    @Bean
    public DefinitionService definitionService() {
        return new DefinitionService();
    }

    @Bean
    public ModelAttributeService modelAttributeService() {
        return new ModelAttributeService();
    }

    @Bean
    public SoffitRendererController soffitRendererController() {
        return new SoffitRendererController();
    }
}
