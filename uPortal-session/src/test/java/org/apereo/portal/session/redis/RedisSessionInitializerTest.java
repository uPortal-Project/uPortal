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
package org.apereo.portal.session.redis;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterRegistration.Dynamic;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.util.RestoreSystemProperties;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@RestoreSystemProperties
public class RedisSessionInitializerTest {

    private static final String EXPECTED_FILTER_NAME = "springSessionRepositoryFilter";

    private RedisSessionInitializer redisSessionInitializer;

    @Mock private ServletContext servletContext;
    @Mock private Dynamic FilterRegistration;

    private final Map<String, String> environmentVariables = new HashMap<>();

    @BeforeEach
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(this.servletContext.addFilter(anyString(), any(Filter.class)))
                .thenReturn(this.FilterRegistration);
        this.redisSessionInitializer =
                new RedisSessionInitializer() {
                    @Override
                    String getEnvironmentVariable(String name) {
                        return environmentVariables.get(name);
                    }
                };
    }

    @Test
    public void testOnStartupAddsFilterWhenStoreTypeSystemPropertySetToRedis() throws Exception {
        System.setProperty("org.apereo.portal.session.storetype", "redis");
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, times(1))
                .addFilter(eq(EXPECTED_FILTER_NAME), any(Filter.class));
    }

    @Test
    public void
            testOnStartupDoesNotAddFilterWhenStoreTypeEnvironmentVariableAndSystemPropertyNotFound()
                    throws Exception {
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, never()).addFilter(anyString(), any(Filter.class));
    }

    @Test
    public void testOnStartupDoesNotAddFilterWhenStoreTypeSystemPropertyValueIsNotRedis()
            throws Exception {
        System.setProperty("org.apereo.portal.session.storetype", "rdbms");
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, never()).addFilter(anyString(), any(Filter.class));
    }

    @Test
    public void testOnStartupAddsFilterWhenStoreTypeEnvironmentVariableSetToRedis()
            throws Exception {
        this.environmentVariables.put("ORG_APEREO_PORTAL_SESSION_STORETYPE", "redis");
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, times(1))
                .addFilter(eq(EXPECTED_FILTER_NAME), any(Filter.class));
    }

    @Test
    public void testOnStartupDoesNotAddFilterWhenStoreTypeEnvironmentVariableValueIsNotRedis()
            throws Exception {
        this.environmentVariables.put("ORG_APEREO_PORTAL_SESSION_STORETYPE", "foo");
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, never()).addFilter(anyString(), any(Filter.class));
    }

    @Test
    public void testOnStartupHasSystemPropertyTakePresidenceOverEnvironmentVariable()
            throws Exception {
        this.environmentVariables.put("ORG_APEREO_PORTAL_SESSION_STORETYPE", "redis");
        System.setProperty("org.apereo.portal.session.storetype", "foo");
        this.redisSessionInitializer.onStartup(this.servletContext);
        verify(this.servletContext, never()).addFilter(anyString(), any(Filter.class));
    }

    /**
     * A listener has bound Tomcat's own request before. Session beans that a filter uses, such as
     * the attributes from CAS, would go into Tomcat's session, and be missing after the sign-in.
     */
    @Test
    public void theRequestWithTheRedisSessionIsBoundNext() throws Exception {
        System.setProperty("org.apereo.portal.session.storetype", "redis");
        this.redisSessionInitializer.onStartup(this.servletContext);

        final ArgumentCaptor<Filter> filters = ArgumentCaptor.forClass(Filter.class);
        verify(this.servletContext, times(2)).addFilter(anyString(), filters.capture());
        // false puts each behind the ones added before it, and all before the filters of web.xml
        verify(this.FilterRegistration, times(2))
                .addMappingForUrlPatterns(any(), eq(false), eq("/*"));

        final HttpServletRequest withRedisSession = mock(HttpServletRequest.class);
        final RequestAttributes[] bound = new RequestAttributes[1];
        filters.getAllValues()
                .get(1)
                .doFilter(
                        withRedisSession,
                        mock(HttpServletResponse.class),
                        (request, response) ->
                                bound[0] = RequestContextHolder.getRequestAttributes());
        assertSame(withRedisSession, ((ServletRequestAttributes) bound[0]).getRequest());
    }
}
