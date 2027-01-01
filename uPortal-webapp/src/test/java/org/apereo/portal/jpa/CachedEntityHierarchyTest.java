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
package org.apereo.portal.jpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.TreeSet;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.MappingMetamodel;
import org.hibernate.persister.entity.EntityPersister;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Every entity below a cached root entity must use the second-level cache too.
 *
 * <p>Since Hibernate 5.3 each class of a hierarchy has its own cache setting. A subclass without
 * {@code @Cache} and {@code @Cacheable} inherits the root's. A subclass with {@code @Cache} gets
 * warning HHH000482 and no caching at all, so every load of one of its rows goes to the database.
 * Up to Hibernate 5.2 the root's setting applied to the whole hierarchy.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalSecondLevelCacheTestContext.xml")
public class CachedEntityHierarchyTest extends BasePortalJpaDaoTest {

    @Test
    public void subclassesOfACachedRootAreCached() {
        final SessionFactoryImplementor sessionFactory =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactoryImplementor.class);
        final MappingMetamodel persisters = sessionFactory.getMappingMetamodel();

        final TreeSet<String> uncached = new TreeSet<>();
        int cachedSubclasses = 0;
        for (final EntityPersister persister : persisters.streamEntityDescriptors().toList()) {
            final EntityPersister root =
                    persisters.getEntityDescriptor(persister.getRootEntityName());
            if (root == persister || !root.canReadFromCache()) {
                continue;
            }
            if (persister.canReadFromCache() && persister.canWriteToCache()) {
                cachedSubclasses++;
            } else {
                uncached.add(persister.getEntityName() + " (root " + root.getEntityName() + ")");
            }
        }

        assertEquals(
                new TreeSet<String>(),
                uncached,
                "These entities don't use the second-level cache although their root entity"
                        + " does. Remove @Cache and @Cacheable from them, so that they inherit"
                        + " the root's setting");
        assertTrue(cachedSubclasses > 0, "The check found no subclass of a cached root entity");
    }
}
