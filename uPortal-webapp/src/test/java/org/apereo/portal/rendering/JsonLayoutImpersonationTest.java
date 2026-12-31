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
package org.apereo.portal.rendering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringReader;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.stream.XMLInputFactory;
import javax.xml.transform.Templates;
import org.apereo.portal.character.stream.events.CharacterDataEvent;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.layout.IStylesheetUserPreferencesService;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.registry.IPortletWindowRegistry;
import org.apereo.portal.rendering.xslt.TransformerSource;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.xslt.IXalanAuthorizationHelper;
import org.apereo.portal.security.xslt.XalanAuthorizationHelper;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.apereo.portal.url.IPortalUrlBuilder;
import org.apereo.portal.url.IPortletUrlBuilder;
import org.apereo.portal.url.xml.XsltPortalUrlProvider;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.apereo.portal.utils.cache.CacheKey;
import org.apereo.portal.utils.cache.resource.TemplatesBuilder;
import org.apereo.portal.utils.web.resource.ResourcesElementsProvider;
import org.apereo.portal.xml.XmlUtilitiesImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.expression.Expression;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

/**
 * The layout as JSON while an administrator impersonates its user, through the beans and the caches
 * of jsonRenderingPipelineContext.xml.
 */
public class JsonLayoutImpersonationTest {
    private static final String IMPERSONATING = "impersonating";

    private static final String LAYOUT =
            "<layout><folder ID='root' type='root' hidden='false'>"
                    + "<folder ID='t' type='regular' hidden='false' name='Tab' tabGroup='g'>"
                    + "<folder ID='c' type='regular' hidden='false' name='Column'>"
                    + "<channel ID='n1' fname='private' title='' description=''>"
                    + "<parameter name='blockImpersonation' value='true'/></channel>"
                    + "<channel ID='n2' fname='open' title='' description=''/>"
                    + "</folder></folder></folder></layout>";

    private final GenericApplicationContext context = new GenericApplicationContext();
    private final StAXPipelineComponent userLayout = mock(StAXPipelineComponent.class);
    private String theme;

    @BeforeEach
    public void setUp() throws Exception {
        when(userLayout.getCacheKey(any(), any())).thenReturn(CacheKey.build("layout"));
        when(userLayout.getEventReader(any(), any()))
                .thenAnswer(
                        call ->
                                new PipelineEventReaderImpl<>(
                                        XMLInputFactory.newInstance()
                                                .createXMLEventReader(new StringReader(LAYOUT))));

        final IdentitySwapperManager identitySwapper = mock(IdentitySwapperManager.class);
        when(identitySwapper.isImpersonating(any()))
                .thenAnswer(
                        call ->
                                call.<MockHttpServletRequest>getArgument(0)
                                                .getAttribute(IMPERSONATING)
                                        != null);

        final IStylesheetUserPreferencesService preferences =
                mock(IStylesheetUserPreferencesService.class);
        when(preferences.getStylesheetDescriptor(any(), any()))
                .thenReturn(mock(IStylesheetDescriptor.class));
        when(preferences.populateOutputProperties(any(), any(), any()))
                .thenAnswer(call -> call.getArgument(2));

        final LocaleManager locales = mock(LocaleManager.class);
        when(locales.getLocales()).thenReturn(List.of(Locale.US));
        final IUserInstance userInstance = mock(IUserInstance.class);
        when(userInstance.getLocaleManager()).thenReturn(locales);
        final IUserInstanceManager userInstances = mock(IUserInstanceManager.class);
        when(userInstances.getUserInstance(any())).thenReturn(userInstance);

        final Expression currentRequest = mock(Expression.class);
        final IPortalSpELService spel = mock(IPortalSpELService.class);
        when(spel.parseExpression("request.nativeRequest")).thenReturn(currentRequest);
        when(spel.getValue(eq(currentRequest), any(WebRequest.class)))
                .thenAnswer(call -> call.<ServletWebRequest>getArgument(1).getRequest());

        new XalanAuthorizationHelper()
                .setAuthorizationHelper(mock(IXalanAuthorizationHelper.class));

        final TransformerSource structureSource = mock(TransformerSource.class);
        final Templates structure = templates("/layout/structure/columns/columns-js.xsl");
        when(structureSource.getTransformer(any(), any()))
                .thenAnswer(call -> structure.newTransformer());
        final TransformerSource themeSource = mock(TransformerSource.class);
        when(themeSource.getTransformer(any(), any()))
                .thenAnswer(call -> templates(theme).newTransformer());

        final Map<String, Object> others =
                Map.ofEntries(
                        Map.entry("postUserLayoutStoreLogger", userLayout),
                        Map.entry("structureAttributeSource", mock(AttributeSource.class)),
                        Map.entry("attributeSource", mock(AttributeSource.class)),
                        Map.entry("themeAttributeSource", mock(AttributeSource.class)),
                        Map.entry("structureTransformSource", structureSource),
                        Map.entry("themeTransformSource", themeSource),
                        Map.entry("cacheManager", new ConcurrentMapCacheManager()),
                        Map.entry("xslPortalUrlProvider", urlProvider()),
                        Map.entry("identitySwapperManager", identitySwapper),
                        Map.entry("preferences", preferences),
                        Map.entry("userInstances", userInstances),
                        Map.entry("spel", spel),
                        Map.entry("resources", mock(ResourcesElementsProvider.class)),
                        Map.entry("definitions", mock(IPortletDefinitionDao.class)),
                        Map.entry("windows", mock(IPortletWindowRegistry.class)),
                        Map.entry("xmlUtilities", new XmlUtilitiesImpl()));

        new XmlBeanDefinitionReader(context)
                .loadBeanDefinitions(
                        new ClassPathResource(
                                "/properties/contexts/jsonRenderingPipelineContext.xml"));
        final ConfigurableListableBeanFactory beans = context.getBeanFactory();
        for (final String name : beans.getBeanDefinitionNames()) {
            beans.getBeanDefinition(name).setLazyInit(true);
        }
        others.forEach(beans::registerSingleton);
        AnnotationConfigUtils.registerAnnotationConfigProcessors(context);
        final PropertySourcesPlaceholderConfigurer placeholders =
                new PropertySourcesPlaceholderConfigurer();
        placeholders.setIgnoreUnresolvablePlaceholders(true);
        context.addBeanFactoryPostProcessor(placeholders);
        placeholders.setEnvironment(context.getEnvironment());
        context.refresh();
    }

    @AfterEach
    public void tearDown() {
        context.close();
        new XalanAuthorizationHelper().setAuthorizationHelper(null);
    }

    @Test
    public void v1LeavesOutABlockedPortletOnlyWhileImpersonating() throws Exception {
        theme = "/layout/theme/json/json.xsl";
        // Each answer twice, the second time from the caches
        for (int i = 0; i < 2; i++) {
            assertEquals(List.of("private", "open"), read(false).findValuesAsText("fname"));
            assertEquals(List.of("open"), read(true).findValuesAsText("fname"));
        }
        verify(userLayout, times(2)).getEventReader(any(), any());
    }

    @Test
    public void v43SaysThatItIsImpersonationAndKeepsTheRest() throws Exception {
        theme = "/layout/theme/json/json-v4-3.xsl";
        for (int i = 0; i < 2; i++) {
            final JsonNode own = read(false);
            final JsonNode impersonated = read(true);
            assertEquals(List.of("private", "open"), own.findValuesAsText("fname"));
            assertEquals(List.of("false"), own.findValuesAsText("userImpersonation"));
            assertEquals(List.of("true"), impersonated.findValuesAsText("userImpersonation"));
            assertEquals(
                    own.toString().replace("n\":\"false\"", "n\":\"true\""),
                    impersonated.toString().replace("n\":\"false\"", "n\":\"true\""));
        }
        verify(userLayout, times(2)).getEventReader(any(), any());
    }

    private JsonNode read(boolean impersonating) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        if (impersonating) {
            request.setAttribute(IMPERSONATING, true);
        }
        final StringBuilder json = new StringBuilder();
        context.getBean("jsonThemeCachingComponent", CharacterPipelineComponent.class)
                .getEventReader(request, new MockHttpServletResponse())
                .forEach(
                        event -> {
                            if (event instanceof CharacterDataEvent) {
                                json.append(((CharacterDataEvent) event).getData());
                            }
                        });
        return new ObjectMapper().readTree(json.toString());
    }

    private static Templates templates(String file) throws Exception {
        final TemplatesBuilder builder = new TemplatesBuilder();
        builder.setResourceLoader(new DefaultResourceLoader());
        return builder.loadResource(new ClassPathResource(file)).getLoadedResource();
    }

    private static XsltPortalUrlProvider urlProvider() {
        final IPortalUrlBuilder url = mock(IPortalUrlBuilder.class);
        when(url.getUrlString()).thenReturn("/uPortal/p");
        final XsltPortalUrlProvider provider = mock(XsltPortalUrlProvider.class);
        when(provider.getPortalUrlBuilder(any(), anyString(), anyString(), anyString()))
                .thenReturn(url);
        when(provider.getPortletUrlBuilder(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(IPortletUrlBuilder.class));
        return provider;
    }
}
