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
package org.apereo.portal.spring.context;

import static org.junit.jupiter.api.Assertions.*;

import com.google.common.base.Function;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Predicate;
import javax.sql.DataSource;
import org.apereo.portal.events.tincan.converters.PortletExecutionEventConverter;
import org.apereo.portal.events.tincan.providers.BatchTinCanAPIProvider;
import org.apereo.portal.events.tincan.providers.DefaultTinCanAPIProvider;
import org.apereo.portal.io.xml.IPortalDataType;
import org.apereo.portal.io.xml.crn.SqlPortalDataFunction;
import org.apereo.portal.io.xml.entitytype.EntityTypeExporter;
import org.apereo.portal.io.xml.group.GroupMembershipExporter;
import org.apereo.portal.io.xml.layout.LayoutExporter;
import org.apereo.portal.io.xml.layout.ProfileExporter;
import org.apereo.portal.io.xml.layout.ProfilesDataFunction;
import org.apereo.portal.io.xml.permission.PermissionSetExporter;
import org.apereo.portal.io.xml.permission.PermissionSetsDataFunction;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.profile.ServerProfileMapperImpl;
import org.apereo.portal.layout.profile.StickyProfileMapperImpl;
import org.apereo.portal.portlets.login.LoginPortletHelper;
import org.apereo.portal.redirect.PortletRedirectionController;
import org.apereo.portal.rendering.BranchingRenderingPipeline;
import org.apereo.portal.rendering.IPortalRenderingPipeline;
import org.apereo.portal.rendering.RedirectRenderingPipelineTerminator;
import org.apereo.portal.rendering.RenderingPipelineBranchPoint;
import org.apereo.portal.rendering.predicates.ProfileFNamePredicate;
import org.apereo.portal.rendering.predicates.SimplePredicate;
import org.apereo.portal.spring.AspectApplyingAspect;
import org.apereo.portal.spring.AspectJAroundAdviceFactory;
import org.apereo.portal.spring.context.SpringXmlContextValidator.DefinitionsOnlyContext;
import org.apereo.portal.spring.web.client.interceptors.BasicAuthInterceptor;
import org.apereo.portal.spring.web.client.interceptors.ZeroLeggedOAuthInterceptor;
import org.apereo.portal.tools.dbloader.DataSourceSchemaExport;
import org.apereo.portal.url.CasLoginRefUrlEncoder;
import org.apereo.portal.url.UrlMultiServerNameCustomizer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.CommonAnnotationBeanPostProcessor;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Spring 6 removed {@code @Required}, which stopped the portal at startup when a bean definition
 * left a property out. These tests check what took its place: a bean that a site may declare says
 * which property is missing, and the beans without such a check get their properties from {@code
 * Resource} or from uPortal's own XML files. PortalRootPersonAttributeDao takes its property in the
 * constructor (see its own test).
 */
public class RequiredPropertiesTest {

    private static final Predicate<?> PREDICATE = request -> true;
    private static final IPortalRenderingPipeline PIPE =
            Mockito.mock(IPortalRenderingPipeline.class);
    private static final Function<?, ?> RETRIEVER = type -> null;
    private static final IPortalDataType DATA_TYPE = Mockito.mock(IPortalDataType.class);
    private static final DataSource DATA_SOURCE = Mockito.mock(DataSource.class);
    private static final Map<String, Object> EXPORTER =
            Map.of("portalDataType", DATA_TYPE, "portalDataRetriever", RETRIEVER);

    @Test
    public void tinCanBeans() {
        assertRequires(DefaultTinCanAPIProvider.class, "id", Map.of());
        assertRequires(BatchTinCanAPIProvider.class, "id", Map.of());
        assertRequires(PortletExecutionEventConverter.class, "supportedEventTypes", Map.of());
        assertRequires(BasicAuthInterceptor.class, "id", Map.of());
        assertRequires(ZeroLeggedOAuthInterceptor.class, "id", Map.of());
    }

    @Test
    public void renderingBeans() {
        assertRequires(
                RenderingPipelineBranchPoint.class, "predicate", Map.of("alternatePipe", PIPE));
        assertRequires(
                RenderingPipelineBranchPoint.class,
                "alternatePipe",
                Map.of("predicate", PREDICATE));
        assertRequires(
                BranchingRenderingPipeline.class,
                "predicate",
                Map.of("truePipe", PIPE, "falsePipe", PIPE));
        assertRequires(
                BranchingRenderingPipeline.class,
                "truePipe",
                Map.of("predicate", PREDICATE, "falsePipe", PIPE));
        assertRequires(
                BranchingRenderingPipeline.class,
                "falsePipe",
                Map.of("predicate", PREDICATE, "truePipe", PIPE));
        assertRequires(RedirectRenderingPipelineTerminator.class, "redirectTo", Map.of());
        assertRequires(ProfileFNamePredicate.class, "profileFNameToMatch", Map.of());
        assertRequires(SimplePredicate.class, "value", Map.of());
    }

    @Test
    public void profileAndLoginBeans() {
        assertRequires(ServerProfileMapperImpl.class, "serverRegex", Map.of());
        assertRequires(StickyProfileMapperImpl.class, "mappings", Map.of());
        assertRequires(CasLoginRefUrlEncoder.class, "casLoginUrl", Map.of());
        assertRequires(UrlMultiServerNameCustomizer.class, "allServerNames", Map.of());
    }

    @Test
    public void exportBeans() {
        assertRequires(
                LayoutExporter.class, "portalDataType", Map.of("portalDataRetriever", RETRIEVER));
        assertRequires(
                LayoutExporter.class, "portalDataRetriever", Map.of("portalDataType", DATA_TYPE));
        assertRequires(EntityTypeExporter.class, "dataSource", EXPORTER);
        for (final Class<?> type :
                List.of(GroupMembershipExporter.class, PermissionSetExporter.class)) {
            assertRequires(type, "dataSource", EXPORTER);
            assertRequires(type, "userIncluded", with(EXPORTER, "dataSource", DATA_SOURCE));
        }
        assertRequires(ProfileExporter.class, "dataSource", EXPORTER);
        final Map<String, Object> profiles = with(EXPORTER, "dataSource", DATA_SOURCE);
        assertRequires(ProfileExporter.class, "stylesheetDescriptorDao", profiles);
        assertRequires(
                ProfileExporter.class,
                "stylesheetUserPreferencesDao",
                with(
                        profiles,
                        "stylesheetDescriptorDao",
                        Mockito.mock(IStylesheetDescriptorDao.class)));
        assertRequires(SqlPortalDataFunction.class, "query", Map.of());
        assertRequires(SqlPortalDataFunction.class, "dataSource", Map.of("query", "SELECT 1"));
    }

    private static Map<String, Object> with(Map<String, ?> properties, String name, Object value) {
        final Map<String, Object> more = new HashMap<>(properties);
        more.put(name, value);
        return more;
    }

    /** A bean with every property set is created. */
    @Test
    public void aCompleteBeanIsCreated() {
        final DefaultListableBeanFactory factory =
                factoryWith(
                        RenderingPipelineBranchPoint.class,
                        Map.of("predicate", PREDICATE, "alternatePipe", PIPE));
        assertTrue(factory.getBean("bean") instanceof RenderingPipelineBranchPoint);
        assertTrue(
                factoryWith(SimplePredicate.class, Map.of("value", "true"))
                        .getBean("bean", SimplePredicate.class)
                        .test(null));
    }

    /** These need no check of their own: {@code @Resource} fails without the bean it looks up. */
    @Test
    public void resourceInjectionNamesTheMissingBean() {
        assertFailsWith(LoginPortletHelper.class, "'profileKeyMappings'", Map.of());
        assertFailsWith(PortletRedirectionController.class, "'redirectionServices'", Map.of());
    }

    /** These have no check either: only uPortal's own XML files declare them. */
    @Test
    public void uPortalsOwnXmlSetsThePropertiesWithoutACheck() throws Exception {
        final Map<Class<?>, List<String>> required = new LinkedHashMap<>();
        required.put(ProfilesDataFunction.class, List.of("dataSource"));
        required.put(PermissionSetsDataFunction.class, List.of("dataSource"));
        required.put(AspectApplyingAspect.class, List.of("advices"));
        required.put(
                AspectJAroundAdviceFactory.class, List.of("aspect", "method", "args", "pointcut"));
        required.put(DataSourceSchemaExport.class, List.of("persistenceUnit", "jdbcOperations"));

        final DefinitionsOnlyContext context =
                new DefinitionsOnlyContext(
                        null,
                        new PathMatchingResourcePatternResolver()
                                .getResources("classpath*:properties/contexts/*.xml"));
        context.loadDefinitions();
        final ConfigurableListableBeanFactory factory = context.getBeanFactory();
        final List<BeanDefinition> definitions = new ArrayList<>();
        for (final String name : factory.getBeanDefinitionNames()) {
            collect(factory.getBeanDefinition(name), definitions);
        }

        final Collection<String> missing = new TreeSet<>();
        for (final Map.Entry<Class<?>, List<String>> entry : required.entrySet()) {
            final String type = entry.getKey().getName();
            boolean declared = false;
            for (final BeanDefinition definition : definitions) {
                if (type.equals(definition.getBeanClassName())) {
                    declared = true;
                    for (final String property : entry.getValue()) {
                        if (!definition.getPropertyValues().contains(property)) {
                            missing.add(type + "." + property);
                        }
                    }
                }
            }
            assertTrue(declared, "No XML file declares " + type);
        }
        assertEquals(new TreeSet<>(), missing, "Properties left out");
    }

    /** Adds the definition and the inner beans in its properties. */
    private static void collect(BeanDefinition definition, List<BeanDefinition> definitions) {
        definitions.add(definition);
        definition
                .getPropertyValues()
                .forEach(
                        property -> {
                            if (property.getValue() instanceof BeanDefinitionHolder) {
                                collect(
                                        ((BeanDefinitionHolder) property.getValue())
                                                .getBeanDefinition(),
                                        definitions);
                            }
                        });
    }

    private static void assertRequires(
            Class<?> type, String property, Map<String, Object> otherProperties) {
        assertFailsWith(type, "The property '" + property + "' is required", otherProperties);
    }

    private static void assertFailsWith(
            Class<?> type, String expected, Map<String, Object> properties) {
        final BeanCreationException e =
                assertThrows(
                        BeanCreationException.class,
                        () -> factoryWith(type, properties).getBean("bean"),
                        type.getName());
        final String cause = e.getMostSpecificCause().getMessage();
        assertTrue(cause.contains(expected), type.getName() + ": " + cause);
        assertTrue(e.getMessage().contains("'bean'"), e.getMessage());
    }

    /** Runs {@code @Resource} and {@code @PostConstruct}, as the portal's contexts do. */
    private static DefaultListableBeanFactory factoryWith(
            Class<?> type, Map<String, Object> properties) {
        final DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        final CommonAnnotationBeanPostProcessor annotations =
                new CommonAnnotationBeanPostProcessor();
        annotations.setBeanFactory(factory);
        factory.addBeanPostProcessor(annotations);
        factory.registerSingleton("propertyResolver", new StandardEnvironment());
        final BeanDefinitionBuilder builder = BeanDefinitionBuilder.genericBeanDefinition(type);
        properties.forEach(builder::addPropertyValue);
        factory.registerBeanDefinition("bean", builder.getBeanDefinition());
        return factory;
    }
}
