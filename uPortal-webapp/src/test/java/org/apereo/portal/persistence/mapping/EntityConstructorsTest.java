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
package org.apereo.portal.persistence.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.Entity;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Hibernate 5 accepts a private constructor without arguments. Hibernate 6 can't create a proxy of
 * such an entity.
 */
public class EntityConstructorsTest {

    @Test
    public void everyEntityHasAConstructorForItsProxy() throws Exception {
        final ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class, false));
        final Set<BeanDefinition> entities = scanner.findCandidateComponents("org.apereo.portal");
        assertTrue(entities.size() > 50, "found only " + entities.size());

        final Set<String> refused = new TreeSet<>();
        for (final BeanDefinition entity : entities) {
            final Class<?> type = Class.forName(entity.getBeanClassName());
            if (Modifier.isPrivate(type.getDeclaredConstructor().getModifiers())) {
                refused.add(type.getName());
            }
        }
        assertEquals(Collections.emptySet(), refused);
    }
}
