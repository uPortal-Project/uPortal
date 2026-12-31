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
package org.apereo.portal.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.Consumer;
import org.apereo.portal.context.rendering.RenderingPipelineConfiguration;
import org.apereo.portal.portlet.rendering.worker.HungWorkerAnalyzer;
import org.apereo.portal.portlet.rendering.worker.IPortletExecutionWorker;
import org.apereo.portal.rendering.xslt.StaticTransformerConfigurationSource;
import org.apereo.portal.rest.SessionRESTController;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

/** The portal with the profile that turns its events off. */
public class StubbedEventsTest {

    private final NoOpPortalEventFactory events = new NoOpPortalEventFactory();

    /** The event factories among the bean definitions of the portal's root context. */
    private static List<String> eventFactories(String... profiles) throws Exception {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profiles);
            new XmlBeanDefinitionReader(context)
                    .loadBeanDefinitions("classpath*:/properties/contexts/*.xml");
            final List<String> found = new ArrayList<>();
            for (String name : context.getBeanDefinitionNames()) {
                final String type = context.getBeanDefinition(name).getBeanClassName();
                if (type != null
                        && type.startsWith("org.apereo.portal.")
                        && IPortalEventFactory.class.isAssignableFrom(Class.forName(type))) {
                    found.add(name + " " + type);
                }
            }
            return found;
        }
    }

    @Test
    public void theProfileReplacesTheEventFactory() throws Exception {
        assertEquals(
                List.of("portalEventFactory " + PortalEventFactoryImpl.class.getName()),
                eventFactories());
        assertEquals(
                List.of("portalEventFactory " + NoOpPortalEventFactory.class.getName()),
                eventFactories("stub-events"));
    }

    private static MockHttpServletRequest requestIn(MockHttpSession session) {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }

    @Test
    public void eachSessionHasAnIdOfItsOwn() {
        final MockHttpSession session = new MockHttpSession();
        final IPerson person = mock(IPerson.class);

        final String id = events.getPortalEventSessionId(requestIn(session), person);

        assertEquals(id, events.getPortalEventSessionId(requestIn(session), person));
        assertNotEquals(
                id, events.getPortalEventSessionId(requestIn(new MockHttpSession()), person));
        assertNotEquals(session.getId(), id);
        assertNotNull(events.getPortalEventSessionId(null, person));
    }

    @Test
    public void theSignInGivesTheSessionItsId() {
        final MockHttpSession session = new MockHttpSession();
        final IPerson person = mock(IPerson.class);

        events.publishLoginEvent(requestIn(session), this, person);

        final List<String> names = Collections.list(session.getAttributeNames());
        assertEquals(1, names.size());
        assertEquals(
                session.getAttribute(names.get(0)),
                events.getPortalEventSessionId(requestIn(session), person));
    }

    /** Two sessions of one user or two guests, since only the session differs. */
    @Test
    public void eachSessionHasCachedPagesOfItsOwn() {
        final IPortalSpELService expressions = mock(IPortalSpELService.class);
        when(expressions.parseExpression(anyString()))
                .thenAnswer(
                        call ->
                                new SpelExpressionParser()
                                        .parseExpression((String) call.getArgument(0)));
        when(expressions.getValue(any(Expression.class), any(WebRequest.class)))
                .thenAnswer(
                        call -> {
                            final Expression expression = call.getArgument(0);
                            return expression.getExpressionString().contains("@portalEventFactory")
                                    ? events.getPortalEventSessionId(
                                            ((ServletWebRequest) call.getArgument(1)).getRequest(),
                                            null)
                                    : null; // the same for both sessions
                        });
        final StaticTransformerConfigurationSource theme =
                (StaticTransformerConfigurationSource)
                        new RenderingPipelineConfiguration()
                                .getStaticTransformerConfigurationSourceForTheme();
        theme.setPortalSpELService(expressions);
        theme.init();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockHttpSession session = new MockHttpSession();

        assertEquals(
                theme.getCacheKey(requestIn(session), response),
                theme.getCacheKey(requestIn(session), response));
        assertNotEquals(
                theme.getCacheKey(requestIn(session), response),
                theme.getCacheKey(requestIn(new MockHttpSession()), response));
    }

    @Test
    public void theCachedDataOfAUserIsPurgedAtTheSignOut() {
        final UsernameTaggedCacheEntryPurger purger = mock(UsernameTaggedCacheEntryPurger.class);
        final IPerson person = mock(IPerson.class);
        when(person.getUserName()).thenReturn("zoe");

        withSpring(
                purger,
                new HungWorkerAnalyzer(),
                factory -> factory.publishLogoutEvent(new MockHttpServletRequest(), this, person));

        verify(purger).purgeTaggedCacheEntries("zoe");
    }

    @Test
    public void portletsThatHangAreCounted() {
        final HungWorkerAnalyzer analyzer = new HungWorkerAnalyzer();
        analyzer.setPortletThreadPool(mock(ThreadPoolExecutor.class));
        final IPortletExecutionWorker<?> worker = mock(IPortletExecutionWorker.class);
        when(worker.getPortletFname()).thenReturn("slow");

        withSpring(
                mock(UsernameTaggedCacheEntryPurger.class),
                analyzer,
                factory -> {
                    factory.publishPortletHungEvent(new MockHttpServletRequest(), this, worker);
                    assertEquals(Map.of("slow", 1), analyzer.getHungPortletCounts());

                    factory.publishPortletHungCompleteEvent(this, worker);
                    assertEquals(Map.of("slow", 0), analyzer.getHungPortletCounts());
                });
    }

    /** Uses the factory of the profile, with these beans injected by Spring. */
    private static void withSpring(
            UsernameTaggedCacheEntryPurger purger,
            HungWorkerAnalyzer analyzer,
            Consumer<IPortalEventFactory> use) {
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles("stub-events");
            context.getBeanFactory().registerSingleton("purger", purger);
            context.getBeanFactory().registerSingleton("analyzer", analyzer);
            context.register(NoOpPortalEventFactory.class);
            context.refresh();
            use.accept(context.getBean(IPortalEventFactory.class));
        }
    }

    @Test
    public void eachSessionHasASessionKeyOfItsOwn() {
        final IPerson person = mock(IPerson.class);
        final IPersonManager persons = mock(IPersonManager.class);
        when(persons.getPerson(any(HttpServletRequest.class))).thenReturn(person);
        final SessionRESTController controller = new SessionRESTController();
        controller.setPersonManager(persons);
        controller.setPortalEventFactory(events);

        assertNotEquals(sessionKey(controller), sessionKey(controller));
    }

    private static Object sessionKey(SessionRESTController controller) {
        final Map<?, ?> answer =
                controller
                        .isAuthenticated(
                                requestIn(new MockHttpSession()), new MockHttpServletResponse())
                        .getBody();
        final Object key = ((Map<?, ?>) answer.get("person")).get("sessionKey");
        assertNotNull(key);
        return key;
    }
}
