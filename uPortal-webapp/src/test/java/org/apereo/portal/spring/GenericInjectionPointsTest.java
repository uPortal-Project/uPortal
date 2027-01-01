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
package org.apereo.portal.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apereo.portal.events.aggr.login.LoginAggregationDao;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * Spring 6.2 compares the type arguments of an injection point with those of the bean, and Spring
 * 5.3 falls back to the raw type when they differ. An injection point for {@code Dao<Thing>} then
 * no longer finds a bean that implements {@code Dao<ThingImpl>}. It has to ask for {@code Dao<?
 * extends Thing>}. This test applies the strict comparison to every autowired field and parameter
 * with a type argument, where uPortal has a class that implements the raw type.
 */
public class GenericInjectionPointsTest {

    private static final String JSP_TAG = "org.apereo.portal.portlet.delegation.jsp.ParentUrlTag";

    private final Logger logger = LoggerFactory.getLogger(getClass());
    private final List<Class<?>> classes = findConcreteClasses();
    private final Set<Class<?>> checkedTypes = new HashSet<>();

    @Test
    public void injectionPointsMatchTheTypeArgumentsOfABean() {
        final Set<String> problems = new TreeSet<>();
        for (final Class<?> beanClass : classes) {
            try {
                checkInjectionPoints(beanClass, problems);
            } catch (NoClassDefFoundError e) {
                // The class uses an API that isn't on the test class path, such as JSP or CC/PP
                logger.debug("Skipped {}", beanClass, e);
            }
        }

        assertTrue(
                checkedTypes.contains(LoginAggregationDao.class), "Checked only " + checkedTypes);
        assertEquals("", String.join("\n", problems));
    }

    private void checkInjectionPoints(Class<?> beanClass, Set<String> problems) {
        for (Class<?> c = beanClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (final Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(Autowired.class)) {
                    check(ResolvableType.forField(field, beanClass), field, problems);
                }
            }
            for (final Method method : c.getDeclaredMethods()) {
                checkParameters(method, beanClass, problems);
            }
        }
        for (final Constructor<?> constructor : beanClass.getDeclaredConstructors()) {
            checkParameters(constructor, beanClass, problems);
        }
    }

    private void checkParameters(Executable executable, Class<?> beanClass, Set<String> problems) {
        if (executable.isAnnotationPresent(Autowired.class)) {
            for (int i = 0; i < executable.getParameterCount(); i++) {
                final MethodParameter parameter =
                        MethodParameter.forExecutable(executable, i).withContainingClass(beanClass);
                check(ResolvableType.forMethodParameter(parameter), executable, problems);
            }
        }
    }

    private void check(ResolvableType injected, Object injectionPoint, Set<String> problems) {
        ResolvableType type = injected;
        // Spring fills a collection or a map with the beans of its element type
        if (Collection.class.isAssignableFrom(type.toClass())) {
            type = type.asCollection().getGeneric(0);
        } else if (Map.class.isAssignableFrom(type.toClass())) {
            type = type.asMap().getGeneric(1);
        }
        final Class<?> rawType = type.toClass();
        if (!type.hasGenerics() || !rawType.getName().startsWith("org.apereo.portal.")) {
            return;
        }
        final List<ResolvableType> implementations =
                classes.stream()
                        .filter(rawType::isAssignableFrom)
                        .map(ResolvableType::forClass)
                        .collect(Collectors.toList());
        if (implementations.isEmpty()) {
            return;
        }
        checkedTypes.add(rawType);
        if (implementations.stream().noneMatch(type::isAssignableFrom)) {
            problems.add(injectionPoint + " asks for " + type);
        }
    }

    private static List<Class<?>> findConcreteClasses() {
        final ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Object.class));
        final List<Class<?>> found = new ArrayList<>();
        for (final BeanDefinition definition :
                scanner.findCandidateComponents("org.apereo.portal")) {
            try {
                final Class<?> c =
                        Class.forName(
                                definition.getBeanClassName(),
                                false,
                                GenericInjectionPointsTest.class.getClassLoader());
                if (!Modifier.isAbstract(c.getModifiers())) {
                    found.add(c);
                }
            } catch (NoClassDefFoundError e) {
                // The superclass of this tag isn't on the test class path. On Java 24 and later
                // Spring finds the tag by the interface that it implements
                if (!JSP_TAG.equals(definition.getBeanClassName())) {
                    throw e;
                }
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
        return found;
    }
}
