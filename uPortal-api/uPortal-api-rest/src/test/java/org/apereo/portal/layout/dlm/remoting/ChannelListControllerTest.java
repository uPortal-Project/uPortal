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
package org.apereo.portal.layout.dlm.remoting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedSet;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.layout.dlm.remoting.registry.ChannelCategoryBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.om.PortletCategory;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

public class ChannelListControllerTest {

    @Mock private IPortletDefinitionRegistry portletDefinitionRegistry;
    @Mock private IPortletCategoryRegistry portletCategoryRegistry;
    @Mock private IPersonManager personManager;
    @Mock private IPortalSpELService spELService;
    @Mock private ILocaleStore localeStore;
    @Mock private LocaleManagerFactory localeManagerFactory;
    @Mock private MessageSource messageSource;
    @Mock private IAuthorizationService authorizationService;
    @InjectMocks private ChannelListController controller;

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        final IPerson person = mock(IPerson.class);
        when(person.getEntityIdentifier())
                .thenReturn(new EntityIdentifier("student", IPerson.class));
        when(personManager.getPerson(any())).thenReturn(person);
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenReturn(List.of(Locale.US));
        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);
        when(localeManagerFactory.createLocaleManager(any(), any())).thenReturn(localeManager);
        when(messageSource.getMessage(anyString(), any(), any(Locale.class)))
                .thenAnswer(i -> i.getArgument(0));
        when(portletCategoryRegistry.getTopLevelPortletCategory())
                .thenReturn(new PortletCategory("root"));
        when(authorizationService.canPrincipalBrowse(any(), any(IPortletDefinition.class)))
                .thenReturn(true);
        // As PortalSpELServiceImpl does
        when(spELService.parseString(isNull(), any()))
                .thenThrow(new IllegalArgumentException("'expressionString' must not be null"));
        when(spELService.parseString(anyString(), any()))
                .thenAnswer(
                        i ->
                                i.<String>getArgument(0)
                                        .replace("${request.contextPath}", "/uPortal"));
    }

    @Test
    public void evaluatesTheIconUrl() {
        assertEquals("/uPortal/icon.png", iconUrl("${request.contextPath}/icon.png"));
    }

    /** An import can store a parameter without a value, and the whole list failed for it */
    @Test
    public void listsAPortletWhoseIconUrlHasNoValue() {
        assertNull(iconUrl(null));
    }

    /** A category that is asked for by id or by name, but does not exist, answers 404. */
    @Test
    public void answersNotFoundForAnUnknownCategory() {
        final MockHttpServletRequest request = new MockHttpServletRequest();

        final MockHttpServletResponse byId = new MockHttpServletResponse();
        final ModelAndView byIdResult =
                controller.getPortletRegistry(
                        new ServletWebRequest(request), request, "e2e-no-such", null, null, byId);
        assertNull(byIdResult);
        assertEquals(404, byId.getStatus());

        final MockHttpServletResponse byName = new MockHttpServletResponse();
        final ModelAndView byNameResult =
                controller.getPortletRegistry(
                        new ServletWebRequest(request), request, null, "e2e-no-such", null, byName);
        assertNull(byNameResult);
        assertEquals(404, byName.getStatus());
    }

    /** The icon of the only portlet in the list */
    private String iconUrl(String parameterValue) {
        final IPortletDefinition portlet = portlet(parameterValue);
        when(portletDefinitionRegistry.getAllPortletDefinitions())
                .thenReturn(Collections.singletonList(portlet));
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final Map<?, ?> registry;
        try (MockedStatic<AuthorizationServiceFacade> facade =
                mockStatic(AuthorizationServiceFacade.class)) {
            facade.when(AuthorizationServiceFacade::instance)
                    .thenReturn(mock(AuthorizationServiceFacade.class));
            registry =
                    (Map<?, ?>)
                            controller
                                    .listChannels(new ServletWebRequest(request), request, null)
                                    .getModel()
                                    .get("registry");
        }
        return ((SortedSet<?>) registry.get("categories"))
                .stream()
                        .map(ChannelCategoryBean.class::cast)
                        .flatMap(category -> category.getChannels().stream())
                        .findFirst()
                        .orElseThrow()
                        .getIconUrl();
    }

    private static IPortletDefinition portlet(String iconUrl) {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        final IPortletDefinitionId id = mock(IPortletDefinitionId.class);
        when(id.getStringId()).thenReturn("7");
        when(portlet.getPortletDefinitionId()).thenReturn(id);
        when(portlet.getLifecycleState()).thenReturn(PortletLifecycleState.PUBLISHED);
        when(portlet.getType()).thenReturn(mock(IPortletType.class));
        final IPortletDefinitionParameter parameter = mock(IPortletDefinitionParameter.class);
        when(parameter.getName()).thenReturn("iconUrl");
        when(parameter.getValue()).thenReturn(iconUrl);
        when(portlet.getParameter("iconUrl")).thenReturn(parameter);
        return portlet;
    }
}
