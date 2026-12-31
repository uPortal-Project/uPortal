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
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.persondir.source.MergingAttributeSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.AutowireCandidateQualifier;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.annotation.Order;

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

    @Test
    public void testTheAnnotationOfASourceCounts() {
        addSource("usual", 0);
        context.registerBean("annotated", First.class);
        assertEquals(List.of("portal", "first", "usual"), sources());
    }

    private void addSource(String name, int order) {
        context.registerBeanDefinition(
                name,
                BeanDefinitionBuilder.genericBeanDefinition(Source.class)
                        .addPropertyValue("name", name)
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
                    BeanDefinitionBuilder.genericBeanDefinition(MergingAttributeSource.class)
                            .getBeanDefinition());
        }
        internal("mergingPersonAttributeDao");
        context.register(AdopterDataSourcesIncorporator.class);
        context.refresh();
        try {
            return context
                    .getBean("mergingPersonAttributeDao", MergingAttributeSource.class)
                    .getSources()
                    .stream()
                    .map(source -> source.getAttributeNames().iterator().next())
                    .collect(Collectors.toList());
        } finally {
            context.close();
        }
    }

    private void internal(String name) {
        ((AbstractBeanDefinition) context.getBeanDefinition(name))
                .addQualifier(new AutowireCandidateQualifier(Qualifier.class, "uPortalInternal"));
    }

    /** Its only attribute is its name. */
    public static class Source implements PersonAttributeSource {
        private String name;
        private int order;

        public void setName(String name) {
            this.name = name;
        }

        public void setOrder(int order) {
            this.order = order;
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public PersonAttributes getPerson(String username) {
            return null;
        }

        @Override
        public PeopleFound search(Map<String, List<Object>> query) {
            return PeopleFound.nobody();
        }

        @Override
        public Set<String> getAttributeNames() {
            return Set.of(name);
        }

        @Override
        public Set<String> getSearchableNames() {
            return Set.of();
        }
    }

    @Order(-1)
    static class First implements PersonAttributeSource {
        @Override
        public PersonAttributes getPerson(String username) {
            return null;
        }

        @Override
        public PeopleFound search(Map<String, List<Object>> query) {
            return PeopleFound.nobody();
        }

        @Override
        public Set<String> getAttributeNames() {
            return Set.of("first");
        }

        @Override
        public Set<String> getSearchableNames() {
            return Set.of();
        }
    }
}
