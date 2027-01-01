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
package org.apereo.portal.tenants;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.xml.namespace.QName;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.io.xml.IPortalDataHandlerService;
import org.apereo.portal.io.xml.IPortalDataType;
import org.apereo.portal.io.xml.PortalDataKey;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.apereo.portal.tenants.TenantOperationResponse.Result;
import org.apereo.portal.url.IPortalRequestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.expression.common.LiteralExpression;

public class TemplateDataTenantOperationsListenerReadTest {

    private static final byte[] TEMPLATE = "<user version='4.0'/>".getBytes(StandardCharsets.UTF_8);

    @Mock private IPortalDataHandlerService dataHandlerService;
    @Mock private IPortalSpELService portalSpELService;
    @Mock private IPortalRequestUtils portalRequestUtils;
    @Mock private IPersonManager personManager;
    @Mock private ILocaleStore localeStore;
    @Mock private LocaleManagerFactory localeManagerFactory;
    @Mock private MessageSource messageSource;
    @Mock private ITenant tenant;

    @InjectMocks
    private final TemplateDataTenantOperationsListener listener =
            new TemplateDataTenantOperationsListener();

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenReturn(List.of(Locale.ENGLISH));
        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);
        when(localeManagerFactory.createLocaleManager(any(), any())).thenReturn(localeManager);
        when(portalSpELService.parseExpression(any(), any()))
                .thenAnswer(call -> new LiteralExpression(call.getArgument(0)));
        final IPortalDataType dataType = mock(IPortalDataType.class);
        when(dataType.getDataKeyImportOrder())
                .thenReturn(List.of(new PortalDataKey(new QName("user"), null, "4.0")));
        listener.setDataTypeImportOrder(List.of(dataType));
    }

    /** One import starts while the other one is in the middle of a template. */
    @Test
    public void importsTwoTenantsAtTheSameTime() {
        final List<Result> results = new ArrayList<>();
        final Resource template =
                new Template() {
                    @Override
                    public InputStream getInputStream() {
                        return new SequenceInputStream(
                                new InputStream() {
                                    @Override
                                    public int read() {
                                        results.add(importTemplate(new Template()));
                                        return -1;
                                    }
                                },
                                new ByteArrayInputStream(TEMPLATE));
                    }
                };
        results.add(importTemplate(template));

        assertEquals(List.of(Result.SUCCESS, Result.SUCCESS), results);
    }

    private Result importTemplate(Resource template) {
        return listener.importWithResources(tenant, Set.of(template)).getResult();
    }

    private static class Template extends ByteArrayResource {
        Template() {
            super(TEMPLATE);
        }

        @Override
        public URL getURL() throws IOException {
            return new URL("file:/template.xml");
        }
    }
}
