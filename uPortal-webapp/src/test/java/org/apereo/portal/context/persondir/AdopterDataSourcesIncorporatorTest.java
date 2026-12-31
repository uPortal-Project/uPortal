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
package org.apereo.portal.context.persondir;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.persondir.support.FailureNotingMergingPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.support.StubPersonAttributeDao;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.AutowireCandidateQualifier;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * The first source that has an attribute decides its value, so the order has to be the same always.
 */
public class AdopterDataSourcesIncorporatorTest {

    private final AnnotationConfigApplicationContext context =
            new AnnotationConfigApplicationContext();

    @Test
    public void testSourcesOfTheSiteFollowInTheOrderOfTheirDefinition() {
        for (int i = 0; i < 9; i++) {
            addSource("source" + i, 0);
        }
        assertEquals(
                List.of(
                        "portal", "source0", "source1", "source2", "source3", "source4", "source5",
                        "source6", "source7", "source8"),
                sources());
    }

    @Test
    public void testAnOrderOfTheSourceCounts() {
        addSource("late", 5);
        addSource("usual", 0);
        addSource("early", -5);
        assertEquals(List.of("portal", "early", "usual", "late"), sources());
    }

    private void addSource(String name, int order) {
        context.registerBeanDefinition(
                name,
                BeanDefinitionBuilder.genericBeanDefinition(StubPersonAttributeDao.class)
                        .addPropertyValue("id", name)
                        .addPropertyValue("order", order)
                        .getBeanDefinition());
    }

    /** The ids of all sources, in the order in which the portal asks them. */
    private List<String> sources() {
        addSource("portal", 0);
        internal("portal");
        context.registerBean(
                "innerMergedPersonAttributeDaoList",
                List.class,
                () -> List.of(context.getBean("portal")));
        for (String name : List.of("mergingPersonAttributeDao", "personAttributeDao")) {
            context.registerBeanDefinition(
                    name,
                    BeanDefinitionBuilder.genericBeanDefinition(
                                    FailureNotingMergingPersonAttributeDao.class)
                            .getBeanDefinition());
        }
        internal("mergingPersonAttributeDao");
        context.register(AdopterDataSourcesIncorporator.class);
        context.refresh();
        try {
            return context
                    .getBean(
                            "mergingPersonAttributeDao",
                            FailureNotingMergingPersonAttributeDao.class)
                    .getPersonAttributeDaos()
                    .stream()
                    .map(IPersonAttributeDao::getId)
                    .map(id -> String.join(",", id))
                    .collect(Collectors.toList());
        } finally {
            context.close();
        }
    }

    private void internal(String name) {
        ((AbstractBeanDefinition) context.getBeanDefinition(name))
                .addQualifier(new AutowireCandidateQualifier(Qualifier.class, "uPortalInternal"));
    }
}
