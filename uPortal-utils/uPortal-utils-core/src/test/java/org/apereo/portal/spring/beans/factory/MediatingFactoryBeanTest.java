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
package org.apereo.portal.spring.beans.factory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

public class MediatingFactoryBeanTest {

    @Test
    public void failedDelegateIsLoggedWithItsCause() throws Exception {
        final DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerBeanDefinition(
                "broken",
                new RootBeanDefinition(
                        String.class,
                        () -> {
                            throw new IllegalStateException("no such host");
                        }));
        beanFactory.registerSingleton("working", "value");

        final Log logger = mock(Log.class);
        when(logger.isInfoEnabled()).thenReturn(true);
        final MediatingFactoryBean<String> factoryBean;
        // The factory bean keeps the logger LogFactory gives it when it is constructed
        try (MockedStatic<LogFactory> logFactory = mockStatic(LogFactory.class)) {
            logFactory.when(() -> LogFactory.getLog(any(Class.class))).thenReturn(logger);
            factoryBean = new MediatingFactoryBean<>();
        }
        factoryBean.setType(String.class);
        factoryBean.setDelegateBeanNames(List.of("broken", "working"));
        factoryBean.setBeanFactory(beanFactory);
        factoryBean.afterPropertiesSet();

        assertEquals("value", factoryBean.getObject());
        verify(logger)
                .info(
                        matches(
                                "(?s).*org\\.springframework\\.beans\\.factory\\.BeanCreationException: .*"
                                        + ", root cause: java\\.lang\\.IllegalStateException: no such host"
                                        + " \\(enable debug for stack trace\\)"));
    }
}
