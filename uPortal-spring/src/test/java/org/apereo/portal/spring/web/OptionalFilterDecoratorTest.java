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
package org.apereo.portal.spring.web;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class OptionalFilterDecoratorTest {

    @Mock private FilterChain chain;
    @Mock private FilterConfig filterConfig;
    @Mock private ServletRequest request;
    @Mock private ServletResponse response;
    @Mock private Filter filter;
    @Mock private Filter bypassedFilter;

    @Test
    public void testNoSettings() {
        OptionalFilterDecorator decorator = new OptionalFilterDecorator();
        assertThrows(ServletException.class, () -> decorator.init(filterConfig));
        assertThrows(ServletException.class, () -> decorator.doFilter(request, response, chain));
        decorator.destroy();
    }

    @Test
    public void testDefaultBypass() throws Exception {
        OptionalFilterDecorator decorator = new OptionalFilterDecorator();
        decorator.setWrappedFilter(filter);
        runDecorator(decorator);
        verify(filter, times(0)).init(filterConfig);
        verify(filter, times(0)).doFilter(request, response, chain);
        verify(filter, times(0)).destroy();
    }

    @Test
    public void testFilterCalled() throws Exception {
        OptionalFilterDecorator decorator = new OptionalFilterDecorator();
        decorator.setEnable(true);
        decorator.setWrappedFilter(filter);
        runDecorator(decorator);
        verify(filter, times(1)).init(filterConfig);
        verify(filter, times(1)).doFilter(request, response, chain);
        verify(filter, times(1)).destroy();
    }

    @Test
    public void testFilterBypassed() throws Exception {
        OptionalFilterDecorator decorator = new OptionalFilterDecorator();
        decorator.setEnable(false);
        decorator.setWrappedFilter(bypassedFilter);
        runDecorator(decorator);
        verify(bypassedFilter, times(0)).init(filterConfig);
        verify(bypassedFilter, times(0)).doFilter(request, response, chain);
        verify(bypassedFilter, times(0)).destroy();
    }

    private void runDecorator(OptionalFilterDecorator decorator) throws Exception {
        decorator.init(filterConfig);
        decorator.doFilter(request, response, chain);
        decorator.destroy();
    }
}
